package com.nick.screenpilot

import kotlinx.coroutines.flow.MutableStateFlow

/** In-process status. Manual swipe relay only; never auto-fire on red pixels. */
object RuntimeState {
    val status = MutableStateFlow("Stopped")
    val frames = MutableStateFlow(0L)
    val detection = MutableStateFlow<RedSignal?>(null)
    val lastGesture = MutableStateFlow("None")
    val accessReady = MutableStateFlow(false)
    val autoArmed = MutableStateFlow(false)
    val recording = MutableStateFlow(false)
    val samples = MutableStateFlow(0)
    val trainingCount = MutableStateFlow(0)
    val dragLimitDp = MutableStateFlow(88f)
    @Volatile var fireX = .85f
    @Volatile var fireY = .72f
    @Volatile var sensitivity = .35f
    @Volatile var exploratoryScan = false

    fun disarm() {
        autoArmed.value = false
        AgentEngine.reset()
    }
}
data class RedSignal(val x: Float, val y: Float, val signal: Float, val count: Int)
