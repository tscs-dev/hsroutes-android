package me.zincbox.tscs.domain.model

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.storage.ParsedLocalFile

/** Composite key for grouping packs by identifier and target platform. */
data class PackPlatformKey(val packId: String, val platform: GamePlatform)

/**
 * Immutable snapshot of all `.zip` files found across the Hmmsim (H2)
 * and Hmmsim Legacy (HL) directories.
 */
data class LocalInventory(
    /** Every parsed file from both directories. */
    val allFiles: List<ParsedLocalFile>,
    /**
     * [ManagedBcs][ParsedLocalFile.ManagedBcs] entries grouped by
     * `(packId, platform)`, ordered by [me.zincbox.tscs.core.common.Version] descending within each group.
     */
    val bcsGrouped: Map<PackPlatformKey, List<ParsedLocalFile.ManagedBcs>>,
    /** The highest-version file per `(packId, platform)`. */
    val activeVersions: Map<PackPlatformKey, ParsedLocalFile.ManagedBcs>,
    /** All train-switch derivative packs. */
    val switchedRoutes: List<ParsedLocalFile.SwitchedRoute>,
    /** All non-BCS external `.zip` files. */
    val unmanagedFiles: List<ParsedLocalFile.UnmanagedExternal>,
) {
    companion object {
        val EMPTY = LocalInventory(
            allFiles = emptyList(),
            bcsGrouped = emptyMap(),
            activeVersions = emptyMap(),
            switchedRoutes = emptyList(),
            unmanagedFiles = emptyList(),
        )

        /** Builds an aggregated [LocalInventory] from a flat list of parsed files. */
        fun from(files: List<ParsedLocalFile>): LocalInventory {
            val bcs = mutableListOf<ParsedLocalFile.ManagedBcs>()
            val switched = mutableListOf<ParsedLocalFile.SwitchedRoute>()
            val unmanaged = mutableListOf<ParsedLocalFile.UnmanagedExternal>()

            for (f in files) {
                when (f) {
                    is ParsedLocalFile.ManagedBcs -> bcs.add(f)
                    is ParsedLocalFile.SwitchedRoute -> switched.add(f)
                    is ParsedLocalFile.UnmanagedExternal -> unmanaged.add(f)
                }
            }

            val grouped = bcs
                .groupBy { PackPlatformKey(it.packId, it.platform) }
                .mapValues { (_, list) -> list.sortedByDescending { it.version } }

            val active = grouped.mapValues { (_, list) -> list.first() }

            return LocalInventory(
                allFiles = files,
                bcsGrouped = grouped,
                activeVersions = active,
                switchedRoutes = switched,
                unmanagedFiles = unmanaged,
            )
        }
    }
}
