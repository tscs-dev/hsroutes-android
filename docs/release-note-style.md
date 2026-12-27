# Release Notes 写作规范

本规范用于指导 AI Agent 为本项目生成面向终端用户的 Release Notes。产出内容为**单一统一版本**，同时用作仓库 Releases 描述与 App 内更新说明。

---

## 1. 硬性格式规范

### 1.1 文档骨架与双语顺序
- 必须包含版本标题，格式为 `## vX.Y.Z — YYYY-MM-DD`（使用 ISO 8601 日期与全角破折号或 `—` 两侧各留一空格）。
- **简体中文在前，英文在后**，中间使用 `---` 水平分隔线隔开。中英文内容、条目数量、顺序及事实信息必须严格 **1:1 对应**。
- 版本标题只在顶部出现一次，不在英文部分重复。
- 除版本标题（`##`）外，**禁止在正文中使用任何 Markdown 标题（`###`、`####` 等）**。

### 1.2 块级结构与空白控制（重要）
为避免常见 Markdown 渲染器在标题、段落与列表间产生过多空白，必须遵守以下排版结构：

1. **摘要段**：紧跟在版本标题（及英文部分 `---`）之后，用 1–2 句话概括本次发布最核心的变化。
2. **破坏性变更引用块**：若有破坏性变更，必须使用普通引用块 `>` 置于摘要之后、列表之前（不要使用 GitHub 专属的 `[!WARNING]` 语法，以保证 App 内渲染兼容性）。
   - 单条破坏性变更：直接写成 `> **破坏性变更** 内容。`
   - 多条破坏性变更：在同一个 `>` 块内使用紧凑列表（如 `> **破坏性变更**  ` 后接 `> - 条目`）。
3. **无标题的粗体标签行 + 单层紧凑列表**：
   - 分类标签使用独立一行的粗体文本，**行尾必须加两个半角空格**（确保在非 CommonMark 严格解析器中也能正确换行）。
   - **粗体标签行与紧随其后的列表首项之间不留空行**。
   - 列表内部各条之间不留空行。
   - **上一个列表结束与下一个粗体标签行之间必须保留一个空行**（防止 CommonMark 的 lazy continuation 将新标签吞入上一条列表项）。
4. **禁止两层嵌套列表**，确保窄屏移动端有充足阅读宽度。
5. **禁止使用任何 emoji、装饰符号或感叹号**。

### 1.3 分类词表与固定顺序
严格按以下顺序排列。**无对应内容的分类必须整节省略**，不得保留空标签或写“无”。

| 顺序 | 中文标签 | 英文标签 | 容器形式 | 适用范围 |
| --- | --- | --- | --- | --- |
| 1 | `破坏性变更` | `Breaking` | `>` 引用块 | 不兼容旧版本/旧系统/旧配置、需要用户主动迁移或调整的变更 |
| 2 | `新功能` | `New` | 粗体标签行 + 列表 | 用户可感知的新增功能或能力 |
| 3 | `变更` | `Changed` | 粗体标签行 + 列表 | 非破坏性的既有行为调整、默认设置变更或可量化的性能改进 |
| 4 | `即将废弃` | `Deprecated` | 粗体标签行 + 列表 | 计划在未来版本移除的功能或配置 |
| 5 | `问题修复` | `Fix` | 粗体标签行 + 列表 | 用户可感知的缺陷修复 |
| 6 | `安全修复` | `Security` | 粗体标签行 + 列表 | 安全漏洞修复（重大安全版本应在摘要首句突出） |

---

## 2. 写作与风格规范

### 2.1 语态与人称
- **无主语的客观短句**：禁止使用第一/第二人称（禁止 `我们 / 你 / 您 / We / You / Our`）。
- 直接陈述事实、行为或动作：
  - 中文：`新增……`、`支持……`、`调整为……`、`移除……`、`将于 YYYY-MM-DD 停止支持`
  - 英文：`Add…`、`Support…`、`Require…`、`Change…`、`Deprecate…`、`Remove…`
- **保留时间锚点**：按 *Google Developer Documentation Style Guide* 的例外原则，Release Notes 带有明确发布日期，允许在需要时准确表述变更生效时间。

### 2.2 差异化信息密度
- **`新功能` / `变更` / `即将废弃` / `安全修复`**：使用 TeX `\paragraph` 式的行内粗体短标题引导，后接空格与简短正文（无冒号）：
  - 格式：`- **短标题** 正文说明。`
- **`问题修复`**：**不加行内短标题**，且去掉重复的“修复……的问题” / “Fix ...”句式，直接用简洁短句陈述已解决的现象（因为父级标签已表明是修复）。

### 2.3 各类条目的必含信息
- **摘要**：按重要程度优先概括最影响用户的变更（兼顾应用商店产品页的折叠预览）。
- **破坏性变更**：写明受影响范围、旧版本可用性及**用户必须采取的操作**。关键迁移步骤必须直接写在正文中，不得只留外部链接。
- **新功能**：说明对用户的实际用途，以及**入口/操作方式**（例如 `设置 → 快捷键` / `Settings → Shortcuts`）。
- **即将废弃**：写明停止支持的**具体日期或版本号**、**替代方案**，以及对既有数据的影响。
- **安全修复**：仅客观陈述修复内容，不得提前披露可被利用的漏洞细节；若有 CVE 或安全公告，在句末附编号或链接（同时提醒维护者单独发布 Repository Security Advisory）。
- **中英文标点**：中文使用全角标点与盘古之白习惯（中文与英文/数字间留空格，如 `macOS 13`、`50 MB`、`v2.3.x`）；英文使用半角标点。UI 菜单路径统一使用 `→`。

---

## 3. 内容筛选与事实约束

1. **面向用户编纂，禁止直接倾倒提交记录**：不得将 raw `git log`、合并记录、`chore` / `refactor` / `style` / `ci` / `test`、依赖小版本升级（除非影响兼容性或安全）写入 Release Notes。
2. **描述用户可见结果，而非代码实现**：不出现内部类名、函数名、私有代号、无上下文的 Jira 编号或文件名（除非该名称本身就是用户配置的接口/文件）。
3. **禁止捏造与注水**：所有条目必须严格源自实际的代码 diff、PR、Issue 或维护者输入。没有依据的收益不得臆测；若某版本确无显著功能变化，直接精炼写出实际修复即可，不要凑字数。
4. **禁止夸大与空洞修辞**（遵循 *Google Style Guide — Excessive claims*）：除非提供实测量化数据，否则禁止使用 `大幅提升 / 完美解决 / 极速 / 丝滑 / 无缝 / 稳健` 及 `blazing fast / lightning fast / seamless / robust / dramatically / simply / easily` 等词。
5. **平台合规意识**：若发布文本可能同步至移动端应用商店，避免在通用描述中不当提及竞争移动平台名称或进行促销/诱导评分（参考 Apple Guideline 2.3.10 与 Google Play 政策）。
6. **人工复核**：Agent 产出的是可直接审阅的发布草稿，正式发布前应由维护者核对版本号、日期、UI 路径与破坏性变更表述。

---

## 4. 禁用写法对照

| 反模式 | 错误示例 | 正确示例 |
| --- | --- | --- |
| 拟人/团队视角 | 我们非常高兴地为你带来了离线导出功能！ | 支持将整个文件夹离线导出为 Markdown 或 PDF 压缩包。 |
| 第二人称说教 | 你必须把系统升级到 macOS 13 才能继续用。 | 最低系统要求调整为 macOS 13 及以上版本。 |
| 零信息量套话 | 修复了一些已知问题，优化了整体体验。 | 弱网环境下同时编辑同一篇文档时，偶发丢失末尾段落。 |
| 内部开发视角 | 重构 `SyncManager` 并修复 race condition (#412)。 | 弱网环境下同时编辑同一篇文档时，偶发丢失末尾段落。 |
| 夸大/空洞修辞 | 全新引擎带来丝滑极速的导出体验。 | 导出超过 100 页 PDF 的耗时从 12 秒降至 4 秒。 |
| 废弃项缺迁移路径 | 移除对旧版 WebDAV 认证的支持。 | 旧版 WebDAV 基础认证将于 2027-03-31（v3.0.0）停止支持。请在此前切换至 App Token 认证，原有数据不受影响。 |
| 冗余修复句式（在 Fix 下） | **问题修复** → `- 修复了导出 PDF 时表格边框异常的问题。` | **问题修复** → `- 深色模式下导出 PDF 时，表格边框显示异常。` |
| 过度装饰 | `### 🎉 新功能` | `**新功能**··`（行尾两个空格） |

---

## 5. 输出模板

（以下 `**标签**` 行尾实际均包含两个半角空格；无内容的分类整节删除。）

```markdown
## vX.Y.Z — YYYY-MM-DD

<一句中文摘要，按重要程度概括本次发布。>

> **破坏性变更** <受影响范围、旧版本状态及必要操作。>

**新功能**  
- **<短标题>** <功能说明及操作入口。>

**变更**  
- **<短标题>** <行为变更或量化改进。>

**即将废弃**  
- **<短标题>** <停止支持的日期/版本、替代方案及数据影响。>

**问题修复**  
- <直接陈述已修复的用户可见现象。>

**安全修复**  
- **<CVE/短标题>** <客观安全修复说明及公告链接。>

---

<One-sentence English summary prioritizing the most significant change.>

> **Breaking** <Scope of impact, legacy version status, and required action.>

**New**  
- **<Short title>** <What it does and where to access it.>

**Changed**  
- **<Short title>** <Behavior change or quantified improvement.>

**Deprecated**  
- **<Short title>** <End-of-support date/version, replacement, and data impact.>

**Fix**  
- <Concise statement of the resolved user-facing symptom.>

**Security**  
- **<CVE/Short title>** <Objective fix description and advisory link.>
```

---

## 6. 完整参考示例

```markdown
## v2.4.0 — 2026-12-27

本次更新新增离线批量导出与自定义快捷键，调整最低系统要求，并修复弱网同步与 PDF 导出问题。

> **破坏性变更** 最低系统要求调整为 macOS 13 或 iOS 17 及以上版本。旧系统上已安装的 v2.3.x 仍可继续运行，但不再接收新功能与安全修复。

**新功能**  
- **离线批量导出** 将整个文件夹打包导出为 Markdown 或 PDF 压缩包（桌面端右键文件夹、移动端长按后选择「导出」）。
- **自定义全局快捷键** 在「设置 → 快捷键」中修改快速记录、全局搜索和切换主题的组合键。

**即将废弃**  
- **旧版 WebDAV 基础认证** 将于 2027-03-31（v3.0.0）停止支持。请在此前前往「设置 → 同步」切换至应用令牌（App Token）认证，原有同步数据不受影响。

**问题修复**  
- 弱网环境下同时编辑同一篇文档时，偶发丢失末尾段落。
- 深色模式下导出 PDF 时，表格边框显示异常。
- 导入超过 50 MB 的备份文件时，进度条停留在 99%。

---

This release adds offline batch export and customizable shortcuts, updates minimum OS requirements, and fixes unstable-network sync and PDF export issues.

> **Breaking** Require macOS 13 or iOS 17 and later. Existing v2.3.x installations on older OS versions remain usable but no longer receive updates or security fixes.

**New**  
- **Offline batch export** Save entire folders as Markdown or PDF archives without a network connection (right-click a folder on desktop or long-press on mobile, then select Export).
- **Custom global shortcuts** Configure keybindings for quick capture, global search, and theme switching under Settings → Shortcuts.

**Deprecated**  
- **Legacy WebDAV Basic Auth** Support ends on 2027-03-31 (v3.0.0). Switch to App Token authentication under Settings → Sync beforehand; existing synced data is unaffected.

**Fix**  
- Occasional loss of trailing paragraphs when editing the same document concurrently on unstable networks.
- Malformed table borders in PDF exports under dark mode.
- Backup imports larger than 50 MB stalling at 99% progress.
```

---

## 7. Agent 交付前自检清单

- [ ] 顶部包含唯一版本标题 `## vX.Y.Z — YYYY-MM-DD`，正文无其他 `#` 标题。
- [ ] 简体中文在前、`---` 在中、英文在后，双方条目与事实严格 1:1 对应。
- [ ] 所有粗体标签行末尾均有两个半角空格；标签行与列表之间无空行；列表结束与下一个标签行之间有且仅有一个空行。
- [ ] 无嵌套列表、无 emoji、无感叹号、无 `[!WARNING]` 等平台专属语法。
- [ ] 全文无 `我们 / 你 / 您 / We / You / Our`，无内部实现术语，无未量化的夸大词或空洞套话。
- [ ] 破坏性变更置于 `>` 引用块并写明用户必需操作；废弃项包含具体日期/版本与替代方案；空分类已整节省略。
- [ ] 所有变更均可在提供的 diff / PR / Issue 中找到依据，无捏造内容。
