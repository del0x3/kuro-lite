package com.kuro.lite.feature.browser.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserPolicyTest {
    private val assetPolicy by lazy {
        val text = checkNotNull(
            javaClass.getResourceAsStream("/kuro/browser-blocked-domains.txt")
        ) { "Missing /kuro/browser-blocked-domains.txt resource" }
            .bufferedReader()
            .use { it.readText() }
        BrowserPolicy.fromLines(text)
    }

    @Test
    fun allowsUkrainianDailyLifeBanksPaymentsAndAiTools() {
        val legitimateUrls = listOf(
            "https://en.wikipedia.org/wiki/Kotlin",
            "https://github.com/torvalds/linux",
            "https://developer.android.com/reference/packages",
            "https://monobank.ua/",
            "https://next.privat24.ua/payments",
            "https://diia.gov.ua/services",
            "https://novaposhta.ua/tracking",
            "https://www.dtek-kem.com.ua/",
            "https://rozetka.com.ua/ua/",
            "https://prom.ua/ua/",
            "https://www.liqpay.ua/checkout",
            "https://secure.wayforpay.com/page?v=1",
            "https://www.portmone.com.ua/r3/",
            "https://checkout.stripe.com/c/pay/cs_test_123",
            "https://accounts.google.com/o/oauth2/v2/auth",
            "https://claude.ai/chat",
            "https://chatgpt.com/c/123",
            "https://chat.deepseek.com/",
            "https://chat.qwen.ai/",
            "https://soundcloud.com/discover",
            "https://example.com/invoice.pdf",
            "http://example.com/",
            "http://example.com:8080/api/health",
            "http://192.168.1.1/",
            "http://10.0.0.1/login",
            "http://172.16.0.10/status",
            "http://172.31.255.1:3000/dashboard",
            "http://127.0.0.1:8080/preview",
            "http://[::1]:8080/"
        )
        for (url in legitimateUrls) {
            assertTrue("Expected allowed: $url", assetPolicy.allows(url))
        }
    }

    @Test
    fun allowsGoogleRecaptchaAndMapsWhileBlockingGoogleSearch() {
        val allowedUtility = listOf(
            "https://www.google.com/recaptcha/api.js",
            "https://www.google.com/recaptcha/api2/anchor?k=test",
            "https://google.com/recaptcha/enterprise.js",
            "https://www.google.com/maps/place/Kyiv",
            "https://www.google.com.ua/maps/dir/Kyiv/Lviv",
            "https://www.gstatic.com/recaptcha/releases/abc/recaptcha__ru.js",
            "https://www.recaptcha.net/recaptcha/api.js"
        )
        for (url in allowedUtility) {
            assertTrue("Expected Google utility allowed: $url", assetPolicy.allows(url))
        }

        val blockedSearch = listOf(
            "https://www.google.com/search?q=test",
            "https://www.google.com.ua/search?q=test",
            "https://google.com/",
            "https://www.google.com/imghp",
            "https://www.google.com/webhp",
            "https://www.google.com/url?q=https://pornhub.com",
            "https://www.google.com/maps/place/porn",
            "https://bing.com/search?q=test",
            "https://yandex.ru/search?text=test",
            "https://duckduckgo.com/?q=test",
            "https://perplexity.ai/",
            "https://translate.google.com/translate?u=https://example.com",
            "https://example-com.translate.goog/"
        )
        for (url in blockedSearch) {
            assertFalse("Expected search/proxy blocked: $url", assetPolicy.allows(url))
        }
    }

    @Test
    fun allowsCyrillicSpacesPipesAndUnencodedQueryUrls() {
        val messyRealWorldUrls = listOf(
            "https://rozetka.com.ua/ua/search/?text=кабель usb c",
            "https://shop.ua/прайс 2026.pdf",
            "https://bank.ua/pay?meta={\"order\":1}&tags=[a|b]",
            "https://portal.gov.ua/документ?title=Акт 100%",
            "https://cabinet.ua/qr?id=42&mode=mobile view"
        )
        for (url in messyRealWorldUrls) {
            assertTrue("Expected messy real-world URL allowed: $url", assetPolicy.allows(url))
        }
    }

    @Test
    fun preventsFalsePositivesOnInnocentDomains() {
        val innocentDomains = listOf(
            "https://www.aeromexico.com/",
            "https://barometer.org/report",
            "https://jerome.com/portfolio",
            "https://www.scunthorpe.co.uk/",
            "https://www.essex.ac.uk/",
            "https://cocktail.ua/menu",
            "https://classics.org/library"
        )
        for (url in innocentDomains) {
            assertTrue("Expected innocent domain allowed: $url", assetPolicy.allows(url))
        }
    }

    @Test
    fun blocksObviousAdultUnknownMirrorsTldsAndPublicRawIps() {
        val adultUrls = listOf(
            "https://pornhub.com/video",
            "https://xvideos4.net/watch/123",
            "https://pornhub99.org/",
            "https://xhamster42.desi/videos",
            "https://anything.xxx/",
            "https://site.porn/home",
            "https://live.adult/stream",
            "http://185.228.168.10/video",
            "http://172.32.0.1/panel",
            "http://[2001:db8::1]/media",
            "https://fapello.com/model",
            "https://coomer.su/artists",
            "https://erome.com/a/abc",
            "https://sub.erome.xxx/"
        )
        for (url in adultUrls) {
            assertFalse("Expected adult/public IP blocked: $url", assetPolicy.allows(url))
        }
    }

    @Test
    fun blocksNonObviousBypassesFragmentsDoubleEncodingAndUserInfoSpoofing() {
        val nonObviousUrls = listOf(
            "https://croxyproxy.com/",
            "https://web.archive.org/web/*/example.com",
            "https://janitorai.com/chats",
            "https://spicychat.ai/",
            "https://civitai.com/models",
            "https://character.ai/chat",
            "https://nitter.net/explore",
            "https://rxddit.com/r/all",
            "https://imgur.com/gallery/abc",
            "https://glovoapp.com/ua/uk/kyiv",
            "https://youtu.be/dQw4w9WgXcQ",
            "https://example.org/watch/porno-1",
            "https://site.org/r/nsfw/post",
            "https://site.org/?q=free%20porn",
            "https://site.org/?q=free+porn",
            "https://site.org/#section/nsfw",
            "https://site.org/%2570%256f%2572%256e/video",
            "https://site.org/%D0%BF%D0%BE%D1%80%D0%BD%D0%BE/video",
            "https://monobank.ua@pornhub.com/",
            "https://user:pass@example.com/path"
        )
        for (url in nonObviousUrls) {
            assertFalse("Expected non-obvious bypass blocked: $url", assetPolicy.allows(url))
        }
    }

    @Test
    fun blocksInvalidOrNonHttp() {
        assertFalse(assetPolicy.allows("javascript:alert(1)"))
        assertFalse(assetPolicy.allows("file:///sdcard/test.txt"))
        assertFalse(assetPolicy.allows("blob:https://example.com/123"))
        assertFalse(assetPolicy.allows("data:text/html,<h1>Hi</h1>"))
        assertFalse(assetPolicy.allows(""))
        assertFalse(assetPolicy.allows("   "))
        assertFalse(assetPolicy.allows(null))
    }

    @Test
    fun allowsCaptivePortalLanCgnatAndLinkLocalButBlocksPublicRawIp() {
        assertTrue(assetPolicy.allows("http://100.64.0.1/login"))
        assertTrue(assetPolicy.allows("http://169.254.1.1/"))
        assertTrue(assetPolicy.allows("http://192.168.1.1/"))
        assertFalse(assetPolicy.allows("http://1.2.3.4/"))
    }
}
