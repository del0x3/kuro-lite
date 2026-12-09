package com.kuro.lite.feature.guard.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstalledAppsSnapshotPolicyTest {
    @Test
    fun excludesBrowsersYoutubeFoodDeliveryNsfwGatewaysAndSecureFolderFromSnapshot() {
        val installed = setOf(
            "com.android.phone",
            "com.sec.android.app.launcher",
            "com.openai.chatgpt",
            "com.anthropic.claude",
            "ua.privatbank.ap24",
            "ua.gov.diia.app",
            "com.android.chrome",
            "org.mozilla.firefox",
            "org.torproject.torbrowser",
            "com.google.android.youtube",
            "com.google.android.apps.youtube.kids",
            "com.glovo",
            "com.bolt.deliveryclient",
            "com.wolt.android",
            "ua.silpo.app",
            "com.reddit.frontpage",
            "com.twitter.android",
            "com.instagram.android",
            "com.zhiliaoapp.musically",
            "ai.character.app",
            "com.samsung.knox.securefolder",
            "org.telegram.messenger",
            "com.kuro.lite"
        )
        val browsers = setOf("com.android.chrome", "org.mozilla.firefox")

        val base = InstalledAppsSnapshotPolicy.basePackages(installed, browsers, "com.kuro.lite")

        assertTrue(base.contains("com.android.phone"))
        assertTrue(base.contains("com.openai.chatgpt"))
        assertTrue(base.contains("com.anthropic.claude"))
        assertTrue(base.contains("ua.privatbank.ap24"))
        assertTrue(base.contains("ua.gov.diia.app"))
        assertTrue(base.contains("org.telegram.messenger"))
        assertTrue(base.contains("com.sec.android.app.launcher"))
        assertTrue(base.contains("com.kuro.lite"))

        assertFalse(base.contains("com.android.chrome"))
        assertFalse(base.contains("org.mozilla.firefox"))
        assertFalse(base.contains("org.torproject.torbrowser"))
        assertFalse(base.contains("com.google.android.youtube"))
        assertFalse(base.contains("com.google.android.apps.youtube.kids"))
        assertFalse(base.contains("com.glovo"))
        assertFalse(base.contains("com.bolt.deliveryclient"))
        assertFalse(base.contains("com.wolt.android"))
        assertFalse(base.contains("ua.silpo.app"))
        assertFalse(base.contains("com.reddit.frontpage"))
        assertFalse(base.contains("com.twitter.android"))
        assertFalse(base.contains("com.instagram.android"))
        assertFalse(base.contains("com.zhiliaoapp.musically"))
        assertFalse(base.contains("ai.character.app"))
        assertFalse(base.contains("com.samsung.knox.securefolder"))
    }
}
