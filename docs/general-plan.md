# TSCS (Hmmsim Routes 客户端重写项目) 产品需求与技术架构规范

| 文档属性                       | 内容                                                         |
| :----------------------------- | :----------------------------------------------------------- |
| **项目名称**                   | TSCS（对外显示名称：`Hmmsim Routes`，旧称 BVE Content Service Client / BCSC） |
| **应用包名 (`applicationId`)** | `me.zincbox.tscs`（旧版包名为 `tk.zbx1425.bvecontentservice`） |
| **开源许可证**                 | GNU General Public License v3.0 (GPL v3)                     |
| **目标平台**                   | Android 8.0 (`minSdk = 26`) 至 Android 17 (`targetSdk = 37`, `compileSdk = 37`) |
| **后端协议**                   | OBPkg Mobile REST API (`/v2/mobile/*`) + BCS 辅助服务 (`sources.json` / `devspec.json` / UGC / Telemetry / Update) |
| **支持游戏平台**               | `hmmsim`（徽章 **`H2`**，Hmmsim / Hmmsim 2）与 `hmmsimlegacy`（徽章 **`HL`**，Hmmsim Legacy） |
| **UI 设计体系**                | Jetpack Compose + Material Design 3 Adaptive                 |

---

## 1. 产品背景与系统边界

### 1.1 业务概述与双平台游戏关系
本客户端服务于 Android 平台的两代 Hmmsim 铁路模拟游戏：

| 平台标识 (`platform`) | UI 简写徽章 | 对应游戏 | 包名与版本识别规则 | 客户端落盘目录 | 游戏加载机制 |
| :-------------------- | :---------- | :------- | :----------------- | :------------- | :----------- |
| `hmmsim` | **`H2`** | Hmmsim / Hmmsim 2 | `com.Jeminie.Hmmsim2` 且 `versionName < 2.0.0`；或初代 `com.Jeminie.Hmmsim` | `/storage/emulated/0/Hmmsim/`（支持设置自定义） | 游戏启动自动扫描该目录下全部 `.zip` 文件（含 `.` 开头文件），落盘即安装，删除即卸载 |
| `hmmsimlegacy` | **`HL`** | Hmmsim Legacy（较 Hmmsim 2 更新） | `com.Jeminie.Hmmsim2` 且 `versionName >= 2.0.0` | `/storage/emulated/0/HSRoutesDownload/` | 游戏数据位于受限 `Android/data` 目录，客户端无法直写；文件下载至共享目录后，用户在游戏内文件选择器二次选择导入（不隐藏 `.` 开头文件，隐藏零宽编码段并正常展示可见 `Identifier`）。架构预留 `PlatformInstaller` 接口，便于未来对接游戏侧 `ContentProvider` |

**重要互斥特性**：`Hmmsim 2` 与 `Hmmsim Legacy` 共享包名 `com.Jeminie.Hmmsim2`，在 Android 系统上**安装互斥**（同一台设备同一时刻最多只能安装其中之一）；但用户在换装或来回切换两个版本游玩时，两个存储文件夹可能**同时存有历史文件**。

本客户端核心职责：
1. 在启动检查单（Splash Screen）阶段完成权限确认、设备身份仲裁、本地双目录扫描，以及远程单源发现、`/v2/mobile/catalog` 目录同步、`devspec.json` 与 UGC 热度拉取；
2. 面向 **`H2`** 与 **`HL`** 双平台提供浏览、筛选、任意已验证版本下载与一键更新，并按平台原子部署至各自目标目录；
3. 统一管理本地双目录资产（含正常匹配包、远程已下架的 BCS 包、换车派生包、外部普通 ZIP 包）；
4. 提供「换车」功能（仅适用于 `H2` 目录下的合规线路包与列车包）；
5. 接收外部应用通过 `ContentProvider` 传入的 `.zip` 文件并校验导入；
6. 承载 UGC 玩家评论、浏览量/下载量统计、遥测上报（Telemetry）与浏览器跳转式应用更新检查。

### 1.2 新包名沙盒隔离与旧版兼容边界
新版采用全新 `applicationId = "me.zincbox.tscs"`，与旧版（`tk.zbx1425.bvecontentservice`）处于完全隔离的应用沙盒中：
1. **禁止**编写读取旧版内部私有目录（如旧版 `SharedPreferences`）的迁移代码。
2. 老用户的设备身份（`UUID`）与已安装线路包资产，**必须**在用户授予外部存储访问权限后，通过扫描外部共享存储目录自动恢复与识别。
3. **旧版共存检测**：新版**必须**通过 `<queries>` 检测设备上是否仍安装有 `tk.zbx1425.bvecontentservice`。若检测到共存，**应当**在界面展示非阻塞式提示条，说明本地线路包与设备 ID 已继承，并提供调起系统卸载界面（`Intent.ACTION_DELETE`）的快捷入口，以避免抢占 `bvecontentservice://` Deep Link 与 `.zip` 文件打开关联。

---

## 2. 模块 0：开工前旧代码基准审计（Pre-Flight Legacy Audit）

在编写业务逻辑或移除旧代码前，编码 Subagent **必须**先检索仓库内旧版源码的以下 6 个区域，提取精确常量、公式与解析状态机，并将其固化为新工程的 JUnit 单元测试用例，确保字节级向后兼容。

| 审计编号   | 旧版代码参考模块                                           | 必须核对并固化的精确规格                                     |
| :--------- | :--------------------------------------------------------- | :----------------------------------------------------------- |
| **AUD-01** | `PackListManager` / `PackLocalManager`                     | 1. `encodeInvisibleString` 与 `decodeInvisibleString`：ASCII 字符转 2 位八进制（前补零），数字 `0-7` 与零宽字符 `\u200B, \u200C, \u2060, \uFEFF, \u202A, \u202B, \u200D, \u202D` 的精确映射顺序，以及分隔符 `BCS_DELIMITER = '\u202C'`。<br>2. 标准下载包文件名格式：`.{enc("bcs")}\u202C{enc(version)}\u202C{packID}\u202C.zip`（其中元数据段为零宽编码，`packID` 为正常可见字符；`H2` 与 `HL` 平台共用该格式，无需特殊变体）。<br>3. 换车包文件名格式：`.{enc("bct")}\u202C{routeID}\u202C  (train1, train2)\u202C.zip`（核对 `routeID` 是否编码，以及分隔符后两个前导空格的精确解析规则）。 |
| **AUD-02** | `Identification`                                           | 1. 旧版外部隐藏文件名：`.{encodeInvisibleString("INSTALLATION")}thumbnails`。<br>2. 旧版全部 4 个外部存储候选路径。<br>3. 旧版三行文本格式：`AES/CBC/PKCS5Padding` 密文、随机密钥行、`SHA-256` 校验行的排列顺序与解密校验流程。 |
| **AUD-03** | `HttpHelper` / `PackDownloadManager`                       | 1. 默认防盗链请求头 `Referer: https://anti-hotlink.zbx1425.cn`。<br>2. `X-BCS-CHECKSUM` 在“常规 API / 图片请求”（基于 UUID + 日期）与“包文件下载请求”（基于 PackID + AuthorEmail + UUID + 日期）两种场景下的精确字符串拼接顺序、盐值（如有）、日期格式字符串及所用的 `TimeZone`。 |
| **AUD-04** | `MetadataManager`、`UGCManager`、`Telemetry*`、`Update*`   | 1. 核对 `sources.json`、`/index/devspec.json`、`/clients.json` 的相对路径拼接规则与 JSON 字段名（如 `SpecialVer`、`SpecialMsg_LO/EN`、`Notice`、`NoticeOnlyForThrottled`、`Throttle` 等）。（注：旧 `/index/packs.json`、`/index/authors.json`、`/index/description.php` 已被第 6 节 `/v2/mobile/*` Go REST API 替代，无需再对接 PHP 兼容端点。）<br>2. 核对 `UGCManager` 的 URL Query 参数（`pkg`, `ver`, `author`(=uploader email), `uuid`, `act=view/download/query/popseq2`）与返回 JSON 结构（`VIEW`, `DOWNLOAD`, `PKG`）。<br>3. 核对 `startup`、`download`、`package_remove` 三类遥测事件 POST JSON 的精确字段定义。 |
| **AUD-05** | `ZipPackage` / `TrainSwitchManager`                        | **必须逐行对照旧代码还原逻辑，禁止自行简化为正则表达式**：<br>1. `ZipPackage.IsHmmsimPack` 的 5 项判定条件：存在 `railway/object/` 条目、存在 `train/` 条目、存在 `railway/route/` 条目、存在根目录 `routes.txt`、且**不存在** `railway/route/routes.txt`。<br>2. `TrainSwitchManager` 对 BVE 线路文件的词法切分与 `With` 命名空间状态机（追踪 `With Train` 上下文及 `Train.Folder`、`Train.File`、`.Folder`、`.File` 指令）、生成文件名 `({trainName}) {routeName}`、新 `routes.txt` 格式、以及输出 ZIP 的禁止分发 Comment 文本。 |
| **AUD-06** | 默认配置资源 (`strings.xml` / `PrefManager`)               | 核对内置默认 Index Server URL（`https://api.zbx1425.cn/bcs-index,http://api.zbx1425.cn/bcs-index`）与默认 Source Server 回退地址。 |

---

## 3. 工程配置与架构分层

### 3.1 构建与依赖规范
- **包名与命名空间**：`applicationId = "me.zincbox.tscs"`，`namespace = "me.zincbox.tscs"`。所有源码包路径统一置于 `me.zincbox.tscs` 下。
- **SDK 版本**：`minSdk = 26`，`targetSdk = 37`，`compileSdk = 37`（若构建机本地最高稳定版 Android SDK 为 `36`，允许将 `compileSdk` 与 `targetSdk` 对齐至本地最高稳定版，但代码实现**必须**遵守 Android 15–17 后台服务与存储行为规范）。
- **工具链**：JDK `17`，Kotlin `2.1.21+`，启用 Compose Compiler Gradle Plugin、KSP 与 `kotlinx.serialization`。
- **架构模式**：单模块 `:app`，内部按职责严格划分为 `core`、`data`、`domain`、`ui` 四层，遵循单向数据流（UDF）。`core`、`data`、`domain` 层**禁止**引用任何 `ui` 层类型。

#### `gradle/libs.versions.toml` 基准依赖清单

用户：以下列出的版本可能不准确，需要网络复查，以及网络搜索参考 Jetpack Compose 相关文档，例如 https://developer.android.com/develop/ui/compose/tutorial?hl=zh-cn 。

```toml
[versions]
agp = "8.9.1"
kotlin = "2.1.21"
ksp = "2.1.21-2.0.1"
coroutines = "1.10.2"
serializationJson = "1.8.1"
composeBom = "2026.03.00"
navigation3 = "1.0.0" # 或构建时最新稳定版 androidx.navigation3 / navigation-compose
lifecycle = "2.9.0"
activityCompose = "1.10.1"
coreSplashscreen = "1.0.1"
hilt = "2.56"
hiltAndroidx = "1.2.0"
room = "2.7.1"
datastore = "1.1.4"
work = "2.10.1"
okhttp = "4.12.0"
coil3 = "3.2.0"
webkit = "1.13.0"
browser = "1.8.0"

[libraries]
# Compose & Material Design 3 Adaptive
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-compose-material3-adaptive = { group = "androidx.compose.material3.adaptive", name = "adaptive" }
androidx-compose-material3-adaptive-layout = { group = "androidx.compose.material3.adaptive", name = "adaptive-layout" }
androidx-compose-material3-adaptive-navigation = { group = "androidx.compose.material3.adaptive", name = "adaptive-navigation" }
androidx-compose-material3-navigation-suite = { group = "androidx.compose.material3", name = "material3-adaptive-navigation-suite" }
androidx-compose-icons-extended = { group = "androidx.compose.material", name = "material-icons-extended" }

# Lifecycle, Activity, Splash, Browser, WebKit
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
androidx-core-splashscreen = { module = "androidx.core:core-splashscreen", version.ref = "coreSplashscreen" }
androidx-webkit = { module = "androidx.webkit:webkit", version.ref = "webkit" }
androidx-browser = { module = "androidx.browser:browser", version.ref = "browser" }

# Hilt & WorkManager
hilt-android = { module = "com.google.dagger:hilt-android", version.ref = "hilt" }
hilt-compiler = { module = "com.google.dagger:hilt-compiler", version.ref = "hilt" }
androidx-hilt-work = { module = "androidx.hilt:hilt-work", version.ref = "hiltAndroidx" }
androidx-hilt-navigation-compose = { module = "androidx.hilt:hilt-navigation-compose", version.ref = "hiltAndroidx" }
androidx-hilt-compiler = { module = "androidx.hilt:hilt-compiler", version.ref = "hiltAndroidx" }
androidx-work-runtime-ktx = { module = "androidx.work:work-runtime-ktx", version.ref = "work" }

# Room (仅 download_tasks) & DataStore
androidx-room-runtime = { module = "androidx.room:room-runtime", version.ref = "room" }
androidx-room-ktx = { module = "androidx.room:room-ktx", version.ref = "room" }
androidx-room-compiler = { module = "androidx.room:room-compiler", version.ref = "room" }
androidx-datastore-preferences = { module = "androidx.datastore:datastore-preferences", version.ref = "datastore" }

# Network, Serialization & Coil 3
okhttp = { module = "com.squareup.okhttp3:okhttp", version.ref = "okhttp" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serializationJson" }
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
coil3-compose = { module = "io.coil-kt.coil3:coil-compose", version.ref = "coil3" }
coil3-network-okhttp = { module = "io.coil-kt.coil3:coil-network-okhttp", version.ref = "coil3" }
```

### 3.2 包结构规范
```text
me.zincbox.tscs/
├── TscsApplication.kt                # @HiltAndroidApp, WorkManager Configuration, SingletonImageLoader
├── MainActivity.kt                   # 单 Activity (singleTask), SplashScreen, EdgeToEdge, Intent 分发
├── di/                               # Hilt Modules (NetworkModule, DatabaseModule, StorageModule, CoroutineScopesModule)
├── core/
│   ├── common/                       # Version.kt, LocaleText.kt, GamePlatform.kt, AppLogger.kt (内存环形诊断日志)
│   ├── crypto/                       # EnvelopeCrypto.kt (AES-GCM v2 + Legacy v1 解密), ChecksumSigner.kt
│   ├── identity/                     # DeviceIdentityManager.kt (1+3 多数决仲裁与旧版外部槽位恢复)
│   ├── datastore/                    # AppPreferencesDataSource.kt (用户偏好 DataStore)
│   ├── storage/                      # StoragePermissionHelper.kt, ExternalWorkspace.kt, PlatformInstaller.kt, FilenameCodec.kt, HmmsimInventoryManager.kt, ZipInspectionCache.kt, GameEnvironmentDetector.kt
│   ├── network/                      # TlsTrustConfig.kt, ClientMetadataInterceptor.kt, RedirectCookieJar.kt, UserAgentProvider.kt
│   ├── webview/                      # WebViewConfigurator.kt (统一最小权限配置与 UA/Header 注入)
│   └── database/                     # TscsDatabase.kt (仅 DownloadTaskEntity & DownloadTaskDao)
├── data/
│   ├── dto/                          # @Serializable JSON DTOs (/v2/mobile/* 与 sources/devspec/ugc/update)
│   ├── cache/                        # CatalogSnapshotCache.kt (内部单文件 JSON 快照 + ETag 存取)
│   ├── repository/                   # CatalogRepository (内存 StateFlow), DownloadRepository, ContentRepository, UgcRepository, TelemetryRepository, UpdateRepository
│   └── transfer/                     # PackTransferExecutor.kt, DownloadScheduler.kt, UidtDownloadJobService.kt, PackDownloadWorker.kt
├── domain/
│   ├── model/                        # RichPack.kt, PackPlatformState.kt, LocalInventory.kt, DownloadTaskState.kt, PreDownloadAction.kt, StartupChecklistState.kt, SwitchTrainModels.kt
│   └── usecase/                      # RunStartupChecklistUseCase, ObserveRichCatalogUseCase, ResolveDownloadActionUseCase, TrainSwitchEngine, ImportExternalZipUseCase, LaunchGameUseCase
└── ui/
    ├── theme/                        # Material 3 动态主题与配色定义
    ├── splash/                       # SplashChecklistScreen.kt, SplashChecklistViewModel.kt
    ├── navigation/                   # NavRoutes.kt, TscsAppShell.kt (NavigationSuiteScaffold + ListDetailPaneScaffold)
    ├── component/                    # PackCard.kt, PlatformBadge.kt (H2/HL), StoragePermissionGate.kt, LegacyAppBanner.kt, SyncLogBottomSheet.kt, RichContentRenderer.kt
    ├── explore/                      # ExploreScreen.kt, ExploreViewModel.kt
    ├── library/                      # LibraryScreen.kt, LibraryViewModel.kt
    ├── detail/                       # PackDetailPane.kt, PackDetailViewModel.kt, PlatformActionCard.kt, VersionPickerSheet.kt, PreDownloadWebSheet.kt, ZoomMediaDialog.kt
    ├── workshop/                     # TrainWorkshopSheet.kt, TrainWorkshopViewModel.kt
    ├── importzip/                    # ImportZipDialog.kt, ImportZipViewModel.kt
    ├── bulletin/                     # BulletinScreen.kt
    └── settings/                     # SettingsScreen.kt, SettingsViewModel.kt, AppUpdateDialog.kt
```

### 3.3 `AndroidManifest.xml` 规范
1. **权限集声明**（**禁止**声明 `REQUEST_INSTALL_PACKAGES`）：
   ```xml
   <uses-permission android:name="android.permission.INTERNET" />
   <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
   <!-- 外部存储读写：Android 11+ 全局文件访问 + Android 8~10 传统存储权限 -->
   <uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE" tools:ignore="ScopedStorage" />
   <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="29" />
   <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" android:maxSdkVersion="29" />
   <!-- Android 14+ (API 34+) 用户发起的数据传输作业 -->
   <uses-permission android:name="android.permission.RUN_USER_INITIATED_JOBS" />
   <!-- 通知与 Android 8~13 下载前台服务 -->
   <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
   <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
   <uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />

   <queries>
       <package android:name="com.Jeminie.Hmmsim2" />
       <package android:name="com.Jeminie.Hmmsim" />
       <package android:name="tk.zbx1425.bvecontentservice" />
   </queries>
   ```
2. **`<application>` 与服务声明**：
   - 设置 `android:requestLegacyExternalStorage="true"`（保障 Android 10 直接使用 `File` API 访问 `/storage/emulated/0/`）。
   - 设置 `android:usesCleartextTraffic="true"` 与 `android:networkSecurityConfig="@xml/network_security_config"`。
   - 注册 `UidtDownloadJobService`（`android:permission="android.permission.BIND_JOB_SERVICE"`, `android:exported="false"`）。
   - 移除 WorkManager 默认 Initializer 以启用 `HiltWorkerFactory`，并为 `androidx.work.impl.foreground.SystemForegroundService` 声明 `android:foregroundServiceType="dataSync"`。
3. **`MainActivity` (`android:launchMode="singleTask"`) Intent Filters**：
   - 主入口：`MAIN` / `LAUNCHER`。
   - Deep Link：`bvecontentservice://androidcall/install.html?id={packId}` 及 `bvecontentservice://pack/{packId}`。
   - 外部 ZIP 导入：支持 `ACTION_VIEW` 与 `ACTION_SEND`，匹配 MIME 类型 `application/zip`、`application/x-zip-compressed`、`application/octet-stream`（支持 `content` 与 `file` scheme）。

---

## 4. 存储体系、游戏环境检测与设备身份层规范 (`core/storage` & `core/identity`)

### 4.1 外部存储目录拓扑 (`ExternalWorkspace`) 与平台安装器抽象 (`PlatformInstaller`)
系统使用以下三个位于同一 `/storage/emulated/0` FUSE 挂载点下的共享目录：
1. **Hmmsim 2 (`H2`) 目标目录 (`hmmsimDir`)**：
   - 默认路径：`/storage/emulated/0/Hmmsim`（通过 `File(Environment.getExternalStorageDirectory(), "Hmmsim")` 获取，支持用户在设置中覆盖为自定义路径）。
   - 该目录下**禁止**创建任何临时子文件夹，仅存放 `H2` 最终生效的 `.zip` 线路包与设备身份冗余槽文件。
2. **Hmmsim Legacy (`HL`) 下载目标目录 (`legacyDownloadDir`)**：
   - 固定路径：`/storage/emulated/0/HSRoutesDownload`（通过 `File(Environment.getExternalStorageDirectory(), "HSRoutesDownload")` 获取，首次部署时自动 `mkdirs()`）。
   - 同样**禁止**在此目录下存放 `.part` 临时文件，仅存放校验通过后的最终 `.zip` 文件。
   - **安装器扩展抽象 (`PlatformInstaller`)**：将最终落盘行为封装在 `PlatformInstaller` 接口后（当前 `H2` 与 `HL` 均实现为 `DirectoryMoveInstaller` 原子移入各自目录；若未来 Hmmsim Legacy 开放 `ContentProvider`，可无痛替换 `HL` 的 `PlatformInstaller` 实现）。
3. **应用工作与临时目录 (`workspaceDir`)**：
   - 固定路径：`/storage/emulated/0/bveContentService`。
   - **所有外部临时文件夹必须统一置于该目录下**：
     - `/storage/emulated/0/bveContentService/.nomedia`：工作区初始化时**必须**自动创建该空文件，防止系统媒体扫描器索引临时文件。
     - `/storage/emulated/0/bveContentService/downloads/`：存放下载进行中的 `{packId}_{platform}_{version}.part` 文件（包含 `platform` 段以防同包双平台并行下载冲突）。
     - `/storage/emulated/0/bveContentService/temp/`：存放换车流式打包输出 `switch_{uuid}.zip.part` 与外部导入暂存 `import_{uuid}.zip.part`。
   - **原子移动工具函数 (`ExternalWorkspace.moveAtomically(source: File, target: File)`)**：
     - 先确保输出流已调用 `fd.sync()`；
     - 优先调用 `source.renameTo(target)`（默认配置下三目录同属 `/data/media/0`，元数据级零拷贝完成）；
     - 若跨挂载点（如自定义 `hmmsimDir` 位于外置 SD 卡）导致 `renameTo` 返回 `false`，自动回退至缓冲流拷贝至目标同目录 `.tmp`、重命名后再删除 `source`。

### 4.2 设备游戏环境检测 (`GameEnvironmentDetector`)
在应用冷启动及每次 `MainActivity` 进入 `ON_RESUME` 时刷新 `StateFlow<GameEnvironment>`：
1. **自动检测逻辑**：
   - 查询 `packageManager.getPackageInfo("com.Jeminie.Hmmsim2", 0)`：
     - 若存在，提取 `versionName` 的前置数字版本段（容错 `-beta` 等后缀）并按 `Version` 比较：
       - `>= Version("2.0.0")` → `DetectedGame.HMMSIM_LEGACY`（对应主平台 `GamePlatform.HMMSIM_LEGACY`）；
       - `< Version("2.0.0")` → `DetectedGame.HMMSIM2`（对应主平台 `GamePlatform.HMMSIM`）。
   - 若 `com.Jeminie.Hmmsim2` 未安装，再查询 `com.Jeminie.Hmmsim`：
     - 若存在 → `DetectedGame.HMMSIM1`（对应主平台 `GamePlatform.HMMSIM`）；
     - 否则 → `DetectedGame.NONE`（未安装游戏）。
2. **用户手动覆盖偏好 (`targetGameMode`)**：
   - 持久化于 DataStore，可选值：`AUTO`（默认，跟随自动检测）、`FORCE_HMMSIM2`、`FORCE_HMMSIM_LEGACY`。
   - 对外暴露 `effectivePlatform: GamePlatform?`（供详情页平台卡片排序高亮、启动按钮、换车提示等使用），同时保留 `detectedGame` 供 `LaunchGameUseCase` 决定实际调起的系统包名。

### 4.3 设备身份识别与多槽仲裁 (`DeviceIdentityManager`)
服务端 `DevSpec` 限流/封禁、`X-BCS-CHECKSUM`、UGC 及 Telemetry 均依赖稳定的 `X-BCS-UUID`。

1. **槽位定义**：
   - **Slot 0（内部权威槽）**：DataStore `identity.preferences_pb` 中的 `(confirmedUuid: String?, isConfirmed: Boolean)`。
   - **Slot 1~3（外部现代加密槽，AES-256-GCM 二进制信封格式）**：
     - Slot 1: `/storage/emulated/0/bveContentService/.bcs_id_v2`
     - Slot 2: `/storage/emulated/0/Hmmsim/.bcs_identity`
     - Slot 3: `/storage/emulated/0/Documents/.bcs_identity`
   - **旧版恢复源（只读扫描）**：按【AUD-02】提取的全部 4 个旧版外部路径下的 `.{encodeInvisibleString("INSTALLATION")}thumbnails`。
2. **仲裁与自愈规则**：
   - **未获得外部存储权限时**：若 Slot 0 `isConfirmed == true`，返回 `confirmedUuid`；否则返回由 `ANDROID_ID` 确定性派生的内存态临时 UUID，**禁止**在未扫描外部存储前写入 Slot 0（防止覆盖老用户已存在于外部存储中的旧版 UUID）。
   - **获得外部存储权限后 / Splash 启动阶段 (`reconcileQuorum()`)**：
     1. 读取已确认的 Slot 0、现代外部槽 Slot 1~3、以及旧版 4 个外部隐藏文件中的合法 UUID 列表 `legacyVotes`（均统一转为小写规范化 UUID 字符串）。
     2. 按以下优先级确定胜出 `winner`：
        - 优先级 1：Slot 1~3 外部现代三槽中得票 `>= 2` 的 UUID；
        - 优先级 2：`Slot 0 + Slot 1~3` 四槽中得票 `>= 2` 的 UUID；
        - 优先级 3：`legacyVotes` 中出现频次最高的合法旧版 UUID（实现跨包名无缝继承旧版用户身份）；
        - 优先级 4：任意单一幸存现代槽位中的合法 UUID；
        - 优先级 5：全新设备生成——若 `Settings.Secure.ANDROID_ID` 非空且不等于 `"9774d56d682e549c"`，取 `UUID.nameUUIDFromBytes("tscs-device-v2:$ssaid")`，否则取 `UUID.randomUUID()`。
     3. **自愈写回**：将 `winner` 写入 Slot 0（`isConfirmed = true`），并对缺失或值不一致的 Slot 1~3 执行 `tmp + fsync + renameTo` 原子修复。

### 4.4 双目录本地线路包清单管理器 (`HmmsimInventoryManager`) —— 无 `FileObserver` 设计
本地已安装包状态**不设数据库镜像表**，直接以文件系统扫描快照 `StateFlow<LocalInventory>` 作为唯一事实源（SSOT）。

1. **禁止使用 `FileObserver`**：本地扫描仅在以下 3 类确定性时机触发（在 `Dispatchers.IO` 执行，仅读取目录元数据）：
   - Splash 启动检查单阶段；
   - 主界面进入前台（`Lifecycle.Event.ON_RESUME`）；
   - 应用内发生任何包文件写操作后（下载完成、卸载删除、换车生成、外部导入完成）或用户手动刷新。
2. **双目录扫描与过滤规则**：
   - 分别遍历 `hmmsimDir`（归属 `GamePlatform.HMMSIM`）与 `legacyDownloadDir`（归属 `GamePlatform.HMMSIM_LEGACY`，目录不存在时返回空集）。
   - 筛选 `file.isFile && file.name.endsWith(".zip", ignoreCase = true)`。
   - **必须包含以 `.` 开头的 `.zip` 文件**（标准 BCS 包与换车包均以 `.` 开头）。
   - **必须忽略**子目录及 `.part`、`.tmp`、`.bcs_identity` 等非 `.zip` 文件。
3. **统一文件名解析 (`FilenameCodec.parse(file, platform)`)**：
   - `H2` 与 `HL` 两个目录共用同一套 `FilenameCodec` 编码规则：
     - `ManagedBcs(file, platform, packId, version, sizeBytes, lastModifiedMillis)`：标准 BCS 编码包。同一 `(packId, platform)` 若存在多个版本文件，取最高 `Version` 作为激活展示版本，同时记录全部关联文件以便卸载时完整清理。
     - `SwitchedRoute(file, platform, parentPackId, trainSummary, sizeBytes, lastModifiedMillis)`：按【AUD-01】规则解析出的换车派生包（正常产生于 `H2` 目录）。
     - `UnmanagedExternal(file, platform, displayName, sizeBytes, lastModifiedMillis)`：未带 BCS 零宽前缀的普通 `.zip` 包。

### 4.5 ZIP 结构检查缓存 (`ZipInspectionCache`) —— 纯 UTF-8 策略
1. **不做 `GBK` / `GB18030` 字符集回退**：统一使用标准 `java.util.zip.ZipFile(file, StandardCharsets.UTF_8)` 读取中央目录。
2. **非 UTF-8 异常安全捕获**：当遍历 `zipFile.entries()` 抛出 `IllegalArgumentException`（如 `MALFORMED`）时，**必须**将其捕获并映射为明确的状态 `ZipInspectResult.NonUtf8EntryNames`，**禁止**未捕获崩溃。
3. **缓存策略**：以 `(absolutePath, sizeBytes, lastModifiedMillis)` 为键将结构摘要持久化于内部缓存 JSON 中：
   - `isValidHmmsimPack: Boolean`（严格执行【AUD-05】的 5 项判定条件）；
   - `canSwitchTrain: Boolean`（`isValidHmmsimPack && !hasNestedRouteTxt`，且换车仅允许作用于 `H2` 目录包）；
   - `trainFolders: List<String>`（`train/` 下的一级子目录名称列表，去重排序）。

---

## 5. 网络架构、全链路客户端标识与 WebView 安全矩阵 (`core/network` & `core/webview`)

### 5.1 标准兼容 `User-Agent` 与全量客户端标识请求头
1. **`User-Agent` 构造规范 (`UserAgentProvider`)**：
   - 获取系统真实 WebView 默认 UA：`val baseWebUa = WebSettings.getDefaultUserAgent(context)`（失败时回退 `System.getProperty("http.agent")`）。
   - 完整保留系统前缀与主体不变，在末尾追加空格与客户端标识段：
     ```text
     {baseWebUa} HmmsimRoutes/{versionName} (X-BCS-UUID={uuid}; X-BCS-CLIENT=me.zincbox.tscs/{versionCode}; Android/{sdkInt};)
     ```
2. **全量 HTTP 请求头注入 (`ClientMetadataInterceptor`)**：
   所有通过 OkHttp 发出的请求（包括 `/v2/mobile/*` JSON/HTML、辅助服务、`devspec`、UGC、Telemetry、Coil 3 缩略图、以及线路包 ZIP 下载）**必须**携带以下请求头：
   - `User-Agent`: 上述完整 UA 字符串（除非下载任务显式指定了网页拦截到的 `userAgentOverride`）
   - `X-BCS-UUID`: `{uuid}`
   - `X-BCS-VERSION`: `{versionName}`
   - `X-BCS-VERSION-CODE`: `{versionCode}`
   - `X-BCS-CLIENT`: `me.zincbox.tscs`
   - `X-BCS-SDK`: `{Build.VERSION.SDK_INT}`
   - `X-BCS-LANG`: `{if (englishName) "en" else Locale.getDefault().toLanguageTag()}`（服务端 `/v2/mobile/description` 亦据此决定多语言 Notice 文案）
   - `X-BCS-CHECKSUM`: 按【AUD-03】生成的对应场景 MD5 校验值
   - `Referer`: 请求显式指定的 Referer，未指定时默认填入 `https://anti-hotlink.zbx1425.cn`
   - `X-BCS-Throttle`: 仅在包下载请求且 `throttleValue > 0` 时附加 `throttleValue.toString()`
3. **多跳重定向（301/302/303/307/308）请求头保留策略**：
   - `ClientMetadataInterceptor` **必须**注册为 OkHttp 的 **Application Interceptor**（`addInterceptor`），确保跨多次 302 跳转全程保留全部 `X-BCS-*` 头、`User-Agent` 与 `Referer`。

### 5.2 根证书捆绑与分域 TLS 校验（支持多重 302 落地纯 IP TLS 下载）
1. **捆绑 Let's Encrypt 根证书 (`ISRG Root X1` & `ISRG Root X2`)**：
   - 在 `res/raw/` 下放置官方 `isrg_root_x1.pem` (RSA) 与 `isrg_root_x2.pem` (ECDSA)。
   - 在 `res/xml/network_security_config.xml` 的 `<base-config cleartextTrafficPermitted="true">` 中同时配置信任 `system`、`@raw/isrg_root_x1`、`@raw/isrg_root_x2`。
   - 构造 `CompositeX509TrustManager`：先委托系统默认 `X509TrustManager`，抛出证书异常时再委托包含 X1/X2 的自定义 `TrustManager`。
2. **双 `OkHttpClient` 隔离策略**：
   - **`@CatalogHttpClient`**（供 `/v2/mobile/*` API、简介 HTML、辅助端点、UGC、Telemetry、版本检查、Coil 3 图片加载共享）：
     - 超时：`connect = 10s`, `read = 15s`。
     - TLS 策略：**100% 严格校验**，挂载 `CompositeX509TrustManager` + 标准 `OkHostnameVerifier`。
   - **`@DownloadHttpClient`**（专供线路包 `.zip` 下载，支持 `域名 -> 302 域名 -> 302 纯 IP:端口` 的 TLS 链路）：
     - 超时：`connect = 15s`, `read = 30s`, `callTimeout = 0`，`followRedirects = true`, `followSslRedirects = true`，挂载会话级 `RedirectCookieJar`。
     - **纯 IP 字面量判定函数 `isIpLiteral(host: String): Boolean`**：**禁止**触发 DNS 解析；API 29+ 使用 `InetAddresses.isNumericAddress(host.removeSurrounding("[", "]"))`，API 26–28 使用纯语法解析校验 IPv4/IPv6 字面量。
     - **`IpAwareExtendedTrustManager`**：继承 `X509ExtendedTrustManager`，必须同时实现 `checkServerTrusted(chain, authType, socket)` 与 `@Keep fun checkServerTrusted(chain, authType, host): List<X509Certificate>`（防止 R8 混淆移除），严格校验失败时仅当 `isIpLiteral(host) == true` 放行。
     - **`IpAwareHostnameVerifier`**：先执行 `OkHostnameVerifier.INSTANCE.verify(host, session)`，失败时仅当 `isIpLiteral(host) == true` 返回 `true`。

### 5.3 全局 WebView 最小权限与请求头注入矩阵 (`WebViewConfigurator`)
全工程所有 WebView **必须**由 `WebViewConfigurator` 统一初始化，**全局强制执行以下安全基线**：
- `settings.allowFileAccess = false`
- `settings.allowContentAccess = false`
- `settings.setGeolocationEnabled(false)`
- `settings.saveFormData = false`
- `settings.userAgentString = userAgentProvider.getWebViewUserAgent()`（唯一例外：评论区 `onCreateWindow` 打开非 BCS 域名的第三方 OAuth 登录弹窗如 `github.com` 时，子窗口使用原始 `baseWebUa` 以免向第三方暴露 `X-BCS-UUID`）。
- 凡通过 `webView.loadUrl(url, extraHeaders)` 发起的顶层页面加载，**必须**传入包含全部 `X-BCS-*` 头的 `extraHeaders` Map。**禁止**使用 `shouldInterceptRequest` 拦截代理页面子请求。

| 场景名称                   | 加载方式                                                     | `javaScriptEnabled` | `domStorageEnabled` | Cookie 策略                                                  | 多窗口 (`onCreateWindow`)                                    | JS Bridge (`window.bcs`)                 | 特殊行为约束                                                 |
| :------------------------- | :----------------------------------------------------------- | :------------------ | :------------------ | :----------------------------------------------------------- | :----------------------------------------------------------- | :--------------------------------------- | :----------------------------------------------------------- |
| **1. 富文本简介 / 源公告** | OkHttp 拉取 `/v2/mobile/description` HTML（或公告文本）后 `loadDataWithBaseURL` 注入 | `true`              | `false`             | 关闭                                                         | `false`                                                      | **开启**（`resizeView`、`popupZoomWeb`） | `mixedContentMode = COMPATIBILITY_MODE`；拦截所有超链接交由系统浏览器 / Custom Tabs 打开 |
| **2. 公告页 (`Bulletin`)** | `loadUrl(homepageUrl, extraHeaders)`                         | `true`              | `true`              | 仅第一方 Cookie                                              | `false`（新窗口跳外部浏览器）                                | 关闭                                     | 支持 `BackHandler` 网页后退栈                                |
| **3. 下载前置 / 选源引导** | `loadUrl(targetUrl, extraHeaders)`                           | `true`              | `true`              | 第一方 Cookie（拦截下载时提取 Cookie 传给下载器）            | `false`                                                      | 关闭                                     | 挂载 `DownloadListener` 与 `bcs://startDownload`、`bcs_hint_start_download` URL 拦截；`onReceivedSslError` 仅当 `isIpLiteral(host)` 时放行 |
| **4. UGC 评论区**          | 切入评论 Tab 时懒加载 `loadUrl(ugcUrl, extraHeaders)`        | `true`              | `true`              | **开启第一方 + 第三方 Cookie**（兼容 Utterances 跨域 iframe） | **`true`**（全屏 Compose Dialog 承载 GitHub OAuth 子窗口，`onCloseWindow` 时关闭并刷新主视图） | 关闭                                     | 严格执行默认 HTTPS 证书校验                                  |

*补充说明*：`window.bcs.popupZoomWeb(url)` 触发时，若 `url` 为常见图片格式（`.png`, `.jpg`, `.jpeg`, `.webp`, `.gif`），直接使用 Coil 3 + Compose 手势缩放弹窗原生展示；仅当目标为网页时启用只读可缩放 WebView（无 JS Bridge）。

---

## 6. OBPkg Mobile API (`/v2/mobile/*`) 契约、单源同步与精简持久化

### 6.1 后端平台扩展与 `/v2/mobile/*` Go REST API 规范
OBPkg Go 后端需新增平台配置 `hmmsimlegacy`（例如 `platform = 5`, `need_validation = true`），彻底移除 PHP 层的 GeoIP 过滤逻辑，并新增以下 3 个专供移动端使用的只读 REST 端点（全链路**不传回数据库自增数字 `id`**，包统一用 `identifier`，上传者统一用 `email` 作为 ID，开启 gzip 压缩）：

#### 1) `GET /v2/mobile/catalog` —— 极简全量目录（启动时拉取）
- **请求头**：支持 `If-None-Match`（携带上次缓存的 `ETag`）。服务端基于目标平台下所有已验证文件、关联包与活跃上传者的最新状态计算弱/强 `ETag`；未变化时直接返回 **`304 Not Modified`**（空响应体）。
- **查询参数**：可选 `platforms=hmmsim,hmmsimlegacy`（默认返回移动端支持的全部目标平台）。
- **服务端查询与裁剪规则**：
  - 仅返回在目标平台下至少存在一条 `validated == true` 文件的 `packages`（未软删除），以及这些包实际引用到的 `uploaders`（过滤掉所有“仅注册账号但无有效作品”的僵尸上传者）。
  - **不包含** `description` 字段、**不包含**历史旧版本文件列表、**不包含**任何数字 `id`。
  - **默认值省略原则（最小化 Payload）**：
    - `sourceChoose` **默认 `true`**（生产环境绝大多数为 `bcssrc`），仅当实际为 `false`（如 `service == plain`）时才在 JSON 中输出 `"sourceChoose": false`；
    - `noFile`（当 `service == bcssrc && url_param == "/"` 时置 `true`，且包 `homepage` 可回退至 withdrawn 页面）、`autoOpen`（`packages.force_popup`）、`guidedDownload`、`forceView`、`disallowSwitchTrain` 均**默认 `false`**，仅 `true` 时输出；
    - `referer`、空字符串字段一律 `omitempty` 省略；`nameEn` 为空时可省略，由客户端回退 `nameLo`。
- **响应 JSON 结构 (`200 OK`, `ETag: "..."`)**：
  ```json
  {
    "protocolVersion": "2.0",
    "uploaders": [
      {
        "email": "author@example.com",
        "nameLo": "上传者名称",
        "nameEn": "Uploader Name",
        "nameSa": "搜索别名",
        "homepage": "https://..."
      }
    ],
    "packages": [
      {
        "identifier": "example_line",
        "uploader": "author@example.com",
        "nameLo": "示例线路",
        "nameEn": "Example Line",
        "nameSa": "拼音/别名",
        "originLo": "原作者名",
        "originEn": "Original Author",
        "originSa": "原作者搜索名",
        "homepage": "https://...",
        "thumbnail": "https://...",
        "thumbnailLq": "https://...",
        "timestamp": 1730000000,
        "autoOpen": true,
        "latestFiles": {
          "hmmsim": {
            "version": "1.2.0",
            "size": "125 MB",
            "fileUrl": "https://storage.zbx1425.cn/dl-dispatch/..."
          },
          "hmmsimlegacy": {
            "version": "2.0.1",
            "size": "140 MB",
            "fileUrl": "https://storage.zbx1425.cn/dl-dispatch/...",
            "sourceChoose": false
          }
        }
      }
    ]
  }
  ```
  *说明*：包级可选扩展标志位（`autoOpen`、`disallowSwitchTrain`）与文件级可选标志位（`sourceChoose` 默认 `true`、`noFile`、`guidedDownload`、`forceView`、`referer`）均予保留以支持未来扩展；在未偏离默认值时不占用字节。

#### 2) `GET /v2/mobile/packages/:identifier` —— 单包全量历史版本详情（进入详情页按需拉取）
- **路径参数**：`identifier`（包字符串标识符）。
- **业务逻辑**：返回该包在各目标平台下**全部 `validated == true` 的文件版本**（按平台分组、按语义版本号降序排列），供详情页「选择版本 / 历史版本」功能使用。
- **响应 JSON 结构 (`200 OK`)**：
  ```json
  {
    "identifier": "example_line",
    "files": {
      "hmmsim": [
        { "version": "1.2.0", "size": "125 MB", "fileUrl": "https://..." },
        { "version": "1.1.0", "size": "118 MB", "fileUrl": "https://..." }
      ],
      "hmmsimlegacy": [
        { "version": "2.0.1", "size": "140 MB", "fileUrl": "https://..." }
      ]
    }
  }
  ```
  *说明*：文件对象与 `latestFiles` 共享同一 DTO 结构与默认值省略策略（`sourceChoose` 默认 `true`）。

#### 3) `GET /v2/mobile/description` —— 服务端模板拼装 HTML 简介（进入详情页/查看作者时按需拉取）
- **查询参数**（二选一）：
  - `?pack={identifier}`：拉取线路包简介 HTML；
  - `?uploader={email}`：拉取上传者简介 HTML；
  - 可选 `?lang={tag}`（未提供时读取请求头 `X-BCS-LANG`，再回退 `Accept-Language`）。
- **服务端自定义 Notice / 转载 / 多语言模板机制**：
  - Go 服务端在可配置的外部目录（如 `templates/description/`）维护纯文本/HTML 片段模板，基于文件 `mtime` 缓存实现**免重启热更新**：
    - `notice.{lang}.html`（通用下载与使用须知 + `window.bcs` 图片点击放大脚本；语言按 `zh-CN` → `zh` → `en` → `default` 逐级回退）
    - `notice_hmmsimlegacy.{lang}.html`（当该包拥有 `hmmsimlegacy` 平台文件时，自动拼入 `HSRoutesDownload` 二次导入说明）
    - `repost.{lang}.html`（当该包存在非空 `author_name_local` 或 `author_name_english` 时自动拼入转载声明，支持 `{{author}}` 占位符替换）
  - 服务端按顺序拼接：`notice` +（若有 `hmmsimlegacy` 文件时的 `notice_hmmsimlegacy`）+（若有原作者时的 `repost`）+ 数据库 `description` 原文，返回 `Content-Type: text/html; charset=utf-8`。
  - 客户端收到后通过 `ContentRepository`（带内存 LRU 缓存）注入当前 Material 3 明暗主题配色 CSS（背景色、文字色、主色链接、`img { max-width: 100%; height: auto; }`），交由场景 1 WebView 渲染。

### 6.2 单源体系、Splash 检查单启动流程与本地持久化策略

#### 1) 单源发现规则
- **移除多源合并体系**。
- 当偏好设置 `useIndexServer == true` 时：读取 `indexServers`（支持逗号分隔的主备镜像组，顺序容灾，首个成功生效），请求 `{mirror}/sources.json` 并支持 `Type == "Index"` 子索引递归拉取（防环集合 `visitedUrls`，最大深度 5）。
- 从解析出的全部条目中：
  - 提取 `Protocol`、`Homepage` (`ROOT_HOMEPAGE`)、`UGC` (`UGC_SERVER`)、`Update` (`UPDATE_SERVER`)、`Telemetry` (`TELEMETRY_SERVER`)；
  - 对于 `Type == "Source"` 条目，**仅以读到的最后一个 `Source` 生效**（覆盖前面的 `Source`）；
- 当 `useIndexServer == false` 时：直接读取单条 `sourceServer` 配置（若以 `.json` 结尾则解析为 `SourceMetadata`，否则按默认 `httpSimple` 源构造）。
- **协议版本守卫**：若 `sources.json` 中 `Protocol` 版本或 `/v2/mobile/catalog` 返回的 `protocolVersion` 高于客户端支持上限，在检查单中标记协议过旧提示并触发应用更新检查。

#### 2) Splash 检查单启动流程 (`RunStartupChecklistUseCase`)
移除“冷启动先显示旧缓存、后台静默覆盖导致页面内容突变”的离线优先策略，采用透明可诊断的 **Splash 检查单启动页**：
1. **阶段 0 — 外部存储权限检查**：若未获得存储权限，在 Splash 页内先展示权限引导卡片；用户授权返回 `ON_RESUME` 后自动启动后续检查单。
2. **阶段 1 — 本地初始化（并发执行）**：
   - `[任务 1]` 设备身份多槽仲裁 (`deviceIdentityManager.reconcileQuorum()`) 与设备游戏环境检测 (`gameEnvironmentDetector.refresh()`)；
   - `[任务 2]` 本地双目录扫描 (`hmmsimInventoryManager.refresh()`)。
3. **阶段 2 — 远程单源发现**：
   - `[任务 3]` 拉取并解析 `sources.json`（确定唯一生效 `Source` 与辅助服务端点）。
4. **阶段 3 — 全量目录与辅助数据并发拉取 (`supervisorScope`)**：
   - `[任务 4 · 关键]` 请求 `GET {source.apiUrl}/v2/mobile/catalog`（自动附加 `If-None-Match` 缓存 ETag）：
     - `304 Not Modified` → 直接加载本地 `catalog_snapshot.json`，检查单显示“目录已是最新 (304)”；
     - `200 OK` → 解析写入内存 `CatalogRepository`，并原子更新 `catalog_snapshot.json` 与 `catalog_etag.txt`。
   - `[任务 5 · 非关键]` 请求 `{source.apiUrl}/index/devspec.json`（解析当前设备的 `devThrottle` 与 `devNoticeRaw`）。
   - `[任务 6 · 非关键]` 若 `useUGCSource == true` 且存在 `UGC_SERVER`，请求 `act=popseq2` 获取全量热度排序。
5. **完成与失败停顿策略**：
   - 若所有关键任务均成功（非关键任务如 UGC 失败时标记为黄色警告但不阻断，或按异常展示），简短展示全部勾选状态后自动进入主界面，并后台异步上报一次 `startup` 遥测与检查应用更新 (`clients.json`)。
   - 若任一关键任务失败，**暂停在 Splash 检查单页**，在失败项下方完整展开可读错误信息（含请求路径、HTTP 状态码/TLS 或网络异常类名与消息，方便用户截图上报），提供**「重试失败项」**与**「忽略错误，离线进入」**两个按钮：
     - 用户点击「离线进入」时：若存在历史 `catalog_snapshot.json`，则以只读离线模式载入快照（确保车库中本地已安装 BCS 包仍可显示中文名、作者与缩略图，并在探索页顶部展示离线状态横幅与重新同步按钮）；若无快照，则仅展示本地磁盘资产。

#### 3) 精简本地持久化架构（单表 Room + 单文件 JSON 快照）
- **Room 数据库 (`tscs_catalog.db`) 仅保留 1 张表：`download_tasks` (`DownloadTaskEntity`)**：
  - 复合主键：`(packId: String, platform: String)`（允许同一作品的 `H2` 与 `HL` 任务并存，限制同一 `(packId, platform)` 仅存一条记录）
  - `authorEmail: String`, `targetVersion: String`, `isUpdate: Boolean`（区分“一键更新”与“手动选版本安装”）
  - `titleLo: String`, `titleEn: String`, `thumbnailUrl: String`
  - `entryDownloadUrl: String`（**必须**保留初始入口 URL 或选源拦截到的入口 URL，禁止被 302 临时签名 URL 覆盖）
  - `referer: String`, `cookie: String?`, `userAgentOverride: String?`, `throttleValue: Int`
  - `tempFilePath: String`（固定为 `/storage/emulated/0/bveContentService/downloads/{packId}_{platform}_{targetVersion}.part`）
  - `downloadedBytes: Long`, `totalBytes: Long`, `speedBytesPerSec: Long`, `etag: String?`
  - `status: DownloadStatus` (`PENDING`, `RUNNING`, `PAUSED`, `VERIFYING`, `COMPLETED`, `FAILED`)
  - `errorMessage: String?`, `createdAtMillis: Long`, `updatedAtMillis: Long`
- **单文件目录快照缓存 (`CatalogSnapshotCache`)**：
  - 存放于应用私有目录 `context.filesDir/cache/catalog_snapshot.json` 与 `catalog_etag.txt`；
  - 写入采用 `.tmp + fsync + renameTo` 原子替换；仅在 Splash 阶段 `304` 命中或离线确认进入时读取，彻底消除主界面加载后的列表闪烁。
- **内存状态仓 (`CatalogRepository`)**：
  - 持有当前生效的 `ActiveSource`、`ServiceEndpoints`、`DevSpec`、`Map<String, Uploader>`、`Map<String, CatalogPackage>`、`UgcPopRanks` 及 `isOfflineSnapshot: Boolean` 暴露为 `StateFlow`。
  - 支持主界面下拉刷新（重新走一次 `If-None-Match` 同步，失败时保持当前内存数据不清空并弹出错误提示）。

---

## 7. 前置网页拦截与双轨后台下载架构 (`data/transfer`)

### 7.1 下载前置路由状态机 (`ResolveDownloadActionUseCase`)
针对目标 `(pack, platform, fileSpec)` 发起下载或更新时，先检查外部存储权限与版本冲突规则：
- **版本冲突规则**：
  - **一键更新到最新版**（`isUpdate == true`）：允许直接入队，校验安装完成后自动覆盖删除同平台旧版文件；
  - **手动选择任意历史版本**（`isUpdate == false`）：若 `HmmsimInventoryManager` 显示目标 `platform` 目录下已存在该 `packId` 的任意本地文件，**立即阻断并弹窗提示“该平台已安装 vX，请先卸载后再安装所选版本”**（提供一键卸载快捷按钮）。
- 随后按以下状态表路由（注：`sourceChoose` 默认 **`true`**，当用户关闭设置项 `chooseSource` 时将其视为 `false`）：

| 文件/包标志位条件                         | 按钮文案             | 点击后行为                     | 前置 WebView 目标 URL                       | “继续下载”底栏按钮 | 下载任务入队触发条件                                         |
| :---------------------------------------- | :------------------- | :----------------------------- | :------------------------------------------ | :----------------- | :----------------------------------------------------------- |
| 全部 5 个特殊标志均为 `false`             | 下载 / 更新 `{size}` | 直接入队后台下载，不弹 WebView | 无                                          | 无                 | 点击即刻以 `(fileUrl, referer)` 入队                         |
| `noFile == true`                          | 前往下载 / 已撤回    | 打开 `PreDownloadWebSheet`     | `homepage`                                  | 隐藏               | 不入队（纯外部浏览）                                         |
| `sourceChoose == true`                    | 下载 / 更新 `{size}` | 打开 `PreDownloadWebSheet`     | `fileUrl` 追加参数 `src=choose&fetch=3.1.6` | 隐藏               | 网页触发下载拦截器时，以拦截到的 `(url, cookie, referer, ua)` 入队 |
| `guidedDownload == true`                  | 下载 / 更新 `{size}` | 打开 `PreDownloadWebSheet`     | `fileUrl.ifBlank { homepage }`              | 隐藏               | 网页触发 `.zip` 下载或 `bcs://startDownload` / `bcs_hint_start_download` 时入队 |
| `autoOpen == true` 且 `forceView == true` | 查看详情 / 前往      | 打开 `PreDownloadWebSheet`     | `homepage.ifBlank { fileUrl }`              | **隐藏**           | 仅当页面内主动触发上述下载拦截协议时入队                     |
| 仅 `autoOpen == true`（其余为 `false`）   | 下载 / 更新 `{size}` | 打开 `PreDownloadWebSheet`     | `homepage.ifBlank { fileUrl }`              | **显示**           | 用户点击“继续下载”按钮（以 `fileUrl` 入队），或网页触发下载拦截器 |

### 7.2 双轨后台下载调度 (`DownloadScheduler` + `PackTransferExecutor`)
为满足 Android 15–17 对 `dataSync` 前台服务每 24 小时累计 6 小时硬限额的系统约束，将传输执行器与系统宿主解耦：

1. **双轨系统宿主 (`DownloadScheduler`)**：
   - **Android 14+ (`Build.VERSION.SDK_INT >= 34`)**：优先调度 `UidtDownloadJobService`，配置 `JobInfo.Builder.setUserInitiated(true).setRequiredNetworkType(NETWORK_TYPE_ANY)`，在 `onStartJob` 内立即调用 `setNotification(..., JOB_END_NOTIFICATION_POLICY_DETACH)` 托管进度通知。若非前台受限时机调度失败，降级为无 `setForeground` 的常规网络约束 `WorkManager` 任务。
   - **Android 8.0–13 (`Build.VERSION.SDK_INT in 26..33`)**：调度 `PackDownloadWorker` (`CoroutineWorker`)，调用 `setForeground`（API 29–33 传入 `ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC`）。
2. **核心流式传输器 (`PackTransferExecutor`)**：
   - 全局单例，`Semaphore(permits = 2)` 限制最高同时下载 2 个任务，其余处于 `PENDING` 排队。
   - **`DevSpec` 封禁模拟**：若 `task.throttleValue < 0`，置状态为 `RUNNING`，随机延迟 `5000ms` 至 `10000ms` 后置为 `FAILED("Connection reset by peer")` 并上报失败遥测。
   - **断点续传**：检查 `{packId}_{platform}_{ver}.part` 已存在字节数 `existingBytes`，`> 0` 时附加 `Range: bytes=${existingBytes}-` 请求 `entryDownloadUrl`（正确处理 `206` 续写、`200` 重写、`416` 删旧重试一次）。
   - **写入节流**：每 `250ms` 计算滑动窗口速率并更新 Room `download_tasks` 与系统通知栏。
3. **二进制签名防假包校验与按平台原子部署 (`VERIFYING`)**：
   - 下载流结束后，**禁止**使用 `ZipFile.entries()` 做下载成败判定；**必须**执行二进制校验：文件长度 `>= 22` 字节、起始 4 字节为 `50 4B 03 04` (`PK\x03\x04`)、末尾 66KB 窗口内存在中央目录结束签名 `50 4B 05 06` (`PK\x05\x06`)。不满足则标记失败并拦截损坏文件。
   - 校验通过后，通过 `FilenameCodec.encodeBcsPack(packId, targetVersion)` 生成文件名，委托对应平台的 `PlatformInstaller` 将 `.part` 原子部署至目标目录：
     - `hmmsim` (`H2`) → `/storage/emulated/0/Hmmsim/`；
     - `hmmsimlegacy` (`HL`) → `/storage/emulated/0/HSRoutesDownload/`（部署完成后发送清晰通知/提示，告知用户前往 Hmmsim Legacy 内从 `HSRoutesDownload` 文件夹选择导入）。
   - 清理目标平台目录下同一 `packId` 的其他旧版本标准包文件（保留 `H2` 换车派生包），调用 `hmmsimInventoryManager.refresh()`，并异步触发 UGC `act=download` 与下载成功 Telemetry。

---

## 8. 换车引擎、外部 ZIP 导入与应用更新检查

### 8.1 流式换车引擎 (`TrainSwitchEngine`) —— 仅限 `H2` 目录
换车功能**仅适用于 `hmmsim` (`H2`) 目录**下的本地线路包与列车包，不作用于 `hmmsimlegacy` (`HL`) 目录。采用 `ZipFile -> ZipOutputStream` 直接流式合成以规避 FUSE 大量小文件解压 I/O：
1. **前置校验**：校验原线路包与所选列车包均位于 `hmmsimDir` 且满足 `ZipInspectionCache` 的 `isValidHmmsimPack` 条件，且线路包 `canSwitchTrain == true`、远程元数据未标记 `disallowSwitchTrain`。若任一包为 `NonUtf8EntryNames`，中止并提示“该包包含非 UTF-8 文件名，不支持换车”。检查可用存储空间大于所涉包体积之和。
2. **流式合并**：
   - 在 `/storage/emulated/0/bveContentService/temp/switch_{uuid}.zip.part` 上打开缓冲 `ZipOutputStream`（`try ... finally` 确保异常清理）。
   - 流式拷贝原线路包 `railway/` 下除 `railway/route/` 以外的全部条目（跳过原 `train/` 与根目录 `routes.txt`）。
   - 从所选的一个或多个列车包流式拷贝匹配的 `train/{selectedFolder}/**` 条目（同名去重）。
   - 对原线路包 `railway/route/` 下每个线路文件（UTF-8 解码，自动剥离 BOM）× 每个所选列车目录，严格执行【AUD-05】还原的 `With` 命名空间状态机改写，生成 `railway/route/({trainName}) {routeName}` 条目及新根目录 `routes.txt`。
   - 设置与旧版一致的禁止分发 ZIP Comment 注释并刷盘关闭。
3. **原子部署**：按【AUD-01】生成换车包文件名，调用 `ExternalWorkspace.moveAtomically` 移入 `hmmsimDir`，触发 `hmmsimInventoryManager.refresh()`。

### 8.2 标准 `ContentResolver` 外部 ZIP 导入 (`ImportExternalZipUseCase`)
**禁止**移植旧版针对微信、QQ `FileProvider` 硬编码猜测文件路径的逻辑，统一使用标准 `ContentResolver` 流式导入：
1. 接收来自 `ACTION_VIEW`、`ACTION_SEND` 或应用内 `OpenDocument` 选择器的 `Uri`。
2. 通过 `contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), ...)` 读取显示名（剥离路径分隔符，确保 `.zip` 后缀）。
3. 流式读取前 4 字节校验 `PK\x03\x04` 魔数，并暂存至 `/storage/emulated/0/bveContentService/temp/import_{uuid}.zip.part`。
4. 弹窗让用户确认导入目标目录（默认指向 `effectivePlatform` 对应目录：`Hmmsim` 或 `HSRoutesDownload`，允许切换）：
   - 导入至 `Hmmsim` (`H2`) 时，执行 `ZipInspectionCache.inspect()` 校验 `isValidHmmsimPack`（不合法或非 UTF-8 条目名则拒绝并说明原因）；
   - 导入至 `HSRoutesDownload` (`HL`) 时，完成 ZIP 二进制签名校验即可移入，并提示在 Hmmsim Legacy 内二次选择导入；
   - 若目标同名文件已存在，弹窗确认覆盖后原子移入并刷新清单。

### 8.3 应用更新检查与浏览器跳转 (`UpdateRepository`)
不再支持应用内下载安装 APK：
1. Splash 同步完成后，后台请求 `UPDATE_SERVER/clients.json` 并读取 `"Official-Android"` 对象。
2. 若当前客户端版本匹配 `SpecialVer` 且 `SpecialMsg_LO/EN` 非空，弹出消息提示框。
3. 若 `Version(remote.version) > Version(BuildConfig.VERSION_NAME)`：
   - 弹出 Material 3 `AlertDialog`（展示版本号与 `chooseString(Description_LO, Description_EN)`）；
   - 当 `remote.force == true` 时，禁止返回键与外部点击关闭，隐藏“稍后”按钮；
   - 用户点击“前往下载”时，取 `remote.downloadPage.ifBlank { remote.file }`，通过 `Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))` 调起系统外部浏览器。

---

## 9. Material Design 3 自适应界面规范 (`ui/*`)

### 9.1 启动检查单页 (`SplashChecklistScreen`)
- 应用冷启动先展示 Material 3 启动检查单页（未授予存储权限时嵌入权限引导卡）。
- 中央以清单卡片实时列出各初始化/加载任务状态（Spinner / 绿色勾 + 耗时或 `304 缓存` / 黄色警告 / 红色叉）。
- 任一任务失败时，原地展开可滚动的错误详情区块（含任务名、URL 路径、状态码/异常堆栈摘要，带「复制错误日志」按钮，方便用户直接截图或文本上报），底部提供「重试」与「离线/忽略并继续进入」按钮。

### 9.2 响应式导航外壳 (`TscsAppShell`)
采用 Material 3 `NavigationSuiteScaffold` 结合 `ListDetailPaneScaffold`：
- **手机竖屏 (`COMPACT`)**：底部 4 项 `NavigationBar`（**探索**、**车库**、**公告**、**设置**）+ 右下角单一 `ExtendedFloatingActionButton`（滚动时折叠为纯图标）。
  - FAB 文案与行为由 `GameEnvironmentDetector`（及设置页 `targetGameMode`）自动驱动：检测到 Hmmsim 2 显示「启动 Hmmsim 2」、检测到 Hmmsim Legacy 显示「启动 Hmmsim Legacy」、未安装任何游戏时点击弹窗提示“未检测到已安装的 Hmmsim 游戏”。
- **平板 / 折叠屏展开态 / 横屏 (`MEDIUM` / `EXPANDED`)**：左侧 `NavigationRail`（底部含启动游戏按钮）；在「探索」与「车库」下启用 `ListDetailPaneScaffold` 左右双栏布局，右栏常驻展示选中包的 `PackDetailPane`。

### 9.3 平台徽章与双平台状态视觉规范 (`PlatformBadge`)
全应用统一使用简洁高辨识度徽章：
- **`H2`**（Hmmsim / Hmmsim 2）
- **`HL`**（Hmmsim Legacy）
- 当某个徽章匹配当前设备的 `effectivePlatform` 时给予主色强调；并结合状态图标/色点紧凑表达该平台的本地状态：
  - 未安装：中性轮廓徽章（如 `H2` / `HL`）
  - 已安装（`H2`）或已下载至 `HSRoutesDownload`（`HL`）且为最新：成功色实心徽章（如 `H2 ✓` / `HL ✓`）
  - 有新版本可更新：强调色徽章（如 `H2 ↑` / `HL ↑`）
  - 下载进行中：进度指示状态

### 9.4 核心页面交互规格

1. **探索页 (`ExploreScreen`) —— 全量在线目录（不再与已安装互斥）**：
   - 若处于离线快照模式，顶部显示离线状态横幅及「重新连接」按钮。
   - 顶部嵌入式 Material 3 `SearchBar`（实时过滤包名、拼音/Tag、原作者名、上传者名与 `identifier`），右侧提供同步状态按钮（点击打开 `SyncLogBottomSheet` 查看诊断日志）。
   - 筛选 `FilterChip` 行：
     - **平台筛选**：默认选中 **`全部`**（方便玩家跨两款游戏浏览全站作品），可随时切换 `全部` / `H2` / `HL`；
     - **排序切换**：`按时间` / `按热度`（绑定偏好 `popSort`）；
     - **安装状态筛选**：`全部` / `可更新` / `未安装` / `已安装`；
     - **上传者筛选**。
   - 若存在非空 `devNoticeRaw`，在列表上方渲染可展开查看的源公告卡片。
   - **线路包卡片 (`PackCard`)**：16:9 缩略图（Coil 3 先加载 `thumbnailLq` 占位渐变至 `thumbnail`）、包名、作者/原作者、日期、**`H2` / `HL` 平台支持与本地状态徽章**、以及最新版本号与 UGC 浏览/下载计数。

2. **车库页 (`LibraryScreen`) —— 双目录统一资产管理**：
   - 顶栏操作：`导入 ZIP` 按钮、`换车工坊` 按钮（当 `H2` 目录为空且当前游戏为 Hmmsim Legacy 时点击提示“换车仅适用于 Hmmsim 2 目录的线路包”）、刷新按钮。
   - 若检测到旧版客户端共存，置顶展示 `LegacyAppBanner`。
   - **全平台更新横幅**：统计 **`H2` 与 `HL` 两个目录下全部可更新的 `(pack, platform)` 条目**，顶部展示“发现 N 个更新”横幅及「全部更新」按钮。
   - 顶部提供本地平台筛选 Chip（默认 **`全部`**，可切 `H2` / `HL`）。
   - **活动下载队列分组**：展示每个 `(packId, platform)` 下载任务的平台徽章（`H2`/`HL`）、目标版本号、进度条、实时速率与已传/总字节数，支持暂停、继续、重试与取消。
   - **本地已安装/已下载资产分区（按作品聚合，全面覆盖边界情况）**：
     1. **匹配远程目录的作品**：按作品聚合为单张卡片，卡片内逐行列出该作品在本地存在的平台条目（`H2` 版本/大小/更新或卸载按钮；`HL` 版本/大小/更新或删除按钮，并附轻量提示“位于 `HSRoutesDownload`，需在游戏内选择导入”）。若该作品在 `H2` 目录存在换车派生包，以缩进子项挂于卡片下方（显示 `→ 换车: (列车列表)` 与独立删除按钮）。
     2. **远程已下架的 BCS 包（本地仍存在）**：`ManagedBcs` 编码文件但远程目录中已查无此 `identifier`。归入「已下架 / 仅本地」区块（或带醒目“远程已下架”标签），展示解析出的 `packId`、本地 `version`、平台徽章（`H2`/`HL`）、文件大小与日期，支持卸载（及 `H2` 下合规包的换车）。
     3. **孤立换车派生包**：父线路包已被卸载或远程下架的 `SwitchedRoute` 文件，归入「本地换车包」区块；若远程目录仍能查到父包则显示父包名称，否则显示 `parentPackId`，附带列车列表与删除按钮。
     4. **本地外部普通 ZIP 包**：`UnmanagedExternal` 文件归入底部「本地外部包」区块，展示原始文件名、所在目录徽章（`H2`/`HL`）、体积与日期，支持查看结构校验状态、删除（及 `H2` 下合规包的换车）。
   - 卸载/删除任何本地文件均需二次确认，删除成功后上报 `package_remove` 遥测并刷新双目录清单。

3. **包详情面板 (`PackDetailPane`) —— 并列双平台操作卡 + 任意版本选择**：
   - 进入详情页时并发异步拉取：
     - `GET /v2/mobile/packages/:identifier`（获取该包各平台的全部已验证历史版本列表）；
     - `GET /v2/mobile/description?pack={identifier}`（服务端模板渲染的多语言 HTML 简介）；
     - 若 `useUGCSource == true`，请求 UGC `act=view` 与 `act=query`。
   - 头部展示高清头图、包名、支持平台徽章（`H2` / `HL`）、UGC 统计、可展开的完整元数据列表（`identifier`、时间戳、上传者及其简介弹窗入口、原作者、主页链接、举报联系方式）。
   - **并列平台操作卡片区块 (`PlatformActionCard`)**：
     - 针对该作品支持的每个平台分别渲染一张操作卡片（**若当前设备的 `effectivePlatform` 在支持列表中，该平台卡片排在首位并带有「当前游戏」高亮标签**）。
     - 每张平台卡片包含：
       - 平台标题与徽章（`H2 · Hmmsim 2` / `HL · Hmmsim Legacy`）、最新版本与文件体积；
       - 本地状态行（`未安装` / `已安装 vX` / `已下载至 HSRoutesDownload vX` / `可更新至 vY`；`HL` 已下载时附简短导入提示）；
       - 主操作按钮组：根据本地与下载队列状态呈现 `下载` / `更新` / `进度条 + 取消` / `卸载(或删除文件)`；`H2` 平台已安装且支持换车时并列展示 `换车` 按钮；
       - **「历史版本 / 选择版本」按钮**：点击弹出 `VersionPickerSheet`，列出该平台全部已验证历史版本（含版本号与体积，当前本地已装版本高亮标记）。用户点击任意版本下载时：
         - 若本地该平台尚无文件，直接走 7.1 下载路由；
         - 若本地该平台已有任意版本文件，弹窗提示需先卸载当前版本（提供快捷卸载入口）；
         - 若所选平台与当前设备已安装游戏不一致，弹出一次轻量确认提示（如“当前检测到的是 Hmmsim 2，确定下载 Hmmsim Legacy 版本吗？”）。
   - 二级 `PrimaryTabRow`：`[线路简介]`（渲染 `/v2/mobile/description` 返回的服务端 HTML，支持 `window.bcs` 图片缩放与链接跳转）与 `[玩家评论]`（懒加载场景 4 UGC WebView）。

4. **换车工坊 (`TrainWorkshopSheet`)**：
   - 仅枚举与处理 `H2`（`hmmsimDir`）下的合规线路包与列车包。
   - 单屏分步交互：① 选择基础线路包（支持从详情页 `H2` 卡片预选带入）→ ② 从本地 `H2` 包手风琴列表中跨包多选列车目录（顶部展示已选列车 `AssistChip`）→ ③ 点击开始合成，展示流式打包进度，完成后提供「启动 Hmmsim 2」快捷操作。

5. **设置页 (`SettingsScreen`)**：
   - 持久化偏好设置项（DataStore）：
     - `targetGameMode`（目标游戏模式：`自动检测 (默认)` / `Hmmsim 2` / `Hmmsim Legacy`，展示当前自动检测到的包名与版本号）
     - `englishName`（优先显示英文名称，默认 `false`，同步影响 `X-BCS-LANG` 请求头与服务端 Notice 语言）
     - `popSort`（默认按热度排序，默认 `false`）
     - `useUGCSource`（启用评论与热度统计，默认 `true`）
     - `chooseSource`（启用多源选择页，默认 `true`）
     - `useIndexServer`（使用索引服务器，默认 `true`）以及单源配置项：`indexServers`（支持逗号分隔主备镜像）或单个 `sourceServer`（带恢复默认值按钮，注明单源体系仅最后一个 `Source` 生效）
     - `customHmmDir`（自定义 Hmmsim 2 目录路径，默认 `/storage/emulated/0/Hmmsim`；同时只读展示 Hmmsim Legacy 下载目录 `/storage/emulated/0/HSRoutesDownload`）
     - `closeAfterLaunchGame`（启动游戏后关闭本客户端，默认 `false`；开启时使用 `activity.finishAndRemoveTask()`，**禁止**调用 `exitProcess(0)`）
   - 诊断与关于区：显示并复制当前设备 `UUID`、查看启动与同步诊断日志、清理目录快照/图片/ZIP 检查缓存、手动检查应用更新、展示 GPL v3 与开源组件许可说明。

---

## 10. 实施里程碑与自动化验收门禁（Execution Milestones）

编码 Subagent **必须**严格按以下 6 个里程碑顺序推进，每个里程碑完成后运行 `./gradlew testDebugUnitTest assembleDebug` 验证通过方可进入下一阶段：

1. **Milestone 1：旧代码审计固化 + 工程脚手架 + 核心算法单元测试**
   - 完成第 2 节 `AUD-01` 至 `AUD-06` 全部旧代码常量与公式提取，整理审计记录文档；
   - 搭建 `me.zincbox.tscs` Gradle 工程、Hilt、单表 Room、DataStore、Material 3 Compose 基础骨架；
   - 实现 `Version`、`GamePlatform`、`FilenameCodec`、`EnvelopeCrypto`（含旧版外部身份文件解密）、`ChecksumSigner`、`isIpLiteral`；
   - 编写覆盖上述全部纯算法与旧版样本兼容性的 JUnit 单元测试。
2. **Milestone 2：三目录工作区、游戏环境检测、设备身份仲裁与双目录清单管理**
   - 实现 `StoragePermissionHelper`、`ExternalWorkspace`（自动维护 `/Hmmsim`、`/HSRoutesDownload`、`/bveContentService/.nomedia` 与原子移动回退）及 `PlatformInstaller` 抽象；
   - 实现 `GameEnvironmentDetector`（`com.Jeminie.Hmmsim2` `>= 2.0.0` 判定逻辑 + 手动模式覆盖）；
   - 实现 `DeviceIdentityManager`（1+3 仲裁、未授权防覆盖保护、旧版 4 路径恢复、自愈写回）；
   - 实现无 `FileObserver` 的双目录 `HmmsimInventoryManager` 与纯 UTF-8 异常安全的 `ZipInspectionCache`。
3. **Milestone 3：网络层（分域 TLS + 全链路标识头）+ `/v2/mobile/*` 客户端 + 单表 Room 与快照缓存**
   - 内置 `isrg_root_x1.pem` 与 `isrg_root_x2.pem`，实现 `UserAgentProvider`、`ClientMetadataInterceptor`（跨重定向保留全部 `X-BCS-*` 头）、`@CatalogHttpClient` 与 `@DownloadHttpClient`；
   - 实现 `TscsDatabase`（仅 `download_tasks`，复合主键 `(packId, platform)`）、`CatalogSnapshotCache`（单文件 JSON + ETag）；
   - 实现单源 `sources.json` 发现、`/v2/mobile/catalog`、`/v2/mobile/packages/:identifier`、`/v2/mobile/description`、以及 `devspec` / `UgcRepository` / `TelemetryRepository` / `UpdateRepository`；
   - 实现 `RunStartupChecklistUseCase` 与 `SplashChecklistScreen`。
4. **Milestone 4：双轨下载引擎 (`UIDT` + `WorkManager`) 与 WebView 体系**
   - 实现 `WebViewConfigurator`（严格执行 5.3 节最小权限矩阵与 UA/Header 注入）；
   - 实现 `PackTransferExecutor`（`{packId}_{platform}_{ver}.part` 断点续传、`DevSpec` 封禁模拟、`PK\x03\x04` + `PK\x05\x06` 二进制防假包校验、按平台原子部署与同平台旧版清理）、`DownloadScheduler`、`UidtDownloadJobService` 与 `PackDownloadWorker`；
   - 实现 `ResolveDownloadActionUseCase`（`sourceChoose` 默认 `true`、一键更新覆盖 vs 选历史版本先卸载阻断）与 `PreDownloadWebSheet`。
5. **Milestone 5：Material 3 双平台自适应 UI 全界面开发**
   - 实现 `TscsAppShell`（自动适配单一启动游戏 FAB）、`LegacyAppBanner`、`PlatformBadge` (`H2`/`HL`)、`ExploreScreen`（全量展示 + 平台/状态筛选）、`LibraryScreen`（双目录聚合 + 全平台更新横幅 + 已下架/孤立换车/外部包分区）、`BulletinScreen`、`SettingsScreen`（含目标游戏模式设置）；
   - 实现 `PackDetailPane`（按需拉取全量版本与服务端 HTML 简介、并列双平台操作卡、当前游戏置顶高亮、`VersionPickerSheet` 任意历史版本选择、Utterances OAuth 评论子窗口）与 `AppUpdateDialog`。
6. **Milestone 6：流式换车工坊 (`H2`)、标准 `ContentResolver` 导入与全链路收官**
   - 对照旧版 `TrainSwitchManager` 实现仅面向 `H2` 目录的 `ZipFile -> ZipOutputStream` 流式 `TrainSwitchEngine` 与 `TrainWorkshopSheet`；
   - 实现支持目标平台选择的 `ImportExternalZipUseCase` 与 `ImportZipDialog`；
   - 联调 `bvecontentservice://` Deep Link 与 `LaunchGameUseCase`，通过全部单元测试与 Debug 构建验收。
