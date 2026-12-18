---
name: M1-M2 Code Audit
overview: 对照 PRD (general-plan.md) 和旧代码审计报告 (audit-report.local.md)，对 Milestone 1 和 2 已完成代码进行系统性审计，列出所有偏差、缺失和设计顾虑。
todos:
  - id: fix-zip-5cond
    content: FINDING-01：决定 isValidHmmsimBvePack 是保留 4 条件分离设计还是改回 5 条件（严格 AUD-05）
    status: pending
  - id: fix-runblocking
    content: FINDING-03：重构 ExternalWorkspace.getHmmsimDir() 消除 runBlocking
    status: pending
  - id: fix-zip-fsync
    content: FINDING-04：ZipInspectionCache.persistCache() 补上 fd.sync()
    status: pending
  - id: fix-manifest-nsc
    content: FINDING-05：AndroidManifest 补 networkSecurityConfig 属性 + 创建占位 xml
    status: pending
  - id: fix-dao-type
    content: FINDING-08：DownloadTaskDao.updateProgress status 参数改为 DownloadStatus 枚举
    status: pending
  - id: fix-scan-redundant
    content: FINDING-07：移除 HmmsimInventoryManager 中冗余的 .part/.tmp 检查（可选）
    status: pending
isProject: false
---

# Milestone 1-2 代码审计报告

## 总体评估

M1/M2 整体完成度良好。核心算法（FilenameCodec、EnvelopeCrypto、ChecksumSigner、Version）经测试验证与旧代码行为一致；存储三目录架构、设备身份仲裁、双目录清单管理和 ZIP 检查缓存均已按 PRD 实现。以下是逐项审计发现。

---

## FINDING-01（严重）：ZipInspectionCache `isValidHmmsimBvePack` 仅含 4 项条件，PRD 要求 5 项

**位置**：[ZipInspectionCache.kt](app/src/main/java/me/zincbox/tscs/core/storage/ZipInspectionCache.kt) 第 140 行

**现状**：
```kotlin
val isValid = hasObject && hasTrain && hasRoute && hasRouteIndex
// canSwitchTrain = isValid && !authorRestrictedSwitch
```

**PRD 要求**（第 4.5 节）："`isValidHmmsimPack: Boolean`（严格执行【AUD-05】的 5 项判定条件）"。AUD-05 明确定义：
```
IsHmmsimPack = hasObject && hasTrain && hasRoute && hasRouteIndex && allowChangeTrain
```

**旧代码行为确认**：旧版 `ZipPackage.kt` 第 64 行 `IsHmmsimPack = hasObject && hasTrain && hasRoute && hasRouteIndex && allowChangeTrain`，当 `railway/route/routes.txt` 存在时，整个包被视为"非合规 Hmmsim 包"。旧版 `InstallZipActivity` 和 `TrainSwitchManager` 均以 `IsHmmsimPack` 作为前置校验。

**影响**：
- 外部 ZIP 导入（Milestone 6）时，包含 `railway/route/routes.txt` 的包在旧版会被拒绝导入 H2 目录，新代码会允许
- 语义上这实际是个设计问题：这种包仍然能被 Hmmsim 加载，只是作者不允许换车

**需要决策**：是严格按旧代码（5 条件合一），还是保留新代码的分离设计（4 条件为 valid，第 5 条件仅影响 canSwitchTrain）？

---

## FINDING-02（中等）：LocaleText 未预留 `sa`（搜索别名）字段

**位置**：[LocaleText.kt](app/src/main/java/me/zincbox/tscs/core/common/LocaleText.kt)

**现状**：仅含 `lo` 和 `en` 两个字段。

**PRD catalog API 中涉及 `sa` 的字段**（第 6.1 节）：
- 包 (package)：`nameSa`、`originSa`
- 上传者 (uploader)：`nameSa`

这些 `sa` 字段是拼音/搜索别名，功能上属于搜索辅助数据，不是面向用户的本地化显示文本。

**分析**：有两种方案——
- 方案 A：在 `LocaleText` 中加入 `sa` 字段 → DTO 映射简洁，但 `LocaleText` 职责变混（显示 + 搜索）
- 方案 B：在 DTO/domain model 中将 `sa` 作为独立字段 → `LocaleText` 保持纯粹的双语显示对
- 当前方案 B 的隐含风险：Milestone 3 编写 catalog DTO 时若不注意，可能忘记给 uploader name、origin name 建立 `sa` 字段

**建议**：保持方案 B（当前做法），但在 Milestone 3 建 DTO 时确保 `sa` 字段不被遗漏。

---

## FINDING-03（中等）：ExternalWorkspace.getHmmsimDir() 使用 `runBlocking` 读取 DataStore

**位置**：[ExternalWorkspace.kt](app/src/main/java/me/zincbox/tscs/core/storage/ExternalWorkspace.kt) 第 34-36 行

```kotlin
fun getHmmsimDir(): File {
    val custom = runBlocking { prefs.customHmmDir.first() }
    return if (!custom.isNullOrBlank()) File(custom) else File(extRoot, "Hmmsim")
}
```

**问题**：
- `runBlocking` 在主线程上调用时会阻塞 UI
- 该方法被 `HmmsimInventoryManager.scanDirectory`、`DeviceIdentityManager.modernSlotFile(2)`、`StorageModule` 的 DI provider 间接调用
- Splash 阶段多任务并发时，DataStore 尚未初始化完毕可能造成延迟

**建议**：改为 suspend function，或在初始化时缓存 customHmmDir 值到一个 `@Volatile var`，后续同步读取缓存值。需要注意的是 `PlatformInstaller` 的 `targetDirProvider` lambda 也在同步上下文中调用 `getHmmsimDir()`。

---

## FINDING-04（低）：ZipInspectionCache.persistCache() 缺少 `fsync`

**位置**：[ZipInspectionCache.kt](app/src/main/java/me/zincbox/tscs/core/storage/ZipInspectionCache.kt) 第 207-216 行

```kotlin
private fun persistCache() {
    val tmp = File(file.parentFile, "${file.name}.tmp")
    tmp.writeText(json.encodeToString(memoryCache), Charsets.UTF_8)
    if (!tmp.renameTo(file)) { tmp.delete() }
}
```

**对比**：`DeviceIdentityManager.writeModernSlot` 正确使用了 `fos.fd.sync()` + `renameTo`；`ExternalWorkspace.moveAtomically` 也有 `fos.fd.sync()`。PRD 一致要求 `tmp + fsync + renameTo` 原子替换模式。

**影响**：作为缓存文件，断电数据丢失不会造成功能性问题（只是下次要重新检查 ZIP），风险较低。但为了代码一致性，建议补上。

---

## FINDING-05（低）：AndroidManifest 缺少 `networkSecurityConfig` 属性

**位置**：[AndroidManifest.xml](app/src/main/AndroidManifest.xml) 第 22-32 行

**现状**：`<application>` 标签设置了 `usesCleartextTraffic="true"`，但缺少 `android:networkSecurityConfig="@xml/network_security_config"` 属性，对应的 `res/xml/network_security_config.xml` 文件也不存在。

**PRD 要求**（第 3.3 节第 2 项及第 5.2 节第 1 项）：需要在 network_security_config 中配置 `<base-config cleartextTrafficPermitted="true">` 并信任 `system` + `@raw/isrg_root_x1` + `@raw/isrg_root_x2`。

**影响**：属于 Milestone 3 的 TLS 配置工作，但 manifest 中的引用属于骨架搭建（Milestone 1），可以提前补上占位。

---

## FINDING-06（低）：缺少 `AppLogger.kt`（内存环形诊断日志）

**位置**：PRD 第 3.2 节列出 `core/common/AppLogger.kt (内存环形诊断日志)` 为基础设施。

**现状**：未创建该文件。诊断日志功能用于 `SyncLogBottomSheet`（Milestone 5）和设置页日志查看。

**影响**：不影响 M1/M2 功能，但 Milestone 3 的 Splash 检查单和网络层可能需要写入诊断日志。建议在 M3 开始前创建基础骨架。

---

## FINDING-07（信息）：HmmsimInventoryManager 的 `.part`/`.tmp` 过滤存在冗余

**位置**：[HmmsimInventoryManager.kt](app/src/main/java/me/zincbox/tscs/core/storage/HmmsimInventoryManager.kt) 第 49-51 行

```kotlin
if (!name.endsWith(".zip", ignoreCase = true)) return@mapNotNull null
if (name.endsWith(".part", ignoreCase = true)) return@mapNotNull null
if (name.endsWith(".tmp", ignoreCase = true)) return@mapNotNull null
```

**分析**：`.part` 和 `.tmp` 文件不以 `.zip` 结尾，已被第一个 `endsWith(".zip")` 过滤掉。这两行冗余检查不会造成 bug，仅影响可读性。对于 `.zip.part` 这种名称也不会通过 `.zip` 检查。

---

## FINDING-08（信息）：DownloadTaskDao.updateProgress 使用 String 类型的 status 参数

**位置**：[DownloadTaskDao.kt](app/src/main/java/me/zincbox/tscs/core/database/DownloadTaskDao.kt) 第 39-45 行

```kotlin
suspend fun updateProgress(
    packId: String, platform: String,
    status: String, downloadedBytes: Long, speed: Long, now: Long,
)
```

**分析**：Entity 中 `status` 类型为 `DownloadStatus` 枚举，Room 通过 TypeConverter 自动转换。但 DAO 的 `@Query` 参数直接使用 `String`，调用方需要手动传 `DownloadStatus.RUNNING.name`。建议参数类型改为 `DownloadStatus`，让 Room 自动处理转换，提高类型安全性。

---

## FINDING-09（信息）：IpLiteralUtils.isIpv6Syntax 校验较宽松

**位置**：[IpLiteralUtils.kt](app/src/main/java/me/zincbox/tscs/core/network/IpLiteralUtils.kt) 第 44-51 行

**分析**：IPv6 语法检查只验证包含 `:`、字符集匹配 `[0-9a-fA-F:.]+`、分组数 3-9。像 `"a:b:c"` 这种非法地址会被误判为 IPv6。但该路径仅作为 API 26-28 的回退（API 29+ 使用系统 `InetAddresses.isNumericAddress`），且误判结果仅导致对该"IP"的 TLS 校验略宽松，实际风险极低。

---

## FINDING-10（信息）：ChecksumSigner 和 EnvelopeCrypto 的 Base64 实现兼容性已确认

**对比**：旧代码使用 `android.util.Base64.encodeToString(bytes, Base64.NO_WRAP)`，新代码使用 `java.util.Base64.getEncoder().encodeToString(bytes)`。两者产出相同编码（标准 Base64，含 padding，无换行）。`java.util.Base64` 自 API 26 起可用，匹配 minSdk。EnvelopeCrypto V1 `decryptV1` 能正确解析旧版文件（三行格式顺序一致、解密+校验逻辑一致）。

---

## FINDING-11（信息）：测试覆盖度评估

| 模块 | 单元测试 | 覆盖评估 |
|------|---------|---------|
| Version | VersionTest (8 tests) | 完善：等值、比较、后缀剥离、异常输入 |
| FilenameCodec | FilenameCodecTest (12 tests) | 完善：编解码回环、常量校验、BCS/BCT 解析、边界情况 |
| EnvelopeCrypto | EnvelopeCryptoTest (12 tests) | 完善：V1/V2 回环、篡改检测、格式校验 |
| ChecksumSigner | ChecksumSignerTest (8 tests) | 完善：含手动 MD5 对照验证 |
| IpLiteralUtils | IpLiteralUtilsTest (6 tests) | 合理：IPv4/IPv6/hostname 覆盖 |
| DeviceIdentity | DeviceIdentityQuorumTest (10 tests) | 完善：P1-P5 全优先级 + 边界 |
| ZipInspectionCache | ZipInspectionCacheTest (9 tests) | 完善：5 条件组合、大小写、反斜杠 |
| HmmsimInventoryManager | HmmsimInventoryManagerTest (10 tests) | 完善：扫描过滤、聚合、多版本 |
| ExternalWorkspace | ExternalWorkspaceTest (3 tests) | 基础：仅文件操作语义，无 suspend 路径测试 |

**缺失测试**：
- `GameEnvironmentDetector`：无单元测试（依赖 Android `PackageManager`，需 Robolectric 或 instrumented test）
- `StoragePermissionHelper`：无单元测试（同上，依赖 Android API）

---

## 其他确认通过的检查项

- AndroidManifest 权限集、`<queries>` 声明、`launchMode="singleTask"`、`requestLegacyExternalStorage="true"` 均符合 PRD 3.3
- Room 单表 `download_tasks` 复合主键 `(packId, platform)` 和全部字段定义符合 PRD 6.3
- 设备身份旧版 4 路径顺序与 AUD-02 一致，且正确排除了旧版内部私有路径（PRD 1.2 合规）
- `DeviceIdentityManager` 未获权限时不写 Slot 0（防覆盖保护）符合 PRD 4.3
- `PlatformInstaller` 接口抽象 + `DirectoryMoveInstaller` 实现符合 PRD 4.1
- DataStore 偏好键值完整，覆盖 PRD 9.5 节全部设置项
- Hilt DI 模块（StorageModule、DatabaseModule、CoroutineScopesModule）结构合理
