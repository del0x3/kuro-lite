package com.kuro.lite.feature.guard.data

import android.content.SharedPreferences
import com.kuro.lite.feature.guard.domain.RemovalDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemovalCooldownStoreTest {

    @Test
    fun enforces24HourCooldownAnd48HourExpiration() {
        var now = 1_000_000_000L
        val prefs = InMemorySharedPreferences()
        val store = RemovalCooldownStore(prefs) { now }

        assertNull(store.statusRemainingMs())

        val first = store.handleRemovalRequest()
        assertTrue(first is RemovalDecision.Requested)
        assertEquals(now + RemovalCooldownStore.COOLDOWN_MS, (first as RemovalDecision.Requested).unlockAtMs)

        now += 2L * 60L * 60L * 1000L
        val retry = store.handleRemovalRequest()
        assertTrue(retry is RemovalDecision.Waiting)
        assertEquals(22L * 60L * 60L * 1000L, (retry as RemovalDecision.Waiting).remainingMs)
        assertEquals(22L * 60L * 60L * 1000L, store.statusRemainingMs())

        now += 22L * 60L * 60L * 1000L
        assertEquals(0L, store.statusRemainingMs())
        val approved = store.handleRemovalRequest()
        assertEquals(RemovalDecision.Approved, approved)
        assertNull(store.statusRemainingMs())

        val secondReq = store.handleRemovalRequest()
        assertTrue(secondReq is RemovalDecision.Requested)
        now += RemovalCooldownStore.WINDOW_MS + 1_000L
        assertNull(store.statusRemainingMs())
        val afterExpiry = store.handleRemovalRequest()
        assertTrue(afterExpiry is RemovalDecision.Requested)
    }

    @Test
    fun cancelRequestClearsPendingCooldown() {
        var now = 5_000_000_000L
        val store = RemovalCooldownStore(InMemorySharedPreferences()) { now }

        store.handleRemovalRequest()
        assertEquals(RemovalCooldownStore.COOLDOWN_MS, store.statusRemainingMs())

        store.cancelRequest()
        assertNull(store.statusRemainingMs())

        val next = store.handleRemovalRequest()
        assertTrue(next is RemovalDecision.Requested)

        now -= 60_000L
        assertNull(store.statusRemainingMs())
        val afterRollback = store.handleRemovalRequest()
        assertTrue(afterRollback is RemovalDecision.Requested)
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
