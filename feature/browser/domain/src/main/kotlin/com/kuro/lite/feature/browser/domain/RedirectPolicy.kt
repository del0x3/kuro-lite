package com.kuro.lite.feature.browser.domain

import java.net.URI
import java.nio.charset.StandardCharsets

/**
 * Lenient URL normalizer for real-world links containing raw Cyrillic, spaces, or unescaped query symbols.
 */
object UrlNormalizer {
    private val validSchemeRegex = Regex("^[A-Za-z][A-Za-z0-9+.-]*$")

    fun parseUriLenient(rawUrl: String?): URI? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        try {
            val direct = URI(trimmed)
            if (direct.scheme != null && direct.host != null) {
                return direct
            }
        } catch (_: Exception) {
        }

        val schemeIdx = trimmed.indexOf("://")
        if (schemeIdx <= 0) {
            return try {
                URI(trimmed)
            } catch (_: Exception) {
                null
            }
        }

        val scheme = trimmed.substring(0, schemeIdx)
        if (!validSchemeRegex.matches(scheme)) return null

        val afterScheme = trimmed.substring(schemeIdx + 3)
        val authEnd = afterScheme.indexOfAny(charArrayOf('/', '?', '#')).let {
            if (it == -1) afterScheme.length else it
        }
        val authority = afterScheme.substring(0, authEnd)
        if (authority.isEmpty() || authority.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) {
            return null
        }

        val rest = afterScheme.substring(authEnd)
        val encodedRest = encodeUnsafeUriChars(rest)
        return try {
            URI("$scheme://$authority$encodedRest")
        } catch (_: Exception) {
            null
        }
    }

    fun encodeUnsafeUriChars(input: String): String {
        if (input.isEmpty()) return input
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%') {
                if (i + 2 < input.length && isHexDigit(input[i + 1]) && isHexDigit(input[i + 2])) {
                    out.append(ch).append(input[i + 1]).append(input[i + 2])
                    i += 3
                } else {
                    out.append("%25")
                    i++
                }
                continue
            }
            if (isSafeUriChar(ch)) {
                out.append(ch)
                i++
            } else {
                val cp = input.codePointAt(i)
                val charCount = Character.charCount(cp)
                val bytes = input.substring(i, i + charCount).toByteArray(StandardCharsets.UTF_8)
                for (b in bytes) {
                    val unsigned = b.toInt() and 0xFF
                    out.append('%')
                    out.append(HEX_CHARS[unsigned ushr 4])
                    out.append(HEX_CHARS[unsigned and 0x0F])
                }
                i += charCount
            }
        }
        return out.toString()
    }

    private fun isHexDigit(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'

    private fun isSafeUriChar(ch: Char): Boolean =
        ch in 'A'..'Z' ||
            ch in 'a'..'z' ||
            ch in '0'..'9' ||
            ch in "-._~!$&'()*+,;=:@/?#"

    private const val HEX_CHARS = "0123456789ABCDEF"
}

object RedirectPolicy {
    fun resolve(currentUrl: String, location: String): String {
        val trimmedLocation = location.trim()
        require(trimmedLocation.isNotEmpty())
        val base = UrlNormalizer.parseUriLenient(currentUrl) ?: URI(currentUrl.trim())
        val resolved = try {
            base.resolve(trimmedLocation)
        } catch (_: IllegalArgumentException) {
            val normalizedTarget = if (trimmedLocation.contains("://")) {
                UrlNormalizer.parseUriLenient(trimmedLocation)?.toString()
                    ?: UrlNormalizer.encodeUnsafeUriChars(trimmedLocation)
            } else {
                UrlNormalizer.encodeUnsafeUriChars(trimmedLocation)
            }
            base.resolve(normalizedTarget)
        }
        return resolved.toString()
    }
}
