package com.kuro.lite.feature.guard.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object GuardRuntimeState {
    private val _isAccessibilityRunning = MutableStateFlow(false)
    val isAccessibilityRunning = _isAccessibilityRunning.asStateFlow()

    fun setAccessibilityRunning(running: Boolean) {
        _isAccessibilityRunning.value = running
    }
}
