package com.kuro.lite.feature.guard.domain

sealed class RemovalDecision {
    data class Requested(val unlockAtMs: Long) : RemovalDecision()
    data class Waiting(val remainingMs: Long) : RemovalDecision()
    data object Approved : RemovalDecision()
}
