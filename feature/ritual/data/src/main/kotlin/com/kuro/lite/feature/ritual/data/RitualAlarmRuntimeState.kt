package com.kuro.lite.feature.ritual.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object RitualAlarmRuntimeState {
    private val _isRinging = MutableStateFlow(false)
    val isRinging = _isRinging.asStateFlow()

    private val _activeSlot = MutableStateFlow<String?>(null)
    val activeSlot = _activeSlot.asStateFlow()

    fun markRinging(slot: String) {
        _isRinging.value = true
        _activeSlot.value = slot
    }

    fun markStopped() {
        _isRinging.value = false
        _activeSlot.value = null
    }
}
