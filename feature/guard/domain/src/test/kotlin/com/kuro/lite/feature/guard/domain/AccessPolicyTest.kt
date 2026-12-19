package com.kuro.lite.feature.guard.domain

import org.junit.Assert.assertTrue
import org.junit.Test

class AccessPolicyTest {
    private val allowedApps = setOf(
        "com.kuro.lite",
        "com.android.phone",
        "com.sec.android.app.launcher",
        "org.telegram.messenger",
        "com.openai.chatgpt",
        "com.anthropic.claude",
        "com.deepseek.chat"
    )

    @Test
    fun allowsPermittedAppsAndAiApps() {
        val phone = AccessPolicy.evaluate(AccessTarget.App("com.android.phone"), allowedApps)
        assertTrue(phone is AccessDecision.Allow)

        val chatGpt = AccessPolicy.evaluate(AccessTarget.App("com.openai.chatgpt"), allowedApps)
        assertTrue(chatGpt is AccessDecision.Allow)

        val claude = AccessPolicy.evaluate(AccessTarget.App("com.anthropic.claude"), allowedApps)
        assertTrue(claude is AccessDecision.Allow)
    }

    @Test
    fun deniesUnpermittedApps() {
        val decision = AccessPolicy.evaluate(AccessTarget.App("com.spotify.music"), allowedApps)
        assertTrue(decision is AccessDecision.Deny)
        val deny = decision as AccessDecision.Deny
        assertTrue(deny.reason == DenyReason.NOT_ALLOWLISTED)
    }

    @Test
    fun deniesFoodDeliveryAppsEvenIfSomehowInAllowedList() {
        val appsWithFood = allowedApps + "com.glovo" + "com.bolt.deliveryclient"
        val glovo = AccessPolicy.evaluate(AccessTarget.App("com.glovo"), appsWithFood)
        assertTrue(glovo is AccessDecision.Deny)
        assertTrue((glovo as AccessDecision.Deny).reason == DenyReason.MANDATORY_BLOCKED)

        val boltFood = AccessPolicy.evaluate(AccessTarget.App("com.bolt.deliveryclient"), appsWithFood)
        assertTrue(boltFood is AccessDecision.Deny)
        assertTrue((boltFood as AccessDecision.Deny).reason == DenyReason.MANDATORY_BLOCKED)
    }

    @Test
    fun deniesTelegramChannelsAndAllowsMessaging() {
        val messaging = AccessPolicy.evaluate(AccessTarget.Telegram(TelegramSurface.MESSAGING), allowedApps)
        assertTrue(messaging is AccessDecision.Allow)

        val broadcast = AccessPolicy.evaluate(AccessTarget.Telegram(TelegramSurface.BROADCAST), allowedApps)
        assertTrue(broadcast is AccessDecision.Deny)
        assertTrue((broadcast as AccessDecision.Deny).reason == DenyReason.TELEGRAM_CHANNEL_RESTRICTED)

        val discovery = AccessPolicy.evaluate(AccessTarget.Telegram(TelegramSurface.DISCOVERY), allowedApps)
        assertTrue(discovery is AccessDecision.Deny)
        assertTrue((discovery as AccessDecision.Deny).reason == DenyReason.TELEGRAM_CHANNEL_RESTRICTED)

        val webview = AccessPolicy.evaluate(AccessTarget.Telegram(TelegramSurface.WEBVIEW), allowedApps)
        assertTrue(webview is AccessDecision.Deny)
        assertTrue((webview as AccessDecision.Deny).reason == DenyReason.TELEGRAM_CHANNEL_RESTRICTED)
    }

    @Test
    fun deniesSelfProtectionTargets() {
        val screens = listOf(
            AccessTarget.AccessibilityServicesScreen,
            AccessTarget.KuroAccessibilityScreen,
            AccessTarget.AppManagementScreen,
            AccessTarget.KuroRemovalScreen
        )
        for (screen in screens) {
            val decision = AccessPolicy.evaluate(screen, allowedApps)
            assertTrue(decision is AccessDecision.Deny)
            assertTrue((decision as AccessDecision.Deny).reason == DenyReason.SELF_PROTECTION)
        }
    }

    @Test
    fun emergencyAllowsAppsAndTelegramWhileKeepingSelfProtectionLocked() {
        val unpermittedApp = AccessPolicy.evaluate(
            AccessTarget.App("com.spotify.music"),
            allowedApps,
            emergencyActive = true
        )
        assertTrue(unpermittedApp is AccessDecision.Allow)

        val youtubeInEmergency = AccessPolicy.evaluate(
            AccessTarget.App("com.google.android.youtube"),
            allowedApps,
            emergencyActive = true
        )
        assertTrue(youtubeInEmergency is AccessDecision.Allow)

        val nsfwAndBypassApps = listOf(
            "com.reddit.frontpage",
            "com.twitter.android",
            "com.instagram.android",
            "com.zhiliaoapp.musically",
            "ai.character.app",
            "com.tinder",
            "org.torproject.torbrowser",
            "com.android.chrome",
            "com.samsung.knox.securefolder"
        )
        for (pkg in nsfwAndBypassApps) {
            val decision = AccessPolicy.evaluate(
                AccessTarget.App(pkg),
                allowedApps + pkg,
                emergencyActive = true
            )
            assertTrue("Expected MANDATORY_BLOCKED for $pkg in Emergency", decision is AccessDecision.Deny)
            assertTrue((decision as AccessDecision.Deny).reason == DenyReason.MANDATORY_BLOCKED)
        }

        val telegramBroadcast = AccessPolicy.evaluate(
            AccessTarget.Telegram(TelegramSurface.BROADCAST),
            allowedApps,
            emergencyActive = true
        )
        assertTrue(telegramBroadcast is AccessDecision.Allow)

        val foodInEmergency = AccessPolicy.evaluate(
            AccessTarget.App("com.glovo"),
            allowedApps,
            emergencyActive = true
        )
        assertTrue(foodInEmergency is AccessDecision.Allow)

        val uncertainSearch = AccessPolicy.evaluate(
            AccessTarget.Telegram(TelegramSurface.UNCERTAIN_SEARCH),
            allowedApps,
            emergencyActive = false
        )
        assertTrue(uncertainSearch is AccessDecision.Deny)
        assertTrue((uncertainSearch as AccessDecision.Deny).reason == DenyReason.TELEGRAM_CHANNEL_RESTRICTED)

        val telegramNotAllowlisted = AccessPolicy.evaluate(
            AccessTarget.Telegram(TelegramSurface.MESSAGING),
            allowedApps - TelegramUiClassifier.PACKAGE,
            emergencyActive = false
        )
        assertTrue(telegramNotAllowlisted is AccessDecision.Deny)
        assertTrue((telegramNotAllowlisted as AccessDecision.Deny).reason == DenyReason.NOT_ALLOWLISTED)

        val selfProtectionScreens = listOf(
            AccessTarget.AccessibilityServicesScreen,
            AccessTarget.KuroAccessibilityScreen,
            AccessTarget.AppManagementScreen,
            AccessTarget.KuroRemovalScreen
        )
        for (screen in selfProtectionScreens) {
            val decision = AccessPolicy.evaluate(screen, allowedApps, emergencyActive = true)
            assertTrue(decision is AccessDecision.Deny)
            assertTrue((decision as AccessDecision.Deny).reason == DenyReason.SELF_PROTECTION)
        }
    }

    @Test
    fun resolverLocksPrivateDnsDefaultAppsAndSecureFolderSettings() {
        val resolver = AccessTargetResolver()
        val sensitiveScreens = listOf(
            AccessTargetFacts("com.android.settings", "com.samsung.android.settings.PrivateDnsSettingsActivity"),
            AccessTargetFacts("com.android.settings", "com.android.settings.SubSettings", visibleTexts = setOf("Private DNS", "adult-filter-dns.cleanbrowsing.org")),
            AccessTargetFacts("com.android.settings", "com.android.settings.SubSettings", visibleTexts = setOf("Приложения по умолчанию", "Приложение браузера")),
            AccessTargetFacts("com.android.settings", "com.samsung.android.settings.knox.SecureFolderSettings", visibleTexts = setOf("Защищенная папка"))
        )
        for (facts in sensitiveScreens) {
            val target = resolver.resolve(facts)
            assertTrue("Expected AppManagementScreen for $facts", target == AccessTarget.AppManagementScreen)
            val decision = AccessPolicy.evaluate(target!!, allowedApps, emergencyActive = true)
            assertTrue((decision as AccessDecision.Deny).reason == DenyReason.SELF_PROTECTION)
        }
    }

    @Test
    fun deniesShadowFightShadesEvenIfPreviouslyInAllowlist() {
        val pkg = "com.nekki.shadowfight.shades"
        val decision = AccessPolicy.evaluate(AccessTarget.App(pkg), allowedApps + pkg, emergencyActive = false)
        assertTrue(decision is AccessDecision.Deny)
        assertTrue((decision as AccessDecision.Deny).reason == DenyReason.MANDATORY_BLOCKED)
    }

    @Test
    fun allowsShadowFight4ArenaWhenInAllowlist() {
        val pkg = "com.nekki.shadowfightarena"
        val decision = AccessPolicy.evaluate(AccessTarget.App(pkg), allowedApps + pkg, emergencyActive = false)
        assertTrue(decision is AccessDecision.Allow)
    }
}
