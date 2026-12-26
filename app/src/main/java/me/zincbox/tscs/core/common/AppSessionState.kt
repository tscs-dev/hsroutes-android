package me.zincbox.tscs.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks whether the startup checklist has completed in this process lifetime.
 *
 * - After process death: new instance → [isInitialized] starts `false` → Splash runs.
 * - After config change: singleton survives → retains current value.
 * - After user exits and relaunches (process alive): singleton survives → skips Splash.
 */
@Singleton
class AppSessionState @Inject constructor() {

    /** Unique process-lifetime token used to reject stale WorkManager work after process death. */
    val sessionToken: String = UUID.randomUUID().toString()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _reloadCount = MutableStateFlow(0)
    val reloadCount: StateFlow<Int> = _reloadCount.asStateFlow()

    fun markInitialized() {
        _isInitialized.value = true
    }

    fun requestReload() {
        _isInitialized.value = false
        _reloadCount.value++
    }
}
