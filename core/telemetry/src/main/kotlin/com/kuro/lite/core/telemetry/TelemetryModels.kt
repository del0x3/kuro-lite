package com.kuro.lite.core.telemetry

const val TELEMETRY_SCHEMA_VERSION = 3

data class BlockedTargetStats(
    val count: Int,
    val lastReason: String,
    val times: List<String>,
    val episodes: Int = count
)

data class BlockedAttemptsDay(
    val date: String,
    val totalAttempts: Int = 0,
    val byHour: Map<String, Int> = emptyMap(),
    val byTarget: Map<String, BlockedTargetStats> = emptyMap(),
    val totalEpisodes: Int = totalAttempts,
    val episodesByHour: Map<String, Int> = byHour
)

data class TelemetryEventRecord(
    val ts: Long,
    val date: String,
    val time: String,
    val type: String,
    val detail: Map<String, String> = emptyMap(),
    val source: String = "l1",
    val tz: String = "",
    val schemaVersion: Int = TELEMETRY_SCHEMA_VERSION
)

data class TelemetrySessionRecord(
    val pkg: String,
    val startMs: Long,
    val endMs: Long,
    val durationSec: Long,
    val afterUnlock: Boolean,
    val duringEmergency: Boolean,
    val source: String = "l1",
    val fromPkg: String = "",
    val via: String = "unknown",
    val clicks: Int = 0,
    val scrolls: Int = 0,
    val longClicks: Int = 0,
    val textEdits: Int = 0,
    val schemaVersion: Int = TELEMETRY_SCHEMA_VERSION
)

data class BrowserVisitRecord(
    val host: String,
    val startMs: Long,
    val endMs: Long,
    val durationSec: Long,
    val isPdf: Boolean = false,
    val path: String = "/",
    val title: String = "",
    val referrerHost: String = "",
    val navType: String = "link",
    val fullUrl: String = "",
    val schemaVersion: Int = TELEMETRY_SCHEMA_VERSION
)

data class CollectorCoverageDay(
    val date: String,
    val activeMinutesByHour: Map<String, Set<Int>> = emptyMap(),
    val l1Heartbeats: Int = 0,
    val l2Reconciles: Int = 0,
    val l3Heartbeats: Int = 0,
    val l2RecoveredSessions: Int = 0,
    val reconcileMismatches: Int = 0,
    val downReasons: Map<String, Int> = emptyMap()
)

data class UsageSessionSpan(
    val pkg: String,
    val startMs: Long,
    val endMs: Long
)

data class MonthlyIndexDay(
    val date: String,
    val realActiveMin: Long,
    val totalSystemMin: Long,
    val unlocks: Int,
    val blockedEpisodes: Int,
    val circumventionScore: Int,
    val coveragePct: Int,
    val dataQualityScore: Int,
    val topApp: String,
    val ritualsDone: Int
)
