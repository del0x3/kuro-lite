package com.kuro.lite.feature.ritual.domain

interface RitualRepository {
    var morningHour: Int
    var morningMinute: Int
    var eveningHour: Int
    var eveningMinute: Int
    var pasteBarcode: String?
    var shampooBarcode: String?
    var activeAlarmSlot: String?
    var morningCompletedDate: String?
    var eveningCompletedDate: String?
    fun completedDateForSlot(slot: String): String?
    fun markCompletedForDate(slot: String, date: String)
    fun isCompletedForDate(slot: String, date: String): Boolean
    fun maskedPasteBarcode(): String?
    fun maskedShampooBarcode(): String?
    fun hasDoubleMorningScan(): Boolean
    fun requiredBarcodesForSlot(slot: String): List<BarcodeRequirement>
}
