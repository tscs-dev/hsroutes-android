package me.zincbox.tscs.core.identity

import android.content.Context
import android.os.Environment
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.crypto.EnvelopeCrypto
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.FilenameCodec
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.identityStore: DataStore<Preferences>
    by preferencesDataStore(name = "identity_preferences")

/**
 * Manages the stable device UUID used for `X-BCS-UUID`, UGC, telemetry,
 * and DevSpec throttle/ban checks.
 *
 * Implements a 1+3 slot majority-vote arbitration scheme with self-healing
 * write-back and legacy (old BCSC) identity file recovery.
 */
@Singleton
class DeviceIdentityManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workspace: ExternalWorkspace,
    private val logger: me.zincbox.tscs.core.common.AppLogger,
) {
    private object Keys {
        val CONFIRMED_UUID = stringPreferencesKey("confirmedUuid")
        val IS_CONFIRMED = booleanPreferencesKey("isUuidConfirmed")
    }

    private val store get() = context.identityStore

    private val _currentUuid = MutableStateFlow("")
    val currentUuid: StateFlow<String> = _currentUuid.asStateFlow()

    // ── Pre-permission fast path ───────────────────────────────────────

    /**
     * Returns a UUID without requiring external-storage access.
     * If Slot 0 is confirmed, returns that value; otherwise derives
     * a deterministic temporary UUID from ANDROID_ID (never persisted
     * to Slot 0 at this stage to avoid overwriting a real identity
     * that might exist in external storage).
     */
    suspend fun getPrePermissionUuid(): String {
        val confirmed = store.data.map { it[Keys.CONFIRMED_UUID] }.first()
        val isConfirmed = store.data.map { it[Keys.IS_CONFIRMED] ?: false }.first()
        if (isConfirmed && !confirmed.isNullOrBlank()) {
            _currentUuid.value = confirmed
            return confirmed
        }
        val temp = generateFallbackUuid()
        _currentUuid.value = temp
        return temp
    }

    // ── Full quorum reconciliation (requires storage permission) ──────

    /**
     * Reads all slots (internal Slot 0, modern external Slots 1-3,
     * and legacy BCSC identity files), runs majority-vote arbitration,
     * and self-heals any inconsistent or missing slots.
     */
    suspend fun reconcileQuorum() = withContext(Dispatchers.IO) {
        val slot0 = readSlot0()
        val modernSlots = listOf(readModernSlot(1), readModernSlot(2), readModernSlot(3))
        val legacyVotes = readAllLegacySlots()

        val winner = resolveWinner(slot0, modernSlots, legacyVotes) { generateFallbackUuid() }

        val slotPresent = modernSlots.count { it != null }
        val legacyCount = legacyVotes.size
        val source = when {
            modernSlots.count { it?.lowercase() == winner.lowercase() } >= 2 -> "modern majority"
            slot0?.lowercase() == winner.lowercase() -> "slot0"
            legacyVotes.any { it.lowercase() == winner.lowercase() } -> "legacy recovery"
            else -> "new generation"
        }
        logger.info(TAG, "Result: ${winner.take(8)}…, Source=$source (slot0=${slot0 != null}, new=$slotPresent/3, old=$legacyCount)")

        writeSlot0(winner)

        for (index in 1..3) {
            val current = modernSlots[index - 1]
            if (current == null || current.lowercase() != winner.lowercase()) {
                writeModernSlot(index, winner)
            }
        }

        _currentUuid.value = winner
    }

    // ── Slot I/O ───────────────────────────────────────────────────────

    private suspend fun readSlot0(): String? {
        val confirmed = store.data.map { it[Keys.CONFIRMED_UUID] }.first()
        val isConfirmed = store.data.map { it[Keys.IS_CONFIRMED] ?: false }.first()
        return if (isConfirmed && !confirmed.isNullOrBlank()) confirmed else null
    }

    private suspend fun writeSlot0(uuid: String) {
        store.edit {
            it[Keys.CONFIRMED_UUID] = uuid
            it[Keys.IS_CONFIRMED] = true
        }
    }

    private fun modernSlotFile(index: Int): File = when (index) {
        1 -> File(workspace.getWorkspaceDir(), ".bcs_id_v2")
        2 -> File(workspace.getHmmsimDir(), ".bcs_identity")
        3 -> File(File(Environment.getExternalStorageDirectory(), "Documents"), ".bcs_identity")
        else -> throw IllegalArgumentException("Invalid slot index: $index")
    }

    private fun readModernSlot(index: Int): String? = try {
        val file = modernSlotFile(index)
        if (!file.exists()) null
        else EnvelopeCrypto.decryptV2(file.readBytes())
    } catch (_: Exception) {
        null
    }

    private fun writeModernSlot(index: Int, uuid: String) {
        try {
            val file = modernSlotFile(index)
            file.parentFile?.mkdirs()
            val data = EnvelopeCrypto.encryptV2(uuid)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(tmp).use { fos ->
                fos.write(data)
                fos.fd.sync()
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
            }
        } catch (_: Exception) {
            // Best-effort write; slot will be healed on next reconciliation
        }
    }

    // ── Legacy BCSC identity files (V1, read-only) ─────────────────────

    private val legacyIdFileName: String by lazy {
        ".${FilenameCodec.encodeInvisibleString("INSTALLATION")}thumbnails"
    }

    private fun legacySlotFiles(): List<File> {
        val extRoot = Environment.getExternalStorageDirectory()
        return listOf(
            File(File(File(extRoot, "Android"), "media"), legacyIdFileName),
            File(File(extRoot, "Android"), legacyIdFileName),
            File(workspace.getWorkspaceDir(), legacyIdFileName),
            File(workspace.getHmmsimDir(), legacyIdFileName),
        )
    }

    private fun readAllLegacySlots(): List<String> = legacySlotFiles().mapNotNull { file ->
        try {
            if (!file.exists()) return@mapNotNull null
            val content = file.readText(Charsets.UTF_8)
            val uuid = EnvelopeCrypto.decryptV1(content) ?: return@mapNotNull null
            if (isValidUuid(uuid)) uuid.lowercase() else null
        } catch (_: Exception) {
            null
        }
    }

    // ── Utilities ──────────────────────────────────────────────────────

    private fun generateFallbackUuid(): String {
        @Suppress("HardwareIds")
        val ssaid = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (_: Exception) {
            null
        }
        return if (!ssaid.isNullOrBlank() && ssaid != KNOWN_EMULATOR_SSAID) {
            UUID.nameUUIDFromBytes("tscs-device-v2:$ssaid".toByteArray()).toString()
        } else {
            UUID.randomUUID().toString()
        }
    }

    companion object {
        private const val TAG = "Identity"
        private const val KNOWN_EMULATOR_SSAID = "9774d56d682e549c"
        private val UUID_REGEX = Regex(
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$",
            RegexOption.IGNORE_CASE,
        )

        internal fun isValidUuid(value: String): Boolean = UUID_REGEX.matches(value)

        /**
         * Pure-function majority-vote arbitration, extracted for unit testing.
         *
         * Priority order:
         * 1. Modern external Slots 1-3 with >= 2 votes
         * 2. All 4 slots (Slot 0 + 1-3) with >= 2 votes
         * 3. Legacy votes by highest frequency
         * 4. Any single surviving modern slot
         * 5. Newly generated fallback
         */
        internal fun resolveWinner(
            slot0: String?,
            modernSlots: List<String?>,
            legacyVotes: List<String>,
            fallbackGenerator: () -> String,
        ): String {
            val modernNorm = modernSlots.mapNotNull { it?.lowercase()?.takeIf { u -> isValidUuid(u) } }
            val slot0Norm = slot0?.lowercase()?.takeIf { isValidUuid(it) }

            // P1: Modern Slots 1-3 majority (>= 2)
            val modernFreq = modernNorm.groupingBy { it }.eachCount()
            modernFreq.entries
                .filter { it.value >= 2 }
                .maxByOrNull { it.value }
                ?.let { return it.key }

            // P2: Slot 0 + Slots 1-3 majority (>= 2)
            val allModernVotes = buildList {
                if (slot0Norm != null) add(slot0Norm)
                addAll(modernNorm)
            }
            val allFreq = allModernVotes.groupingBy { it }.eachCount()
            allFreq.entries
                .filter { it.value >= 2 }
                .maxByOrNull { it.value }
                ?.let { return it.key }

            // P3: Legacy votes by highest frequency
            val legacyNorm = legacyVotes.map { it.lowercase() }.filter { isValidUuid(it) }
            if (legacyNorm.isNotEmpty()) {
                val legacyFreq = legacyNorm.groupingBy { it }.eachCount()
                legacyFreq.maxByOrNull { it.value }?.let { return it.key }
            }

            // P4: Any single surviving modern slot
            if (slot0Norm != null) return slot0Norm
            modernNorm.firstOrNull()?.let { return it }

            // P5: Freshly generated
            return fallbackGenerator()
        }
    }
}
