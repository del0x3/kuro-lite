package com.kuro.lite.feature.night.domain

data class DisplaySnapshot(
    val brightnessMode: Int,
    val brightness: Int,
    val daltonizerEnabled: Int,
    val daltonizerMode: Int,
    val extraDimEnabled: Int,
    val extraDimLevel: Int
)

data class NightConfig(
    val startHour: Int = 21,
    val startMinute: Int = 0,
    val endHour: Int = 8,
    val endMinute: Int = 0,
    val nightBrightness: Int = 1,
    val nightExtraDimLevel: Int = 80
)
