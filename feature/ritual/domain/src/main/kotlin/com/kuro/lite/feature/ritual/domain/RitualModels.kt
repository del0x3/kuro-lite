package com.kuro.lite.feature.ritual.domain

data class BarcodeRequirement(
    val id: String,
    val label: String,
    val value: String,
    val masked: String
)

object RitualSlots {
    const val DEFAULT_MORNING_HOUR = 8
    const val DEFAULT_MORNING_MINUTE = 30
    const val DEFAULT_EVENING_HOUR = 21
    const val DEFAULT_EVENING_MINUTE = 0

    const val SLOT_MORNING = "morning"
    const val SLOT_EVENING = "evening"
    const val SLOT_TEST = "test"

    const val TARGET_PASTE = "paste"
    const val TARGET_SHAMPOO = "shampoo"
}
