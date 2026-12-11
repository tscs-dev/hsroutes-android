---
name: Milestone 5 审计报告
overview: 对 Milestone 5 (Material 3 双平台自适应 UI 全界面开发) 实现代码进行系统性审计，对照 PRD 第 9 节及相关规范，列出所有偏差与遗漏。
todos:
  - id: e4-ugc-oauth
    content: "高优先级: 实现 UGC 评论区 onCreateWindow OAuth 子窗口 (全屏 Compose Dialog + 子 WebView + baseWebUa)"
    status: pending
  - id: f1-choose-source
    content: "中: SettingsScreen 添加 chooseSource 开关"
    status: pending
  - id: f2-custom-hmm-dir
    content: "中: SettingsScreen 添加 customHmmDir 自定义目录设置 + HL 只读路径展示"
    status: pending
  - id: g1-force-update
    content: "中: AppUpdateDialog 实现 force=true 时禁止关闭 + 隐藏稍后按钮"
    status: pending
  - id: d1-switched-subitems
    content: "中: LibraryScreen InstalledPackCard 下挂载关联换车包子项"
    status: pending
  - id: d2-pause-resume
    content: "中: 下载任务卡片添加暂停/恢复/重试按钮"
    status: pending
  - id: a1-extended-fab
    content: "中: FAB 改用 ExtendedFloatingActionButton + 滚动折叠"
    status: pending
  - id: a2-list-detail-pane
    content: "中: 双栏布局改用 ListDetailPaneScaffold"
    status: pending
  - id: e3-tab-structure
    content: "中: 详情页 Tab 结构对齐 PRD 或回写 PRD 确认变更"
    status: pending
  - id: i2-cancel-order
    content: "低: 修复 cancelDownload 中 deleteByKey / getByKey 执行顺序"
    status: pending
isProject: false
---

# Milestone 5 代码审计报告

> 审计范围：PRD 第 9 节（Material Design 3 自适应界面规范）及关联的第 5.3 节（WebView 安全矩阵）、第 7.1 节（下载前置路由）
> 对照文档：`docs/general-plan.md`、`docs/audit-report.local.md`

---

## A. TscsAppShell (PRD 9.2)

### A-1. FAB 类型不匹配 — 中

**PRD 要求**：COMPACT 布局使用 `ExtendedFloatingActionButton`（滚动时折叠为纯图标）。

**实际实现**：使用的是普通 `FloatingActionButton`（仅图标，无文字），不会随滚动变形。

- [TscsAppShell.kt](app/src/main/java/me/zincbox/tscs/ui/navigation/TscsAppShell.kt) L224, L401

保持当前行为，PRD 里加注。

### A-2. 双栏布局未使用 ListDetailPaneScaffold — 中

**PRD 要求**：MEDIUM/EXPANDED 布局下，探索与车库启用 `ListDetailPaneScaffold` 左右双栏。

**实际实现**：使用自定义 `DualPaneLayout`（`Row` + `weight(0.4f)`/`weight(0.6f)`），不具备 Adaptive 库的自动栏宽调整、导航集成与手势支持。

- [TscsAppShell.kt](app/src/main/java/me/zincbox/tscs/ui/navigation/TscsAppShell.kt) L318-326

进行修改。

### A-3. NavigationRail 底部缺少启动游戏按钮 — 低

**PRD 要求**：MEDIUM/EXPANDED 布局下 `NavigationRail` 底部应含启动游戏按钮。

**实际实现**：FAB 仅在 `selectedDestination == EXPLORE` 时显示在 `Scaffold.floatingActionButton` 位置，不在 NavigationRail 底部。

- [TscsAppShell.kt](app/src/main/java/me/zincbox/tscs/ui/navigation/TscsAppShell.kt) L222-244

进行修改。

---

## B. ExploreScreen (PRD 9.4.1)

### B-1. 缺少同步状态按钮 — 低

**PRD 要求**：SearchBar 右侧应提供同步状态按钮，点击打开 `SyncLogBottomSheet`。

**实际实现**：COMPACT 布局下 `CompactMainScaffold` 没有在搜索栏附近放置同步日志按钮。非 Compact 布局下 `SyncLogBottomSheet` 通过 Shell 层触发，但无可见入口按钮。

去除此功能。更新 PRD。

### B-2. 缺少上传者筛选 — 低

**PRD 要求**：Filter Chip 行应包含「上传者筛选」。

**实际实现**：ViewModel 中有 `uploaderFilter` 字段和 `setUploaderFilter()` 方法，但 `ExploreScreen` UI 中没有对应的下拉 Chip 或选择器。

- [ExploreViewModel.kt](app/src/main/java/me/zincbox/tscs/ui/explore/ExploreViewModel.kt) L49, L110

去除此功能。更新 PRD。

---

## C. PackCard (PRD 9.4.1)

### C-1. 缩略图宽高比不符 — 低

**PRD 要求**：`PackCard` 缩略图应为 16:9。

**实际实现**：使用 `aspectRatio(4f / 3f)`。

- [PackCard.kt](app/src/main/java/me/zincbox/tscs/ui/component/PackCard.kt) L83

保持当前行为。更新 PRD。

### C-2. 缺少 thumbnailLq 渐进式加载 — 低

**PRD 要求**：Coil 3 先加载 `thumbnailLq` 低质量占位图，再渐变至 `thumbnail` 高清图。

**实际实现**：仅加载 `pack.catalog.thumbnail`，未使用 `thumbnailLq` 字段。

- [PackCard.kt](app/src/main/java/me/zincbox/tscs/ui/component/PackCard.kt) L71-83

此行为急需修复。修改行为：列表页只主动下载 thumbnailLq，但是如果缓存里已经有了全尺寸就用全尺寸；Detail 页渐进加载 LQ->全尺寸（注：此处 LQ 只从缓存里取，in hope that 在列表页加载过程中已经加载过了，如果没有就干等全尺寸；此处只主动下载全尺寸。）

### C-3. 仅显示下载计数，缺少浏览计数 — 低

**PRD 要求**：PackCard 底部展示 UGC 浏览/下载计数。

**实际实现**：仅显示下载计数 (`dlCount`)，不显示浏览计数 (`viewCount`)。

- [PackCard.kt](app/src/main/java/me/zincbox/tscs/ui/component/PackCard.kt) L136-149

保持当前行为。更新 PRD。另外：在左侧版本旁边增加显示更新时间（YYYY-mm-dd）。

---

## D. LibraryScreen (PRD 9.4.2)

### D-1. 已安装卡片下缺少换车包子项 — 中

**PRD 要求**：每张匹配远程目录的作品卡片内，若该作品在 H2 目录存在换车派生包，应以缩进子项挂于卡片下方（显示 `→ 换车: (列车列表)` 与独立删除按钮）。

**实际实现**：换车包仅作为独立的"孤立换车包"(`orphanedSwitched`) 分区展示。有父包的换车包不会出现在 `InstalledPackCard` 下方。

- [LibraryScreen.kt](app/src/main/java/me/zincbox/tscs/ui/library/LibraryScreen.kt) L196-209 (InstalledPackCard 无子项)
- [LibraryViewModel.kt](app/src/main/java/me/zincbox/tscs/ui/library/LibraryViewModel.kt) L111 (`orphaned` 只过滤了父包不在已安装列表的)

进行实现。

### D-2. 下载任务缺少暂停/恢复/重试按钮 — 中

**PRD 要求**：活动下载队列卡片应支持暂停、继续、重试与取消。

**实际实现**：仅提供取消 (`cancelTask`) 按钮。

- [LibraryScreen.kt](app/src/main/java/me/zincbox/tscs/ui/library/LibraryScreen.kt) L354

保持当前行为。更新 PRD。

### D-3. "全部更新"按钮为占位实现 — 低

**PRD 要求**：全平台更新横幅的「全部更新」按钮应逐一入队全部可更新 `(pack, platform)` 条目。

**实际实现**：点击后仅弹出 Toast "全部更新功能开发中"。

- [LibraryScreen.kt](app/src/main/java/me/zincbox/tscs/ui/library/LibraryScreen.kt) L152

整体移除 “全部更新” 功能，更新 PRD。修改：在任何排序下，都将有更新的包优先排在列表顶部。

---

## E. PackDetailPane (PRD 9.4.3)

### E-1. 缺少主页链接与举报联系方式 — 低

**PRD 要求**：可展开的完整元数据列表应包含 `identifier`、时间戳、上传者及其简介弹窗入口、原作者、**主页链接**、**举报联系方式**。

**实际实现**：元数据区只展示 `identifier`、时间戳、上传者、原作者。缺少 `homepage` 链接行与 `contact` 举报入口。

- [PackDetailPane.kt](app/src/main/java/me/zincbox/tscs/ui/detail/PackDetailPane.kt) L293-307

缺少 homepage 和 contact，需要添加。不过 PRD 表述有误，contact 是联系上传者而不是举报。另外：检查数据模型，有些包可能分别有：线路包本身的网站、上传者和原作者的相关网站、上传者和原作者的联系信息。评估 UI/UX 考虑如何展示。

### E-2. 缺少上传者简介弹窗 — 低

**PRD 要求**：上传者行应可点击，弹出上传者简介（调用 `/v2/mobile/description?uploader=...`）。

**实际实现**：上传者名称为纯文本，不可点击，`ContentRepository.fetchUploaderDescription` 已实现但未在 UI 中使用。

这是一个主要功能。上传者简介页上方是标题、信息表格、富文本简介，然后下方是这位所上传的线路的卡片。这要求我们支持多层导航和返回（列表->线路->上传者->另一个线路……）。评估如何实现这一点。

### E-3. Tab 结构与 PRD 不一致 — 中

**PRD 要求**：二级 `PrimaryTabRow`，包含 `[线路简介]`（渲染服务端 HTML）与 `[玩家评论]`（懒加载 UGC WebView）。

**实际实现**：

1. 使用 `SecondaryScrollableTabRow` 而非 `PrimaryTabRow`。
2. Tab 名为「下载」和「评论」，不是「线路简介」和「玩家评论」。
3. HTML 简介渲染在 Tab Row **上方**（与元数据连续滚动），Tab 下方放置的是平台操作卡。
4. 点击「评论」Tab 不切 Tab，而是全屏跳转 `UgcCommentsScreen`。

- [PackDetailPane.kt](app/src/main/java/me/zincbox/tscs/ui/detail/PackDetailPane.kt) L339-367

**说明**：这个结构决策在 UX 上可能是合理的（将简介放在滚动流中让用户先看到，操作卡放在下方），但与 PRD 文字描述有明显偏差。如果有意为之，应回写 PRD。

现有行为是预期行为，更新 PRD。

### E-4. UGC 评论 OAuth 子窗口未实现 — 高

**PRD 要求**：UGC 评论区需要 `onCreateWindow` 创建全屏 Compose Dialog 承载 GitHub OAuth 子窗口，`onCloseWindow` 时关闭并刷新。

**实际实现**：`WebViewConfigurator.configureUgcComment()` 中 `onCreateWindow` 返回 `false`，这意味着 GitHub OAuth 登录弹窗不会被打开，用户无法在评论区登录评论。

- [WebViewConfigurator.kt](app/src/main/java/me/zincbox/tscs/core/webview/WebViewConfigurator.kt) L288-298

进行修复。

---

## F. SettingsScreen (PRD 9.5)

### F-1. 缺少 chooseSource 开关 — 中

**PRD 要求**：设置项应包含 `chooseSource`（启用多源选择页，默认 `true`）。

**实际实现**：`AppPreferencesDataSource` 中已有 `chooseSource` 键，`strings.xml` 中也有对应字符串（`settings_choose_source`），但 `SettingsScreen` 中未渲染此开关。

- [SettingsScreen.kt](app/src/main/java/me/zincbox/tscs/ui/settings/SettingsScreen.kt) — 网络 Section 只有 UGC 开关和源配置

移除这一功能。

### F-2. 缺少 customHmmDir 自定义目录设置 — 中

**PRD 要求**：设置项 `customHmmDir`（自定义 Hmmsim 2 目录路径），同时只读展示 Hmmsim Legacy 下载目录路径。

**实际实现**：`AppPreferencesDataSource` 中有 `customHmmDir` 键，`strings.xml` 中有 `settings_hmm_dir` 和 `settings_hl_dir_readonly` 字符串，但 `SettingsScreen` 中未渲染此设置项。

移除这一功能。

### F-3. 缺少缓存清理功能 — 低

**PRD 要求**：设置页诊断区应提供清理目录快照/图片/ZIP 检查缓存的按钮。

**实际实现**：无任何缓存清理入口。

这个功能放到此后轮次实施。

### F-4. 缺少开源组件许可详情 — 低

**PRD 要求**：展示 GPL v3 与开源组件许可说明。

**实际实现**：仅一行文字 `"本软件以 GNU General Public License v3 授权开放源代码"`，无法查看具体的第三方库许可信息。

这个功能放到此后轮次实施。

---

## G. AppUpdateDialog (PRD 8.3)

### G-1. 缺少强制更新行为 — 中

**PRD 要求**：当 `remote.force == true` 时，禁止返回键与外部点击关闭对话框，隐藏"稍后"按钮。

**实际实现**：`AlertDialog` 始终 `onDismissRequest = onDismiss`，始终显示"稍后"按钮，不检查 `force` 标志。

- [AppUpdateDialog.kt](app/src/main/java/me/zincbox/tscs/ui/settings/AppUpdateDialog.kt) L36-63

这个功能放到此后轮次再讨论。

### G-2. 缺少 SpecialVer 匹配消息弹窗逻辑 — 低

**PRD 要求**：若当前客户端版本匹配 `SpecialVer` 且 `SpecialMsg_LO/EN` 非空，应单独弹出消息提示框（与版本更新弹窗分离）。

**实际实现**：`SpecialMsg` 在 `AppUpdateDialog` 中作为更新描述的附加文本显示，不是独立弹窗，且没有版本匹配逻辑。

这个功能放到此后轮次再讨论。

---

## H. WebView 安全矩阵 (PRD 5.3) 补充审计

### H-1. UGC 场景 onCreateWindow 未实现（同 E-4）

### H-2. Scenario 4 OAuth 子窗口应使用原始 baseWebUa — 低

**PRD 要求**：评论区 `onCreateWindow` 打开非 BCS 域名的第三方 OAuth 登录弹窗时，子窗口使用原始 `baseWebUa` 以免向第三方暴露 `X-BCS-UUID`。

**实际实现**：由于 `onCreateWindow` 返回 `false`，此安全特性也未实现。

需要修复。

---

## I. 结构性问题

### I-1. PackDetailPane 过度依赖原始 OkHttp 调用 — 低

`PackDetailViewModel.fetchPackDetail()` 直接注入 `OkHttpClient` 并手动构造 Request 调用 `/v2/mobile/packages/:identifier`，而非通过 Repository 层。这违反了架构分层原则（`ui` 层不应直接操作网络），且缺少 Header 注入（依赖 OkHttpClient 的 Interceptor 链而非显式）。

- [PackDetailViewModel.kt](app/src/main/java/me/zincbox/tscs/ui/detail/PackDetailViewModel.kt) L184-198

建议将此请求移至 `CatalogRepository` 或新建专用 Repository 方法。

需要修复。

### I-2. cancelDownload 中读取已删除记录 — 低

`PackDetailViewModel.cancelDownload()` 先调用 `deleteByKey` 删除记录，然后又调用 `getByKey` 试图读取已删除的记录以获取 `tempFilePath` 清理 `.part` 文件。逻辑顺序需要交换。

- [PackDetailViewModel.kt](app/src/main/java/me/zincbox/tscs/ui/detail/PackDetailViewModel.kt) L304-314

需要修复。

---

## J. 审计总结

| 严重度 | 数量 | 说明 |
|--------|------|------|
| **高** | 1 | E-4: UGC OAuth 登录不可用 |
| **中** | 8 | A-1 FAB类型, A-2 双栏布局, D-1 换车子项, D-2 暂停/恢复, E-3 Tab结构, F-1 chooseSource, F-2 customHmmDir, G-1 强制更新 |
| **低** | 12 | 缺少同步按钮、上传者筛选、缩略图比例、thumbnailLq、浏览计数、全部更新、主页链接/举报/简介弹窗、缓存清理、许可详情、SpecialVer、架构分层、cancelDownload 顺序 |

Milestone 5 的核心功能框架已搭建完整——四大页面（探索/车库/公告/设置）、详情面板、双平台操作卡片、WebView 四场景配置、下载前置路由状态机均已正确连通。唯一的**高优先级**阻断项是 UGC 评论区的 OAuth 子窗口需要在 M6 之前补全。**中优先级**项主要是设置页缺少两个配置项 (chooseSource / customHmmDir)、强制更新逻辑、以及一些 UI 结构与 PRD 措辞的偏差。