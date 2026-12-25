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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.crypto.EnvelopeCrypto
import me.zincbox.tscs.core.log.AppLog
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
 * and DevSpec throttle.
 */
@Singleton
class DeviceIdentityManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workspace: ExternalWorkspace,
) {
    private val log = AppLog.logger<DeviceIdentityManager>()

    private object Keys {
        val CONFIRMED_UUID = stringPreferencesKey("confirmedUuid")
        val IS_CONFIRMED = booleanPreferencesKey("isUuidConfirmed")
    }

    private val store get() = context.identityStore

    private val _currentUuid = MutableStateFlow("")
    val currentUuid: StateFlow<String> = _currentUuid.asStateFlow()

    private val reconcileMutex = Mutex()

    suspend fun reconcileQuorum() = reconcileMutex.withLock { reconcileQuorumLocked() }

    suspend fun ensureUuid(): String? {
        currentUuid.value.takeIf { isValidUuid(it) }?.let { return it }
        return reconcileMutex.withLock {
            currentUuid.value.takeIf { isValidUuid(it) } ?: run {
                reconcileQuorumLocked()
                currentUuid.value.takeIf { isValidUuid(it) }
            }
        }
    }

    private suspend fun reconcileQuorumLocked() = withContext(Dispatchers.IO) {
        val slot0 = readSlot0()
        val extFiles = externalSlotFiles()
        val extValues = extFiles.map { readV1(it) }

        val winner = resolveWinner(
            slot0, extValues,
            fallbackGenerator = { generateFallbackUuid() },
        )

        val extPresent = extValues.count { it != null }
        val source = when {
            slot0 != null && extValues.any { it.equals(winner, ignoreCase = true) } -> "ds+ext"
            extValues.count { it.equals(winner, ignoreCase = true) } >= 2 -> "ext-majority"
            slot0.equals(winner, ignoreCase = true) -> "ds-alone"
            extValues.any { it.equals(winner, ignoreCase = true) } -> "ext-single"
            else -> "generated"
        }
        log.info(
            "Result: {}…, Source={} (slot0={}, ext={}/4)",
            winner.take(8), source, slot0 != null, extPresent,
        )

        // Selective write-back: only touch slots that are absent or stale.
        if (slot0 == null || !slot0.equals(winner, ignoreCase = true)) {
            writeSlot0(winner)
        }
        for ((i, file) in extFiles.withIndex()) {
            if (extValues[i] == null || !extValues[i].equals(winner, ignoreCase = true)) {
                writeV1(file, winner)
            }
        }

        _currentUuid.value = winner
    }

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

    private val idFileName: String by lazy {
        ".${FilenameCodec.encodeInvisibleString("INSTALLATION")}thumbnails"
    }

    private fun externalSlotFiles(): List<File> {
        val extRoot = Environment.getExternalStorageDirectory()
        return listOf(
            File(workspace.getWorkspaceDir(), idFileName),
            File(workspace.getHmmsimDir(), idFileName),
            File(File(File(extRoot, "Android"), "media"), idFileName),
            File(File(extRoot, "Documents"), idFileName),
        )
    }

    private fun readV1(file: File): String? = try {
        if (!file.exists()) null
        else {
            val content = file.readText(Charsets.UTF_8)
            val uuid = EnvelopeCrypto.decryptV1(content)
            uuid?.lowercase()?.takeIf { isValidUuid(it) }
        }
    } catch (_: Exception) {
        null
    }

    private fun writeV1(file: File, uuid: String) {
        try {
            file.parentFile?.mkdirs()
            val content = EnvelopeCrypto.encryptV1(uuid)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(tmp).use { fos ->
                fos.write(content.toByteArray(Charsets.UTF_8))
                fos.fd.sync()
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
            }
        } catch (_: Exception) {
            // Best-effort; slot will be healed on next reconciliation.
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
        private const val KNOWN_EMULATOR_SSAID = "9774d56d682e549c"
        private val UUID_REGEX = Regex(
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$",
            RegexOption.IGNORE_CASE,
        )

        internal fun isValidUuid(value: String): Boolean = UUID_REGEX.matches(value)

        internal val DEFAULT_OBSCURITY_ORDER = intArrayOf(2, 3, 0, 1)

        internal fun resolveWinner(
            slot0: String?,
            externalSlots: List<String?>,
            fallbackGenerator: () -> String,
            obscurityOrder: IntArray = DEFAULT_OBSCURITY_ORDER,
        ): String {
            val slot0Norm = slot0?.lowercase()?.takeIf { isValidUuid(it) }
            val extNorm = externalSlots.map { it?.lowercase()?.takeIf { u -> isValidUuid(u) } }
            val extNonNull = extNorm.filterNotNull()

            if (slot0Norm != null && extNonNull.any { it == slot0Norm }) {
                return slot0Norm
            }

            if (extNonNull.isNotEmpty()) {
                val freq = extNonNull.groupingBy { it }.eachCount()
                freq.entries
                    .filter { it.value >= 2 }
                    .maxByOrNull { it.value }
                    ?.let { return it.key }
            }

            if (slot0Norm != null) return slot0Norm

            for (idx in obscurityOrder) {
                extNorm.getOrNull(idx)?.let { return it }
            }

            return fallbackGenerator()
        }
    }
}
