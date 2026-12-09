package com.kuro.lite.feature.browser.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RedirectPolicyTest {
    @Test
    fun resolvesRelativeAndAbsoluteRedirects() {
        assertEquals(
            "https://example.com/doc.pdf",
            RedirectPolicy.resolve("https://example.com/page", "/doc.pdf")
        )
        assertEquals(
            "https://other.com/file.pdf",
            RedirectPolicy.resolve("https://example.com/page", "https://other.com/file.pdf")
        )
    }

    @Test
    fun resolvesCyrillicAndSpaceRedirectsAndPreservesPercentEscapes() {
        val resolved = RedirectPolicy.resolve(
            "https://shop.ua/категория/каталог?name=прайс лист",
            "/docs/прайс 2026.pdf"
        )
        assertEquals(
            "https://shop.ua/docs/%D0%BF%D1%80%D0%B0%D0%B9%D1%81%202026.pdf",
            resolved
        )

        val percentEncoded = UrlNormalizer.encodeUnsafeUriChars("/docs/%D0%BF%D1%80%D0%B0%D0%B9%D1%81 100%")
        assertEquals("/docs/%D0%BF%D1%80%D0%B0%D0%B9%D1%81%20100%25", percentEncoded)
        assertNull(UrlNormalizer.parseUriLenient("   "))
    }
}
