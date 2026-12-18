import re
import sys
from pathlib import Path


def extract_i18n_notes(plan_path: Path, out_path: Path, only_commented: bool = False) -> int:
    in_section_3 = False
    current_group = None
    groups: list[tuple[str, list[tuple[str, str, str]]]] = []

    for raw_line in plan_path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()

        if re.match(r"^##\s+3\.", line):
            in_section_3 = True
            continue
        if in_section_3 and re.match(r"^##\s+", line):
            break
        if not in_section_3:
            continue

        if line.startswith("### "):
            current_group = (line.removeprefix("### ").strip(), [])
            groups.append(current_group)
            continue

        if not line.startswith("|") or current_group is None:
            continue

        cols = [c.strip() for c in line.strip("|").split("|")]
        if len(cols) < 6 or not cols[0].isdigit():
            continue

        _, _old_key, new_key, value, action, note = cols[:6]
        if action == "跳过":
            continue
        if only_commented and not note:
            continue

        key = new_key.strip("`")
        current_group[1].append((key, value, note))

    out_lines = [
        "# HSRoutes i18n Key 注释",
        "",
        f"> 由 `{plan_path.name}` 自动提取。",
        "",
    ]
    total = 0
    for title, rows in groups:
        if not rows:
            continue
        out_lines += [
            f"## {title}",
            "",
            "| key | 默认值 | i18n 注释 |",
            "|---|---|---|",
        ]
        for key, value, note in rows:
            out_lines.append(f"| `{key}` | {value} | {note} |")
            total += 1
        out_lines.append("")

    out_path.write_text("\n".join(out_lines), encoding="utf-8", newline="\n")
    return total


if __name__ == "__main__":
    args = [a for a in sys.argv[1:] if a != "--only-commented"]
    only_commented = "--only-commented" in sys.argv[1:]
    src = Path(args[0]) if len(args) >= 1 else Path("strings-rename-plan.md")
    dst = Path(args[1]) if len(args) >= 2 else Path("i18n-notes.md")
    count = extract_i18n_notes(src, dst, only_commented=only_commented)
    print(f"已提取 {count} 条记录 -> {dst}")
