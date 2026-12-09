package com.kuro.lite.feature.night.data

import android.content.SharedPreferences
import com.kuro.lite.feature.night.domain.DisplaySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KuroNightStoreTest {

    @Test
    fun savesSnapshotOnceDuringNightAndClearsOnRestore() {
        val store = KuroNightStore(InMemorySharedPreferences())
        assertFalse(store.isNightActive)
        assertNull(store.getSavedSnapshot())

        val daySnapshot = DisplaySnapshot(
            brightnessMode = 1,
            brightness = 164,
            daltonizerEnabled = 0,
            daltonizerMode = 0,
            extraDimEnabled = 0,
            extraDimLevel = 90
        )
        store.saveSnapshotIfAbsent(daySnapshot)
        store.isNightActive = true
        assertEquals(daySnapshot, store.getSavedSnapshot())

        // Re-saving while night is already active (e.g. after reboot) must NOT overwrite daytime snapshot
        val nightSnapshot = DisplaySnapshot(0, 1, 1, 0, 1, 80)
        store.saveSnapshotIfAbsent(nightSnapshot)
        assertEquals(daySnapshot, store.getSavedSnapshot())

        store.clearSession()
        assertFalse(store.isNightActive)
        assertNull(store.getSavedSnapshot())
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
