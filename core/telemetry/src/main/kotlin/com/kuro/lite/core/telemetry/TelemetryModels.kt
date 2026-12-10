package com.kuro.lite.core.telemetry

data class BlockedTargetStats(
    val count: Int,
    val lastReason: String,
    val times: List<String>
)

data class BlockedAttemptsDay(
    val date: String,
    val totalAttempts: Int = 0,
    val byHour: Map<String, Int> = emptyMap(),
    val byTarget: Map<String, BlockedTargetStats> = emptyMap()
)

data class TelemetryEventRecord(
    val ts: Long,
    val date: String,
    val time: String,
    val type: String,
    val detail: Map<String, String> = emptyMap()
)

data class TelemetrySessionRecord(
    val pkg: String,
    val startMs: Long,
    val endMs: Long,
    val durationSec: Long,
    val afterUnlock: Boolean,
    val duringEmergency: Boolean
)

data class BrowserVisitRecord(
    val host: String,
    val startMs: Long,
    val endMs: Long,
    val durationSec: Long,
    val isPdf: Boolean = false
)
