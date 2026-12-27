package me.zincbox.tscs.domain.model

import me.zincbox.tscs.core.common.Version
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TrainSwitchEligibilityTest {

    private fun pack(
        canSwitchTrain: Boolean = true,
        validPack: Boolean = true,
        trainFolders: List<String> = listOf("trainA"),
        disallow: Boolean = false,
    ) = LocalPackInfo(
        file = File("/Hmmsim/line.zip"),
        packId = "line",
        version = Version("1.0.0"),
        sizeBytes = 100,
        displayName = "Line",
        canSwitchTrain = canSwitchTrain,
        isValidPackForTrainSwitching = validPack,
        trainFolders = trainFolders,
        disallowSwitchTrain = disallow,
    )

    @Test
    fun `route eligibility keeps its local rule and honors the remote flag`() {
        assertTrue(pack().isEligibleRoute)
        assertFalse(pack(canSwitchTrain = false).isEligibleRoute)
        assertFalse(pack(disallow = true).isEligibleRoute)
    }

    @Test
    fun `train source eligibility keeps its existing local rule and honors the remote flag`() {
        assertTrue(pack(canSwitchTrain = false).isEligibleTrainSource)
        assertFalse(pack(validPack = false).isEligibleTrainSource)
        assertFalse(pack(trainFolders = emptyList()).isEligibleTrainSource)
        assertFalse(pack(disallow = true, canSwitchTrain = false).isEligibleTrainSource)
    }
}
