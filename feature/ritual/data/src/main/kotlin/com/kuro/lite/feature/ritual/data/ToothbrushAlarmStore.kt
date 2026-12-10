package com.kuro.lite.feature.ritual.data

import android.content.Context
import android.content.SharedPreferences
import com.kuro.lite.feature.ritual.domain.BarcodeRequirement
import com.kuro.lite.feature.ritual.domain.RitualPolicy
import com.kuro.lite.feature.ritual.domain.RitualRepository
import com.kuro.lite.feature.ritual.domain.RitualSlots

/**
 * Persists morning/evening routine alarm schedules, paste + shampoo barcode anchors, and active ring state.
 */
class ToothbrushAlarmStore internal constructor(
    private val preferences: SharedPreferences
) : RitualRepository {
    constructor(context: Context) : this(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    )

    var morningEnabled: Boolean
        get() = true
        set(value) { preferences.edit().putBoolean(KEY_MORNING_ENABLED, value).apply() }

    override var morningHour: Int
        get() = preferences.getInt(KEY_MORNING_HOUR, RitualSlots.DEFAULT_MORNING_HOUR)
        set(value) { preferences.edit().putInt(KEY_MORNING_HOUR, value.coerceIn(0, 23)).apply() }

    override var morningMinute: Int
        get() = preferences.getInt(KEY_MORNING_MINUTE, RitualSlots.DEFAULT_MORNING_MINUTE)
        set(value) { preferences.edit().putInt(KEY_MORNING_MINUTE, value.coerceIn(0, 59)).apply() }

    var eveningEnabled: Boolean
        get() = true
        set(value) { preferences.edit().putBoolean(KEY_EVENING_ENABLED, value).apply() }

    override var eveningHour: Int
        get() = preferences.getInt(KEY_EVENING_HOUR, RitualSlots.DEFAULT_EVENING_HOUR)
        set(value) { preferences.edit().putInt(KEY_EVENING_HOUR, value.coerceIn(0, 23)).apply() }

    override var eveningMinute: Int
        get() = preferences.getInt(KEY_EVENING_MINUTE, RitualSlots.DEFAULT_EVENING_MINUTE)
        set(value) { preferences.edit().putInt(KEY_EVENING_MINUTE, value.coerceIn(0, 59)).apply() }

    override var pasteBarcode: String?
        get() = readNormalized(KEY_EVENING_BARCODE_VALUE) ?: readNormalized(KEY_BARCODE_VALUE)
        set(value) {
            writeNormalized(KEY_EVENING_BARCODE_VALUE, value)
            writeNormalized(KEY_BARCODE_VALUE, value)
        }

    override var shampooBarcode: String?
        get() = readNormalized(KEY_MORNING_BARCODE_VALUE)
        set(value) {
            writeNormalized(KEY_MORNING_BARCODE_VALUE, value)
        }

    override var activeAlarmSlot: String?
        get() = preferences.getString(KEY_ACTIVE_SLOT, null)
        set(value) {
            preferences.edit().apply {
                if (value == null) remove(KEY_ACTIVE_SLOT) else putString(KEY_ACTIVE_SLOT, value)
            }.commit()
        }

    override var morningCompletedDate: String?
        get() = readNormalized(KEY_MORNING_COMPLETED_DATE)
        set(value) {
            writeNormalized(KEY_MORNING_COMPLETED_DATE, value)
        }

    override var eveningCompletedDate: String?
        get() = readNormalized(KEY_EVENING_COMPLETED_DATE)
        set(value) {
            writeNormalized(KEY_EVENING_COMPLETED_DATE, value)
        }

    override fun completedDateForSlot(slot: String): String? = when (slot) {
        RitualSlots.SLOT_MORNING -> morningCompletedDate
        RitualSlots.SLOT_EVENING -> eveningCompletedDate
        else -> null
    }

    override fun markCompletedForDate(slot: String, date: String) {
        when (slot) {
            RitualSlots.SLOT_MORNING -> morningCompletedDate = date
            RitualSlots.SLOT_EVENING -> eveningCompletedDate = date
        }
    }

    override fun isCompletedForDate(slot: String, date: String): Boolean =
        completedDateForSlot(slot) == date

    override fun maskedPasteBarcode(): String? = RitualPolicy.formatMasked(pasteBarcode)

    override fun maskedShampooBarcode(): String? = RitualPolicy.formatMasked(shampooBarcode)

    override fun hasDoubleMorningScan(): Boolean =
        RitualPolicy.hasDoubleMorningScan(pasteBarcode, shampooBarcode)

    override fun requiredBarcodesForSlot(slot: String): List<BarcodeRequirement> =
        RitualPolicy.requiredBarcodesForSlot(slot, pasteBarcode, shampooBarcode)

    private fun readNormalized(key: String): String? =
        preferences.getString(key, null)?.trim()?.takeIf { it.isNotEmpty() }

    private fun writeNormalized(key: String, value: String?) {
        val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
        preferences.edit().apply {
            if (normalized == null) remove(key) else putString(key, normalized)
        }.commit()
    }

    companion object {
        private const val PREFERENCES_NAME = "toothbrush_alarm"
        private const val KEY_MORNING_ENABLED = "morning_enabled"
        private const val KEY_MORNING_HOUR = "morning_hour"
        private const val KEY_MORNING_MINUTE = "morning_minute"
        private const val KEY_EVENING_ENABLED = "evening_enabled"
        private const val KEY_EVENING_HOUR = "evening_hour"
        private const val KEY_EVENING_MINUTE = "evening_minute"
        private const val KEY_BARCODE_VALUE = "barcode_value"
        private const val KEY_MORNING_BARCODE_VALUE = "morning_barcode_value"
        private const val KEY_EVENING_BARCODE_VALUE = "evening_barcode_value"
        private const val KEY_ACTIVE_SLOT = "active_alarm_slot"
        private const val KEY_MORNING_COMPLETED_DATE = "morning_completed_date"
        private const val KEY_EVENING_COMPLETED_DATE = "evening_completed_date"
    }
}
