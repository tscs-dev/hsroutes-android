package me.zincbox.tscs.domain.model

import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.domain.usecase.TrainSwitchEngine
import java.io.File

/**
 * Lightweight info about a local H2 pack for the train-switch UI.
 * Combines data from [me.zincbox.tscs.core.storage.ParsedLocalFile] and optionally from the catalog.
 */
data class LocalPackInfo(
    val file: File,
    val packId: String,
    val version: Version,
    val sizeBytes: Long,
    /** Display name: catalog name if available, otherwise packId. */
    val displayName: String,
    /** True when ZipInspectionCache reports canSwitchTrain == true. */
    val canSwitchTrain: Boolean,
    /** True when ZipInspectionCache reports isValidHmmsimBvePack == true. */
    val isValidPackForTrainSwitching: Boolean,
    /** Sorted train folder names from ZipInspectionCache. */
    val trainFolders: List<String>,
    /** Remote author/catalog flag; disallows using this pack in either workshop role. */
    val disallowSwitchTrain: Boolean = false,
) {
    /** True when this pack can be selected as the base route. */
    val isEligibleRoute: Boolean
        get() = canSwitchTrain && !disallowSwitchTrain

    /** True when this pack can be selected as a train source. */
    val isEligibleTrainSource: Boolean
        get() = !disallowSwitchTrain && isValidPackForTrainSwitching && trainFolders.isNotEmpty()
}

/** Result of the train-switch operation. */
sealed class SwitchResult {
    data class Success(@Suppress("unused") val outputFile: File) : SwitchResult()
    data class Error(val message: String) : SwitchResult()
}

/** Full UI state for the TrainSwitchScreen. */
data class TrainSwitchUiState(
    /** Current step: 1=select route pack, 2=select train source, 3=select trains, 4=execute. */
    val step: Int = 1,
    /** All eligible H2 local packs with inspection results. */
    val h2Packs: List<LocalPackInfo> = emptyList(),
    /** Whether the pack list is still loading (ZIP inspection in progress). */
    val isLoadingPacks: Boolean = true,
    /** Selected route pack (Step 1). */
    val selectedRoutePack: LocalPackInfo? = null,
    /** Selected train source pack (Step 2). */
    val selectedTrainPack: LocalPackInfo? = null,
    /** Train folders available from the selected train source. */
    val availableTrainFolders: List<String> = emptyList(),
    /** User-selected train folder names (Step 3). */
    val selectedTrains: Set<String> = emptySet(),
    /** True while the merge operation is running. */
    val isRunning: Boolean = false,
    /** Progress during the merge operation. */
    val progress: TrainSwitchEngine.Progress? = null,
    /** Final result after the merge completes. */
    val result: SwitchResult? = null,
)
