package me.zincbox.tscs.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_preferences")

/** Typed accessor around Preferences DataStore for user-facing settings. */
@Singleton
class AppPreferencesDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val store get() = context.dataStore

    // ── Keys (expand in later milestones) ──────────────────────────────

    private object Keys {
        val ENGLISH_NAME = booleanPreferencesKey("englishName")
        val POP_SORT = booleanPreferencesKey("popSort")
        val USE_UGC_SOURCE = booleanPreferencesKey("useUGCSource")
        val CHOOSE_SOURCE = booleanPreferencesKey("chooseSource")
        val USE_INDEX_SERVER = booleanPreferencesKey("useIndexServer")
        val INDEX_SERVERS = stringPreferencesKey("indexServers")
        val SOURCE_SERVER = stringPreferencesKey("sourceServer")
        val TARGET_GAME_MODE = stringPreferencesKey("targetGameMode")
        val CUSTOM_HMM_DIR = stringPreferencesKey("customHmmDir")
        val CLOSE_AFTER_LAUNCH = booleanPreferencesKey("closeAfterLaunchGame")
    }

    // ── Readers ────────────────────────────────────────────────────────

    val preferEnglish: Flow<Boolean> = store.data.map { it[Keys.ENGLISH_NAME] ?: false }
    val popSort: Flow<Boolean> = store.data.map { it[Keys.POP_SORT] ?: false }
    val useUgcSource: Flow<Boolean> = store.data.map { it[Keys.USE_UGC_SOURCE] ?: true }
    val chooseSource: Flow<Boolean> = store.data.map { it[Keys.CHOOSE_SOURCE] ?: true }
    val useIndexServer: Flow<Boolean> = store.data.map { it[Keys.USE_INDEX_SERVER] ?: true }
    val indexServers: Flow<String?> = store.data.map { it[Keys.INDEX_SERVERS] }
    val sourceServer: Flow<String?> = store.data.map { it[Keys.SOURCE_SERVER] }
    val targetGameMode: Flow<String> = store.data.map { it[Keys.TARGET_GAME_MODE] ?: "AUTO" }
    val customHmmDir: Flow<String?> = store.data.map { it[Keys.CUSTOM_HMM_DIR] }
    val closeAfterLaunch: Flow<Boolean> = store.data.map { it[Keys.CLOSE_AFTER_LAUNCH] ?: false }

    // ── Writers ────────────────────────────────────────────────────────

    suspend fun setPreferEnglish(value: Boolean) {
        store.edit { it[Keys.ENGLISH_NAME] = value }
    }

    suspend fun setPopSort(value: Boolean) {
        store.edit { it[Keys.POP_SORT] = value }
    }

    suspend fun setUseUgcSource(value: Boolean) {
        store.edit { it[Keys.USE_UGC_SOURCE] = value }
    }

    suspend fun setChooseSource(value: Boolean) {
        store.edit { it[Keys.CHOOSE_SOURCE] = value }
    }

    suspend fun setUseIndexServer(value: Boolean) {
        store.edit { it[Keys.USE_INDEX_SERVER] = value }
    }

    suspend fun setIndexServers(value: String) {
        store.edit { it[Keys.INDEX_SERVERS] = value }
    }

    suspend fun setSourceServer(value: String) {
        store.edit { it[Keys.SOURCE_SERVER] = value }
    }

    suspend fun setTargetGameMode(value: String) {
        store.edit { it[Keys.TARGET_GAME_MODE] = value }
    }

    suspend fun setCustomHmmDir(path: String?) {
        store.edit {
            if (path != null) it[Keys.CUSTOM_HMM_DIR] = path
            else it.remove(Keys.CUSTOM_HMM_DIR)
        }
    }

    suspend fun setCloseAfterLaunch(value: Boolean) {
        store.edit { it[Keys.CLOSE_AFTER_LAUNCH] = value }
    }
}
