package com.kuro.lite.feature.ritual.data

import android.content.SharedPreferences
import com.kuro.lite.feature.ritual.domain.RitualSlots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToothbrushAlarmStoreTest {

    @Test
    fun migratesLegacyBarcodeAndEnforcesDoubleMorningScan() {
        val prefs = InMemorySharedPreferences()
        prefs.edit().putString("barcode_value", "6920354826177").commit()
        val store = ToothbrushAlarmStore(prefs)

        assertEquals("6920354826177", store.pasteBarcode)
        assertEquals("••••6177", store.maskedPasteBarcode())
        assertNull(store.shampooBarcode)
        assertNull(store.maskedShampooBarcode())
        assertFalse(store.hasDoubleMorningScan())
        assertEquals(1, store.requiredBarcodesForSlot(RitualSlots.SLOT_MORNING).size)
        assertEquals(1, store.requiredBarcodesForSlot(RitualSlots.SLOT_EVENING).size)

        store.shampooBarcode = "6920354826177"
        assertFalse(store.hasDoubleMorningScan())
        assertEquals(1, store.requiredBarcodesForSlot(RitualSlots.SLOT_MORNING).size)

        store.shampooBarcode = "5901234998877"
        assertTrue(store.hasDoubleMorningScan())
        assertEquals("••••8877", store.maskedShampooBarcode())

        val morningReqs = store.requiredBarcodesForSlot(RitualSlots.SLOT_MORNING)
        assertEquals(2, morningReqs.size)
        assertEquals(RitualSlots.TARGET_PASTE, morningReqs[0].id)
        assertEquals(RitualSlots.TARGET_SHAMPOO, morningReqs[1].id)

        val testReqs = store.requiredBarcodesForSlot(RitualSlots.SLOT_TEST)
        assertEquals(2, testReqs.size)

        val eveningReqs = store.requiredBarcodesForSlot(RitualSlots.SLOT_EVENING)
        assertEquals(1, eveningReqs.size)
        assertEquals(RitualSlots.TARGET_PASTE, eveningReqs[0].id)

        store.pasteBarcode = "  6920354826177  "
        assertEquals("6920354826177", store.pasteBarcode)
        store.shampooBarcode = "   "
        assertNull(store.shampooBarcode)
        assertFalse(store.hasDoubleMorningScan())
        assertTrue(store.morningEnabled)
        assertTrue(store.eveningEnabled)

        assertFalse(store.isCompletedForDate(RitualSlots.SLOT_MORNING, "2026-12-10"))
        store.markCompletedForDate(RitualSlots.SLOT_MORNING, "2026-12-10")
        assertTrue(store.isCompletedForDate(RitualSlots.SLOT_MORNING, "2026-12-10"))
        assertFalse(store.isCompletedForDate(RitualSlots.SLOT_EVENING, "2026-12-10"))
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST") ((data[key] as? MutableSet<String>) ?: defValues)
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                if (key != null) pending[key] = values?.toMutableSet()
            }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) removals.add(key) }
            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) data.clear()
                removals.forEach { data.remove(it) }
                pending.forEach { (k, v) ->
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }
    }
}
