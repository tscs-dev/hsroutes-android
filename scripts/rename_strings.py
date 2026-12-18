#!/usr/bin/env python3
"""HSRoutes string resource key renamer.

Reads the rename mapping from docs/strings-rename-plan.md (chapter 3 tables),
validates, and applies renames across strings.xml, Kotlin/Java sources, and
Android XML files using precise, context-aware regex replacement.

Usage:
    python3-64.exe scripts/rename_strings.py --dry-run
    python3-64.exe scripts/rename_strings.py --apply
"""

from __future__ import annotations

import argparse
import os
import re
import sys
from pathlib import Path

SKIP_DIRS = frozenset(
    {".git", "build", ".gradle", ".idea", "captures", "node_modules", ".grok", "__pycache__"}
)
ANDROID_NAME_RE = re.compile(r"^[a-z][a-z0-9_]*$")


# ══════════════════════════════════════════════════════════════════════
#  1. Markdown plan parsing (chapter 3 only)
# ══════════════════════════════════════════════════════════════════════


def parse_plan(plan_path: Path) -> list[dict]:
    """Parse chapter 3 tables from the rename plan markdown.

    Returns a list of row dicts with keys:
        seq, old_key, new_key, value, action, note
    """
    raw = plan_path.read_bytes()
    text = raw.decode("utf-8")
    lines = text.splitlines()

    in_chapter3 = False
    rows: list[dict] = []

    for line in lines:
        s = line.strip()

        if re.match(r"^##\s+3\b", s):
            in_chapter3 = True
            continue
        if re.match(r"^##\s+4\b", s):
            break
        if not in_chapter3 or not s.startswith("|"):
            continue
        if re.match(r"^\|[\s\-:|]+\|$", s):
            continue

        cells = [c.strip() for c in s.split("|")]
        cells = cells[1:-1]  # drop leading/trailing empty from split
        if len(cells) < 5:
            continue

        try:
            seq = int(cells[0].strip())
        except ValueError:
            continue

        rows.append(
            {
                "seq": seq,
                "old_key": cells[1].strip().strip("`"),
                "new_key": cells[2].strip().strip("`"),
                "value": cells[3].strip(),
                "action": cells[4].strip(),
                "note": cells[5].strip() if len(cells) > 5 else "",
            }
        )

    return rows


# ══════════════════════════════════════════════════════════════════════
#  2. Pre-flight validation
# ══════════════════════════════════════════════════════════════════════


def validate(all_rows: list[dict], rename_rows: list[dict], strings_xml: Path) -> bool:
    errors: list[str] = []
    warnings: list[str] = []

    # (a) No duplicate old_key in rename set
    seen: set[str] = set()
    for r in rename_rows:
        if r["old_key"] in seen:
            errors.append(f"重复的当前 key: `{r['old_key']}`")
        seen.add(r["old_key"])

    # (b) No duplicate new_key across ALL rows (保持 included)
    seen.clear()
    for r in all_rows:
        if r["new_key"] in seen:
            errors.append(f"重复的新 key: `{r['new_key']}`")
        seen.add(r["new_key"])

    # (c) Android resource name convention
    for r in rename_rows:
        if not ANDROID_NAME_RE.match(r["new_key"]):
            errors.append(f"新 key 不符合 [a-z][a-z0-9_]* 命名: `{r['new_key']}`")

    # (d+e) Parse strings.xml for existing keys + values
    xml_text = strings_xml.read_bytes().decode("utf-8")
    existing: dict[str, str] = {}
    for m in re.finditer(
        r'<string\b[^>]*\bname="([^"]+)"[^>]*>(.*?)</string>',
        xml_text,
        re.DOTALL,
    ):
        existing[m.group(1)] = m.group(2)

    rename_sources = {r["old_key"] for r in rename_rows}

    # (d) Target name collision: new_key already exists but NOT being renamed away
    for r in rename_rows:
        if r["new_key"] in existing and r["new_key"] not in rename_sources:
            errors.append(f"目标名冲突: `{r['new_key']}` 已存在于 strings.xml 且不在本次源列表中")

    # (e) Source key existence + value mismatch
    for r in rename_rows:
        if r["old_key"] not in existing:
            errors.append(f"当前 key 不存在于 strings.xml: `{r['old_key']}`")
        elif r["value"]:
            xml_val = existing[r["old_key"]]
            if xml_val != r["value"]:
                warnings.append(
                    f"值不一致 `{r['old_key']}`:\n"
                    f"      计划: {r['value']!r}\n"
                    f"      XML:  {xml_val!r}"
                )

    if warnings:
        print("⚠️  值差异 (仅提示，不阻止执行):")
        for w in warnings:
            print(f"  {w}")
        print()

    if errors:
        print("❌ 验证失败:")
        for e in errors:
            print(f"  · {e}")
        return False

    print(f"✅ 验证通过: {len(rename_rows)} 项待重命名")
    return True


# ══════════════════════════════════════════════════════════════════════
#  3. File collection
# ══════════════════════════════════════════════════════════════════════


def collect_files(app_dir: Path) -> dict[str, list[Path]]:
    result: dict[str, list[Path]] = {
        "strings_xml": [],
        "android_xml": [],
        "kotlin_java": [],
    }

    for dirpath_str, dirnames, filenames in os.walk(app_dir):
        dirnames[:] = sorted(d for d in dirnames if d not in SKIP_DIRS)
        dp = Path(dirpath_str)

        for fn in filenames:
            fp = dp / fn
            try:
                rel_parts = fp.relative_to(app_dir).parts
            except ValueError:
                continue

            if fn == "strings.xml" and any(p.startswith("values") for p in rel_parts):
                result["strings_xml"].append(fp)
                continue

            if fn.endswith(".xml"):
                result["android_xml"].append(fp)
            elif fn.endswith((".kt", ".java")):
                result["kotlin_java"].append(fp)

    return result


# ══════════════════════════════════════════════════════════════════════
#  4. Replacement engine
# ══════════════════════════════════════════════════════════════════════


def _read_file(fpath: Path) -> tuple[str | None, bytes]:
    """Read file preserving BOM. Returns (decoded_text, bom_bytes)."""
    raw = fpath.read_bytes()
    bom = b""
    if raw.startswith(b"\xef\xbb\xbf"):
        bom = raw[:3]
        raw = raw[3:]
    try:
        return raw.decode("utf-8"), bom
    except UnicodeDecodeError:
        return None, bom


def _write_file(fpath: Path, text: str, bom: bytes) -> None:
    fpath.write_bytes(bom + text.encode("utf-8"))


def _apply_pattern(
    pattern: re.Pattern, text: str, mapping: dict[str, str], key_group: int
) -> tuple[str, int, dict[str, int]]:
    """Single-pass regex replacement via alternation.

    key_group: 1-based group index that captures the old key.
    Returns (new_text, total_count, {old_key: hit_count}).
    """
    counts: dict[str, int] = {}

    def _replacer(m: re.Match) -> str:
        old_key = m.group(key_group)
        new_key = mapping.get(old_key)
        if new_key is None:
            return m.group(0)  # shouldn't happen, but be safe
        counts[old_key] = counts.get(old_key, 0) + 1
        full = m.group(0)
        s = m.start(key_group) - m.start(0)
        e = m.end(key_group) - m.start(0)
        return full[:s] + new_key + full[e:]

    new_text = pattern.sub(_replacer, text)
    return new_text, sum(counts.values()), counts


def apply_renames(
    mapping: dict[str, str],
    files: dict[str, list[Path]],
    project_root: Path,
    dry_run: bool,
) -> dict:
    keys = list(mapping.keys())  # already length-descending
    alt = "|".join(re.escape(k) for k in keys)

    # Context-specific patterns:

    # strings.xml: <string name="KEY"> (or single-quoted)
    pat_def = re.compile(r'(<string\b[^>]*\bname=)(["\'])(' + alt + r")\2")
    # key → group 3

    # Android XML: @string/KEY (not followed by [A-Za-z0-9_])
    pat_xml = re.compile(r"(@string/)(" + alt + r")(?![A-Za-z0-9_])")
    # key → group 2

    # Kotlin/Java: R.string.KEY  or  SomeAlias.R.string.KEY
    pat_kt = re.compile(
        r"(\b(?:[A-Za-z_][A-Za-z0-9_]*\.)?R\.string\.)(" + alt + r")(?![A-Za-z0-9_])"
    )
    # key → group 2

    stats = {
        "files": 0,
        "subs": 0,
        "per_key_def": {k: 0 for k in mapping},
        "per_key_ref": {k: 0 for k in mapping},
        "file_details": [],
    }
    strings_xml_set = set(files["strings_xml"])

    def _process(fpath: Path, pattern: re.Pattern, key_grp: int, is_def: bool) -> None:
        text, bom = _read_file(fpath)
        if text is None:
            print(f"  ⚠️  跳过 (编码错误): {fpath.relative_to(project_root)}")
            return

        new_text, count, kc = _apply_pattern(pattern, text, mapping, key_grp)
        if count == 0:
            return

        stats["files"] += 1
        stats["subs"] += count
        rel = str(fpath.relative_to(project_root))
        stats["file_details"].append((rel, count))

        bucket = stats["per_key_def"] if is_def else stats["per_key_ref"]
        for k, c in kc.items():
            bucket[k] += c

        kind = "定义" if is_def else "引用"
        icon = "📄" if dry_run else "✏️ "
        print(f"  {icon} {rel}: {count} 处{kind}替换")

        if not dry_run:
            _write_file(fpath, new_text, bom)

    for f in files["strings_xml"]:
        _process(f, pat_def, 3, is_def=True)

    for f in files["android_xml"]:
        if f not in strings_xml_set:
            _process(f, pat_xml, 2, is_def=False)

    for f in files["kotlin_java"]:
        _process(f, pat_kt, 2, is_def=False)

    return stats


# ══════════════════════════════════════════════════════════════════════
#  5. Post-execution checks
# ══════════════════════════════════════════════════════════════════════


def residual_scan(mapping: dict[str, str], app_dir: Path, project_root: Path) -> list[str]:
    """Scan for any old keys that survived in definition/reference contexts."""
    keys = sorted(mapping.keys(), key=len, reverse=True)
    alt = "|".join(re.escape(k) for k in keys)

    pat_def = re.compile(r'<string\b[^>]*\bname=(["\'])(' + alt + r")\1")
    pat_xr = re.compile(r"@string/(" + alt + r")(?![A-Za-z0-9_])")
    pat_kr = re.compile(r"\bR\.string\.(" + alt + r")(?![A-Za-z0-9_])")

    issues: list[str] = []
    for dp_s, dns, fns in os.walk(app_dir):
        dns[:] = [d for d in dns if d not in SKIP_DIRS]
        dp = Path(dp_s)
        for fn in fns:
            if not fn.endswith((".xml", ".kt", ".java")):
                continue
            fp = dp / fn
            text, _ = _read_file(fp)
            if text is None:
                continue
            rel = str(fp.relative_to(project_root))
            if fn.endswith(".xml"):
                for m in pat_def.finditer(text):
                    issues.append(f'残留定义 name="{m.group(2)}" → {rel}')
                for m in pat_xr.finditer(text):
                    issues.append(f"残留 @string/{m.group(1)} → {rel}")
            else:
                for m in pat_kr.finditer(text):
                    issues.append(f"残留 R.string.{m.group(1)} → {rel}")

    return issues


def dynamic_ref_scan(src_dir: Path, project_root: Path) -> list[str]:
    """Scan for dynamic/alias references that may need manual attention."""
    checks = [
        (re.compile(r"getIdentifier\s*\("), "getIdentifier() 动态资源查找"),
        (re.compile(r"import\s+\S+\.R\.string\."), "R.string 单项导入"),
        (re.compile(r"import\s+\S+\.R\s+as\s+"), "R 别名导入"),
    ]
    warnings: list[str] = []
    for dp_s, dns, fns in os.walk(src_dir):
        dns[:] = [d for d in dns if d not in SKIP_DIRS]
        dp = Path(dp_s)
        for fn in fns:
            if not fn.endswith((".kt", ".java")):
                continue
            fp = dp / fn
            text, _ = _read_file(fp)
            if text is None:
                continue
            rel = str(fp.relative_to(project_root))
            for pat, desc in checks:
                for m in pat.finditer(text):
                    ln = text[: m.start()].count("\n") + 1
                    warnings.append(f"{desc}: {rel}:{ln}")

    return warnings


# ══════════════════════════════════════════════════════════════════════
#  Main
# ══════════════════════════════════════════════════════════════════════


def main() -> None:
    ap = argparse.ArgumentParser(
        description="HSRoutes string resource key renamer — "
        "读取 docs/strings-rename-plan.md 映射表执行精准重命名"
    )
    mode = ap.add_mutually_exclusive_group(required=True)
    mode.add_argument("--dry-run", action="store_true", help="预览变更，不修改文件")
    mode.add_argument("--apply", action="store_true", help="实际执行重命名")
    ap.add_argument("--project", type=Path, default=None, help="项目根目录 (默认: 脚本上两级)")
    args = ap.parse_args()

    project = args.project.resolve() if args.project else Path(__file__).resolve().parent.parent
    plan_file = project / "docs" / "strings-rename-plan.md"
    app_dir = project / "app"
    strings_xml = app_dir / "src" / "main" / "res" / "values" / "strings.xml"

    for p, label in [(plan_file, "方案文件"), (strings_xml, "strings.xml"), (app_dir, "app 目录")]:
        if not p.exists():
            print(f"❌ 未找到{label}: {p}")
            sys.exit(1)

    print(f"📂 项目: {project}")
    print(f"📋 方案: {plan_file.relative_to(project)}")
    print()

    # ── 1. Parse plan ─────────────────────────────────────────────────
    all_rows = parse_plan(plan_file)
    rename_rows = [r for r in all_rows if r["action"] in ("重命名", "拆分")]
    keep_count = len(all_rows) - len(rename_rows)
    print(f"📊 解析: 共 {len(all_rows)} 行, {len(rename_rows)} 项待重命名, {keep_count} 项保持/跳过")
    if not rename_rows:
        print("ℹ️  无待重命名项")
        sys.exit(0)
    print()

    # ── 2. Validate ───────────────────────────────────────────────────
    if not validate(all_rows, rename_rows, strings_xml):
        sys.exit(1)
    print()

    # ── 3. Dynamic reference warnings ─────────────────────────────────
    dyn = dynamic_ref_scan(app_dir / "src", project)
    if dyn:
        print("⚠️  可能需要手动检查的动态/别名引用:")
        for w in dyn:
            print(f"    {w}")
        print()

    # ── 4. Build mapping (sorted by old_key length DESC) ──────────────
    mapping: dict[str, str] = dict(
        sorted(
            ((r["old_key"], r["new_key"]) for r in rename_rows),
            key=lambda kv: len(kv[0]),
            reverse=True,
        )
    )

    # ── 5. Collect files ──────────────────────────────────────────────
    files = collect_files(app_dir)
    n = sum(len(v) for v in files.values())
    print(
        f"📁 扫描 {n} 个文件: "
        f"strings.xml ×{len(files['strings_xml'])}  "
        f"Android XML ×{len(files['android_xml'])}  "
        f"Kt/Java ×{len(files['kotlin_java'])}"
    )
    print()

    # ── 6. Execute ────────────────────────────────────────────────────
    label = "🔍 预览" if args.dry_run else "✏️  执行"
    print(f"{label}重命名:")
    print()
    stats = apply_renames(mapping, files, project, dry_run=args.dry_run)

    # ── 7. Summary ────────────────────────────────────────────────────
    print()
    print(f"📊 合计: {stats['files']} 个文件, {stats['subs']} 处替换")

    zero_def = sorted(k for k, v in stats["per_key_def"].items() if v == 0)
    zero_ref = sorted(k for k, v in stats["per_key_ref"].items() if v == 0)

    if zero_def:
        print(f"\n⚠️  {len(zero_def)} 个 key 在 strings.xml 中 0 次定义命中:")
        for k in zero_def[:25]:
            print(f"    {k}")
        if len(zero_def) > 25:
            print(f"    … 共 {len(zero_def)} 个")

    if zero_ref:
        print(f"\nℹ️  {len(zero_ref)} 个 key 在代码/XML 中 0 次引用命中 (可能为孤立资源):")
        for k in zero_ref[:25]:
            print(f"    {k}")
        if len(zero_ref) > 25:
            print(f"    … 共 {len(zero_ref)} 个")

    # ── 8. Post-apply residual scan ───────────────────────────────────
    if args.apply:
        print("\n🔍 残留扫描…")
        residuals = residual_scan(mapping, app_dir, project)
        if residuals:
            print(f"❌ 发现 {len(residuals)} 处残留旧 key:")
            for r in residuals:
                print(f"    {r}")
            sys.exit(1)
        else:
            print("✅ 自检通过: 无残留旧 key")

    print("\n完成。")


if __name__ == "__main__":
    main()
