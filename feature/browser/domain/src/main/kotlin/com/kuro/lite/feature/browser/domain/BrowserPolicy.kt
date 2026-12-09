package com.kuro.lite.feature.browser.domain

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

class BrowserPolicy(blockedDomains: Collection<String>) {
    private val blocked = blockedDomains.mapTo(HashSet()) { it.lowercase(Locale.ROOT).trimEnd('.') }

    fun allows(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = UrlNormalizer.parseUriLenient(rawUrl) ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return false
        if (uri.rawUserInfo != null) return false
        val rawHost = uri.host ?: return false
        val host = rawHost.lowercase(Locale.ROOT).trimEnd('.')

        if (isSearchHost(host, uri.rawPath)) return false
        if (isTranslateProxyHost(host)) return false
        if (isPublicRawIpHost(host)) return false
        if (isAdultTld(host)) return false
        if (containsAdultHostLabel(host)) return false
        if (containsAdultHostStem(host)) return false
        if (blocked.any { host == it || host.endsWith(".$it") }) return false
        if (containsAdultPathOrQuery(uri)) return false

        return true
    }

    private fun isSearchHost(host: String, rawPath: String?): Boolean {
        val base = host.removePrefix("www.").removePrefix("m.")
        if (googleSearchHost.matches(base)) {
            if (isAllowedGoogleUtilityPath(rawPath)) return false
            return true
        }
        return base in searchHosts
    }

    private fun isAllowedGoogleUtilityPath(rawPath: String?): Boolean {
        val normalized = rawPath.orEmpty().lowercase(Locale.ROOT)
        return normalized == "/recaptcha" ||
            normalized.startsWith("/recaptcha/") ||
            normalized == "/maps" ||
            normalized.startsWith("/maps/")
    }

    private fun isTranslateProxyHost(host: String): Boolean =
        host == "translate.google.com" ||
            host == "translate.goog" ||
            host.endsWith(".translate.goog")

    private fun isPublicRawIpHost(host: String): Boolean {
        if ((host.startsWith("[") && host.endsWith("]")) || host.contains(':')) {
            return host != "[::1]"
        }
        if (!rawIpv4Regex.matches(host)) return false
        return !isPrivateLanIpv4(host)
    }

    private fun isPrivateLanIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        return octets[0] == 10 ||
            octets[0] == 127 ||
            (octets[0] == 192 && octets[1] == 168) ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 100 && octets[1] in 64..127) ||
            (octets[0] == 169 && octets[1] == 254)
    }

    private fun isAdultTld(host: String): Boolean =
        adultTlds.any { host.endsWith(it) }

    private fun containsAdultHostLabel(host: String): Boolean =
        host.split('.').any { it in adultExactHostLabels }

    private fun containsAdultHostStem(host: String): Boolean =
        adultHostStems.any { host.contains(it) }

    private fun containsAdultPathOrQuery(uri: URI): Boolean {
        val parts = listOfNotNull(
            uri.rawPath?.takeIf { it.isNotEmpty() },
            uri.rawQuery?.takeIf { it.isNotEmpty() },
            uri.rawFragment?.takeIf { it.isNotEmpty() }
        )
        if (parts.isEmpty()) return false
        var decoded = parts.joinToString("?")
        repeat(2) {
            val next = try {
                URLDecoder.decode(decoded, StandardCharsets.UTF_8.name())
            } catch (_: Exception) {
                decoded
            }
            if (next == decoded) return@repeat
            decoded = next
        }
        return adultPathRegex.containsMatchIn(decoded.lowercase(Locale.ROOT))
    }

    companion object {
        private val googleSearchHost = Regex("google\\.[a-z]{2,3}(\\.[a-z]{2})?")
        private val rawIpv4Regex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
        private val adultPathRegex = Regex(
            "(?:^|[\\s/?.&#_=+-])(porn|porno|nsfw|hentai|rule34|onlyfans|fansly|xvideos|xnxx|xhamster|chaturbate|stripchat|redgifs|fapello|erome|brazzers|javhd|milf|bdsm|blowjob|handjob|cumshot|creampie|gangbang|threesome|camgirl|deepnude|nudify|undress|gonewild|celebnsfw|tiktoknsfw|realgirls|порно|хентай|нюдс|онлифанс)(?:$|[\\s/?.&#_=+-])"
        )

        private val adultTlds = setOf(
            ".xxx", ".porn", ".sex", ".adult", ".sexy", ".cam", ".webcam", ".dating", ".singles"
        )

        private val adultExactHostLabels = setOf("erome")

        private val adultHostStems = setOf(
            "porn", "xvideo", "xnxx", "xhamster", "redtube", "youporn", "spankbang", "eporner",
            "brazzer", "bangbros", "onlyfans", "fansly", "loyalfans", "fanvue", "chaturbate",
            "stripchat", "bongacams", "livejasmin", "camsoda", "myfreecams", "flirt4free",
            "streamate", "jerkmate", "hentai", "rule34", "gelbooru", "danbooru", "sankaku",
            "fapello", "coomer", "kemono", "simpcity", "bunkr", "redgifs", "scrolller",
            "javhd", "missav", "nhentai", "exhentai", "nsfw", "milf", "bdsm", "deepnude",
            "nudify", "undress", "camgirl", "camwhore", "sexvid", "sexcam", "erotik", "erotic",
            "escort", "prostitut", "thothub", "leakgirls", "dirtyship", "motherless", "daftsex",
            "porntrex", "hqporner", "sxyprn", "noodlemagazine", "boobpedia", "aznude", "mrskin",
            "literotica", "fetlife", "manyvids", "clips4sale", "spicychat", "crushon",
            "janitorai", "civitai", "iwara", "dlsite", "4chan", "8kun", "nitter", "redlib",
            "libreddit", "teddit", "croxyproxy", "blockaway", "proxysite", "4everproxy",
            "filterbypass"
        )

        private val searchHosts = setOf(
            "google.com", "bing.com", "duckduckgo.com", "search.brave.com", "yahoo.com",
            "search.yahoo.com", "yandex.ru", "yandex.com", "ya.ru", "startpage.com", "ecosia.org",
            "qwant.com", "swisscows.com", "mojeek.com", "baidu.com", "search.aol.com", "ask.com",
            "you.com", "perplexity.ai"
        )

        fun fromLines(text: String): BrowserPolicy = BrowserPolicy(
            text.lineSequence().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toList()
        )
    }
}
