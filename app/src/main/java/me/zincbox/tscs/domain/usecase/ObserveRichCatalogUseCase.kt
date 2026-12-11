package me.zincbox.tscs.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.DownloadRepository
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.domain.model.PackPlatformKey
import me.zincbox.tscs.domain.model.PlatformLocalState
import me.zincbox.tscs.domain.model.RichPack
import me.zincbox.tscs.domain.model.toDomainState
import javax.inject.Inject

/**
 * Combines [CatalogRepository.state], [HmmsimInventoryManager.inventory],
 * and [DownloadRepository.observeAll] into a unified [Flow] of [RichPack] list.
 *
 * Re-emits whenever any source changes, providing a single reactive data stream
 * for the Explore and Library screens.
 */
class ObserveRichCatalogUseCase @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val inventoryManager: HmmsimInventoryManager,
    private val downloadRepo: DownloadRepository,
) {
    operator fun invoke(): Flow<List<RichPack>> = combine(
        catalogRepo.state,
        inventoryManager.inventory,
        downloadRepo.observeAll(),
    ) { catalog, inventory, tasks ->

        val taskMap = tasks.associate { (it.packId to it.platform) to it.toDomainState() }

        catalog.packages.values.map { pkg ->
            val uploader = catalog.uploaders[pkg.uploader]
            val ugcPop = catalog.ugcPopMap[pkg.identifier]

            val platformStates = mutableMapOf<GamePlatform, PlatformLocalState>()

            for ((apiName, summary) in pkg.latestFiles) {
                val gp = GamePlatform.fromApiName(apiName) ?: continue
                val key = PackPlatformKey(pkg.identifier, gp)

                val localFiles = inventory.bcsGrouped[key] ?: emptyList()
                val activeLocal = inventory.activeVersions[key]
                val installedVersion = activeLocal?.version

                val remoteVersion = summary.version
                val hasUpdate = if (installedVersion != null && remoteVersion.isNotBlank()) {
                    try {
                        Version(remoteVersion) > installedVersion
                    } catch (_: Exception) { false }
                } else false

                val downloadTask = taskMap[pkg.identifier to gp.apiName]

                val switchedRoutes = inventory.switchedRoutes.filter {
                    it.parentPackId == pkg.identifier && it.platform == gp
                }

                platformStates[gp] = PlatformLocalState(
                    installedVersion = installedVersion,
                    latestRemoteVersion = remoteVersion,
                    remoteSize = summary.size,
                    hasUpdate = hasUpdate,
                    downloadTask = downloadTask,
                    localFiles = localFiles,
                    switchedRoutes = switchedRoutes,
                )
            }

            RichPack(
                catalog = pkg,
                uploader = uploader,
                ugcPop = ugcPop,
                platformStates = platformStates,
            )
        }
    }
}
