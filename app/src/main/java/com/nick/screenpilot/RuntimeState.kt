package com.nick.screenpilot

import kotlinx.coroutines.flow.MutableStateFlow

/** In-process observable state: no network connections or hidden services. */
object RuntimeState {
    val status = MutableStateFlow("Stopped")
    val frames = MutableStateFlow(0L)
    val detection = MutableStateFlow<RedSignal?>(null)
    val lastGesture = MutableStateFlow("None")
    val accessReady = MutableStateFlow(false)
    val autoArmed = MutableStateFlow(false)
    val recording = MutableStateFlow(false)
    val samples = MutableStateFlow(0)
    @Volatile var fireX = 0.85f
    @Volatile var fireY = 0.76f
    @Volatile var sensitivity = 0.35f
    @Volatile var exploratoryScan = false

    fun disarm() {
        autoArmed.value = false
        AgentEngine.reset()
    }
}

data class RedSignal(val x: Float, val y: Float, val signal: Float, val count: Int)
