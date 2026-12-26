package com.example.engine

import com.example.data.HtmlClipItem
import com.example.data.RenderConfig
import com.example.data.RenderProgressState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

data class PendingRenderJob(
    val clips: List<HtmlClipItem>,
    val config: RenderConfig
)

/**
 * Process-scoped state coordinator linking RenderForegroundService and Compose UI.
 */
object RenderSessionManager {

    private val _state = MutableStateFlow<RenderProgressState>(RenderProgressState.Idle)
    val state: StateFlow<RenderProgressState> = _state.asStateFlow()

    @Volatile
    var pendingJob: PendingRenderJob? = null
        private set

    val cancelRequested = AtomicBoolean(false)

    fun submitJob(clips: List<HtmlClipItem>, config: RenderConfig) {
        cancelRequested.set(false)
        pendingJob = PendingRenderJob(clips = clips.toList(), config = config)
        _state.value = RenderProgressState.Preparing("রেন্ডার ইঞ্জিন প্রস্তুত হচ্ছে…")
    }

    fun consumeJob(): PendingRenderJob? {
        val job = pendingJob
        pendingJob = null
        return job
    }

    fun updateState(newState: RenderProgressState) {
        _state.value = newState
    }

    fun requestCancel() {
        cancelRequested.set(true)
    }

    fun resetToIdle() {
        cancelRequested.set(false)
        _state.value = RenderProgressState.Idle
    }
}
