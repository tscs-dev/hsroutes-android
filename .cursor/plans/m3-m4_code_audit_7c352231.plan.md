---
name: M3-M4 Code Audit
overview: 对 Milestone 3（网络层 + API 客户端 + 快照缓存 + 启动检查单）和 Milestone 4（双轨下载引擎 + WebView 体系）的代码进行 PRD 符合性审计。
todos:
  - id: fix-bug01-cookie
    content: "BUG-01: 在 PackTransferExecutor.buildDownloadRequest 中读取 task.cookie 并设置 Cookie header"
    status: pending
  - id: fix-bug02-416-leak
    content: "BUG-02: 在 PackTransferExecutor.streamDownload 的 416 重试分支中用 retryResponse.use{} 包裹"
    status: pending
  - id: fix-bug03-lang-pref
    content: "BUG-03: 在 RunStartupChecklistUseCase.run 开头从 DataStore 读取 preferEnglish 写入 interceptor.cachedPreferEnglish"
    status: pending
  - id: fix-bug04-cookiejar
    content: "BUG-04: 在每次下载开始前 clear RedirectCookieJar（需要注入 cookieJar 到 PackTransferExecutor）"
    status: pending
  - id: improve-03-homepage
    content: "IMPROVE-03: 给 resolveWithDetailFlags 增加 homepage 参数，优先用于 noFile/forceView/autoOpen 路径"
    status: pending
  - id: improve-04-snapshot-err
    content: "IMPROVE-04: CatalogSnapshotCache.atomicWrite 在 renameTo 失败时抛异常而非静默删除"
    status: pending
  - id: improve-01-js-bridge
    content: "IMPROVE-01: WebViewConfigurator 场景 1 预留 window.bcs JS Bridge 接口参数（M5 实现时注入）"
    status: pending
  - id: improve-02-css-inject
    content: "IMPROVE-02: ContentRepository 增加主题 CSS 注入 API（M5 传入 Material 3 色值）"
    status: pending
isProject: false
---

# Milestone 3-4 代码审计报告

> 审计范围：`core/network`、`core/webview`、`core/database`、`data/dto`、`data/cache`、`data/repository`、`data/transfer`、`domain/usecase`、`domain/model`、`ui/splash`、`ui/detail`、`di/NetworkModule`、`di/DatabaseModule`、`di/StorageModule`
> 对照文档：`docs/general-plan.md` 第 5-7 节、`docs/audit-report.local.md` AUD-03 / AUD-04

---

## 一、功能完整性总览

### 已正确实现（无需修改）

- **分域 TLS 信任**（PRD 5.2）：`CompositeX509TrustManager`、`IpAwareExtendedTrustManager`（含 `@Keep` 三参方法）、`IpAwareHostnameVerifier` 均按规范实现；`res/raw/isrg_root_x1.pem` + `isrg_root_x2.pem` 存在；`network_security_config.xml` 正确配置 `system + X1 + X2`
- **双 OkHttpClient 隔离**（PRD 5.2）：Catalog 10s/15s 严格校验 vs Download 15s/30s/callTimeout=0 + IpAware + RedirectCookieJar，均作为 Application Interceptor 注册
- **User-Agent 构造**（PRD 5.1）：自定义段已改为追加末尾（旧版是前置），格式匹配 `{baseWebUa} HmmsimRoutes/{versionName} (X-BCS-UUID=...; X-BCS-CLIENT=.../versionCode; Android/sdkInt;)`
- **X-BCS-CHECKSUM 双场景**（AUD-03）：Scene A `"{uuid}114514{yyyyMMddHH}1919.810"`；Scene B `"{packId}B{authorEmail}C{uuid}S{yyyyMMddHH}114514-1919.810"`（含连字符）均正确
- **IpLiteralUtils**（PRD 5.2）：API 29+ 委托 `InetAddresses.isNumericAddress`，API 26-28 纯语法校验，不触发 DNS
- **Room 单表 `download_tasks`**（PRD 6.3）：复合主键 `(packId, platform)`，全部字段齐全，DB 文件名 `tscs_catalog.db`
- **CatalogSnapshotCache**（PRD 6.3）：`.tmp + fsync + renameTo` 原子写入，路径 `context.filesDir/cache/catalog_snapshot.json`
- **DTO 层**：`CatalogResponse`（协议精简）、`PackDetailResponse`（扁平 files）、`UgcDtos`（`PKG`/`VIEW`/`DOWNLOAD` 大写 key）、`UpdateClientInfo`（全部 `SerialName` 映射）均与 PRD 和 AUD 一致
- **CatalogRepository**：ETag 条件请求、304 命中加载快照、200 更新内存+持久化、离线快照加载 — 均按 PRD 6.2 实现
- **SourceDiscoveryService**（PRD 6.2.1）：Last-Source-wins、递归 `Type=Index` BFS + `visitedUrls` 防环 + 深度 5 上限；默认 Index `api.zbx1425.cn,gitee,github` 和默认 Source `api.bvecs.zbx1425.cn` 均匹配 AUD-06
- **UgcRepository**（AUD-04）：`act=popseq2 / view / download / query` URL 格式 `?pkg=...&ver=...&author=...&uuid=...&act=...` 完全匹配
- **TelemetryRepository**（AUD-04）：三类事件 `startup / download / package_remove` 公共字段和附加字段齐全；fire-and-forget via applicationScope
- **UpdateRepository**（PRD 8.3）：`{UPDATE_SERVER}/clients.json` -> `"Official-Android"` 解析正确
- **启动检查单**（PRD 6.2.2）：Phase 0 权限 -> Phase 1 本地并发 (identity+scan) -> Phase 2 源发现 -> Phase 3 supervisorScope 远程同步 (catalog critical, devspec+ugc non-critical)；失败停顿 + 离线入口逻辑正确
- **PackTransferExecutor**（PRD 7.2）：Semaphore(2)、DevSpec 负值 ban 模拟（5-10s 随机延迟 + "Connection reset by peer"）、Range 续传 206/200/416 三分支、PK 魔数 + EOCD 二进制校验、平台安装器部署、旧版清理、遥测上报 — 核心流程正确
- **双轨调度**（PRD 7.2.1）：API 34+ UIDT `setUserInitiated(true)` + `JOB_END_NOTIFICATION_POLICY_DETACH`；API 26-33 WorkManager + `setForeground(FOREGROUND_SERVICE_TYPE_DATA_SYNC)`；UIDT 失败降级 WorkManager
- **ResolveDownloadActionUseCase**（PRD 7.1）：路由优先级 `noFile > sourceChoose > guidedDownload > forceView > autoOpen > direct`；`sourceChoose` 默认 true 且受用户偏好 `chooseSource` 控制；版本冲突阻断 vs 更新放行 — 完全匹配 PRD 表格
- **WebViewConfigurator**（PRD 5.3）：4 场景安全基线 (`allowFileAccess=false`, `allowContentAccess=false`, `geolocation=false`, `saveFormData=false`)、场景 1~4 的 JS/DOM/Cookie/多窗口配置正确；Pre-download 场景正确挂载 DownloadListener + `bcs://startDownload` + `bcs_hint_start_download` + IP 字面量 SSL 放行
- **AndroidManifest**（PRD 3.3）：权限集完整（INTERNET、MANAGE_EXTERNAL_STORAGE、RUN_USER_INITIATED_JOBS、FOREGROUND_SERVICE_DATA_SYNC 等）、`<queries>` 三包名、`requestLegacyExternalStorage`、WorkManager 初始化器移除、UIDT JobService 声明

---

## 二、需要修复的问题

### BUG-01（高）：WebView 拦截的 Cookie 未传递给下载器

[PackTransferExecutor.kt](app/src/main/java/me/zincbox/tscs/data/transfer/PackTransferExecutor.kt) 的 `buildDownloadRequest()` 中完全没有读取 `task.cookie`。而 `DownloadTaskEntity.cookie` 字段已被设计用于存储 WebView `DownloadListener` / `bcs_hint_start_download` 拦截到的 CDN 授权 Cookie。

**后果**：`sourceChoose` 和 `guidedDownload` 场景下 CDN 返回的 auth cookie 丢失，导致下载 302 跳转后可能 403。

**修复方案**：在 `buildDownloadRequest()` 中添加 Cookie header：
```kotlin
if (!task.cookie.isNullOrBlank()) {
    builder.header("Cookie", task.cookie)
}
```

### BUG-02（高）：416 重试分支 Response 资源泄漏

[PackTransferExecutor.kt](app/src/main/java/me/zincbox/tscs/data/transfer/PackTransferExecutor.kt) 第 198-201 行，`416` 分支创建了 `retryResponse` 但未包裹在 `use {}` 中：

```kotlin
val retryResponse = httpClient.newCall(retryRequest).execute()
return streamResponseToFile(task, retryResponse, partFile, 0L, notifId)
```

`streamResponseToFile` 内部通过 `body.byteStream().use {}` 消费了 body，但 OkHttp `Response` 本身也需要关闭（以释放连接）。

**修复方案**：用 `retryResponse.use { ... }` 包裹，或在 `streamResponseToFile` 结束后确保 response 被关闭。

### BUG-03（中）：`cachedPreferEnglish` 未从 DataStore 预热

[ClientMetadataInterceptor.kt](app/src/main/java/me/zincbox/tscs/core/network/ClientMetadataInterceptor.kt) 的 `cachedPreferEnglish` 初始值为 `false`，但在整个启动检查流程中从未从 `AppPreferencesDataSource.preferEnglish` 读取赋值。[RunStartupChecklistUseCase.kt](app/src/main/java/me/zincbox/tscs/domain/usecase/RunStartupChecklistUseCase.kt) 第 73-76 行的 "warm up" 代码只是读取了 `cachedPreferEnglish` 的当前值，没有从 DataStore 写入。

**后果**：已设置 `englishName=true` 的用户，在每次冷启动后所有 HTTP 请求的 `X-BCS-LANG` 仍为系统语言（非 `"en"`），直到用户进入设置页并触发写入。

**修复方案**：在 `RunStartupChecklistUseCase.run()` 的 Phase 1 开始前读取并赋值：
```kotlin
interceptor.cachedPreferEnglish = prefs.preferEnglish.first()
```

### BUG-04（中）：`RedirectCookieJar` 是全局单例，跨下载任务 Cookie 污染

[RedirectCookieJar](app/src/main/java/me/zincbox/tscs/core/network/RedirectCookieJar.kt) 在 `NetworkModule` 中以 `@Singleton` 提供，但 Semaphore 允许 2 个并发下载。两个并发下载的 302 重定向 Cookie 会互相污染。

**修复方案**：在 `PackTransferExecutor.doExecute()` 开始时调用 `cookieJar.clear()`；或将 `RedirectCookieJar` 改为每次下载 session 创建新实例（但需调整 OkHttpClient 构建方式）。考虑到 Semaphore 只有 2 permits 且 CDN 重定向 Cookie 通常是 path-scoped，风险不高，但建议至少在每次下载开始前 clear。

---

## 三、待补充 / 结构改进建议

### IMPROVE-01：场景 1 缺少 `window.bcs` JS Bridge

PRD 5.3 明确要求 RICH_DESCRIPTION 场景开启 JS Bridge（`resizeView`、`popupZoomWeb`）。当前 [WebViewConfigurator.configureRichDescription()](app/src/main/java/me/zincbox/tscs/core/webview/WebViewConfigurator.kt) 未注册任何 `addJavascriptInterface`。

此功能在 M5 实现 `PackDetailScreen` 时需要用到。建议在 M4 阶段预留接口参数（如 `jsBridgeCallbacks: BcsJsBridge?`），M5 实现时注入。

### IMPROVE-02：`ContentRepository` 缺少主题 CSS 注入入口

PRD 6.1.3 要求 "客户端收到后通过 ContentRepository 注入当前 Material 3 明暗主题配色 CSS"。当前 [ContentRepository.fetchPackDescription()](app/src/main/java/me/zincbox/tscs/data/repository/ContentRepository.kt) 仅缓存原始 HTML，不做任何包装。

建议增加一个接受 `themeCssBlock: String` 参数的 public 方法或扩展函数，在返回 HTML 前注入 `<style>` 标签。M5 UI 层负责传入具体的 Material 3 色值。

### IMPROVE-03：`ResolveDownloadActionUseCase.resolveHomepage()` 回退不完整

[ResolveDownloadActionUseCase.kt](app/src/main/java/me/zincbox/tscs/domain/usecase/ResolveDownloadActionUseCase.kt) 第 243-247 行，`CatalogPackageDto.resolveHomepage()` 直接回退到 `file.fileUrl`。但 PRD 7.1 表格中 `noFile` 和 `forceView` 场景应该使用 `homepage`（来自 `PackDetailResponse`，而非 catalog DTO）。

当前 `resolve()` 方法（无 `autoOpen` 参数的简化版本）在 `noFile` 场景下返回 `BrowseOnly(file.fileUrl)` 而非 `BrowseOnly(homepage)`。`resolveWithDetailFlags()` 也有同样问题，因为 `homepage` 没有作为参数传入。

**修复方案**：给 `resolveWithDetailFlags()` 增加 `homepage: String` 参数（从 `PackDetailResponse.homepage` 传入），并在 `noFile` / `forceView` / `autoOpen` 路径中优先使用它。

### IMPROVE-04：`CatalogSnapshotCache.atomicWrite` 静默吞掉 `renameTo` 失败

[CatalogSnapshotCache.kt](app/src/main/java/me/zincbox/tscs/data/cache/CatalogSnapshotCache.kt) 第 70-72 行：
```kotlin
if (!tmp.renameTo(target)) {
    tmp.delete()
}
```
当 `renameTo` 失败时仅删除 tmp，不抛异常也不 log。在极端情况下（文件系统故障），用户以为快照已保存但实际丢失。

建议改为 `throw IOException("Failed to atomically write $target")` 或至少通过 `AppLogger` 记录。

### IMPROVE-05：Manifest 中 Deep Link 和 ZIP 导入 Intent Filter 缺失

PRD 3.3 要求 `bvecontentservice://androidcall/install.html?id={packId}`、`bvecontentservice://pack/{packId}` Deep Link 以及 `ACTION_VIEW`/`ACTION_SEND` for `application/zip` 等 MIME 类型。当前 [AndroidManifest.xml](app/src/main/AndroidManifest.xml) 仅有 `MAIN/LAUNCHER`。

这些明确属于 M6（"联调 bvecontentservice:// Deep Link"），此处仅作确认追踪。

---

## 四、测试覆盖评估

| 测试文件 | 覆盖范围 | 评估 |
| --- | --- | --- |
| `SourceDiscoveryServiceTest` | Last-Source-wins、端点提取、Protocol 版本 | 充分，但未覆盖网络失败/failover |
| `PackTransferExecutorTest` | ZIP 二进制签名校验（8 个用例） | 覆盖良好 |
| `ResolveDownloadActionUseCaseTest` | 全部路由分支（15 个用例） | 覆盖非常充分 |
| `CatalogDtosTest` | DTO 序列化 | 需确认存在 |
| `PackDetailResponseTest` | 详情 DTO 序列化 | 需确认存在 |
| `UgcDtosTest` | UGC DTO 序列化 | 需确认存在 |
| `CatalogSnapshotCacheTest` | 快照读写 | 需确认存在 |
| `TelemetryPayloadTest` | 遥测字段 | 需确认存在 |

缺失的测试：
- `ClientMetadataInterceptor` 请求头注入测试（建议补充 MockWebServer 测试确认跨 redirect 保持）
- `WebViewConfigurator` 场景配置测试（Android instrumented test，可推迟到 M5）
- `CatalogRepository.syncCatalog` 304/200 分支测试

---

## 五、结论

Milestone 3-4 的整体实现质量**良好**，架构分层清晰，核心协议细节（CHECKSUM 双场景、DevSpec ban 模拟、ZIP 二进制校验、UIDT/WorkManager 双轨）均忠实于 PRD。

需要在进入 M5 前修复的阻塞问题：**BUG-01**（Cookie 未传递）和 **BUG-02**（Response 泄漏），这两个会直接影响运行时下载可靠性。**BUG-03**（语言预热）和 **BUG-04**（CookieJar 污染）的影响较小但应一并修复。**IMPROVE-03**（homepage 回退）在 M5 接入详情页时必须解决。