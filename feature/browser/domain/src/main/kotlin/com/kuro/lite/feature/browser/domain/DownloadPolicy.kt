package com.kuro.lite.feature.browser.domain

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

enum class DownloadBlockReason {
    POLICY_BLOCKED,
    DANGEROUS_FILE,
    UNSUPPORTED_SCHEME
}

sealed class DownloadDecision {
    data class OpenPdf(val url: String) : DownloadDecision()
    data class DownloadFile(val url: String, val fileName: String, val mimeType: String?) : DownloadDecision()
    data class Blocked(val reason: DownloadBlockReason) : DownloadDecision()
}

/**
 * Pure policy deciding how WebView download requests are routed, named, and protected from APK sideloading.
 */
object DownloadPolicy {
    private val filenameStarRegex = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')?([^;]+)""")
    private val filenameRegex = Regex("""filename\s*=\s*"?([^";]+)"?""")

    private val BLOCKED_EXTENSIONS = setOf(
        "apk", "xapk", "apkm", "apks", "aab", "dex", "so",
        "exe", "msi", "bat", "cmd", "sh", "jar", "dmg", "deb", "rpm"
    )

    private val BLOCKED_MIME_TYPES = setOf(
        "application/vnd.android.package-archive",
        "application/x-msdownload",
        "application/x-msi",
        "application/x-sh",
        "application/x-shellscript",
        "application/x-executable",
        "application/java-archive",
        "application/x-debian-package"
    )

    private val MIME_EXTENSIONS = mapOf(
        "application/pdf" to "pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "text/csv" to "csv",
        "text/plain" to "txt",
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/webp" to "webp",
        "application/zip" to "zip",
        "text/calendar" to "ics",
        "application/vnd.apple.pkpass" to "pkpass"
    )

    fun evaluate(
        url: String?,
        contentDisposition: String?,
        mimeType: String?,
        browserPolicy: BrowserPolicy
    ): DownloadDecision {
        val rawUrl = url?.trim().orEmpty()
        if (rawUrl.isEmpty()) return DownloadDecision.Blocked(DownloadBlockReason.UNSUPPORTED_SCHEME)

        val uri = UrlNormalizer.parseUriLenient(rawUrl)
            ?: return DownloadDecision.Blocked(DownloadBlockReason.UNSUPPORTED_SCHEME)
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            return DownloadDecision.Blocked(DownloadBlockReason.UNSUPPORTED_SCHEME)
        }

        if (!browserPolicy.allows(rawUrl)) {
            return DownloadDecision.Blocked(DownloadBlockReason.POLICY_BLOCKED)
        }

        val baseMime = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }

        val fileName = extractFileName(rawUrl, contentDisposition, baseMime)
        val nameExt = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val pathExt = uri.path.orEmpty()
            .substringAfterLast('/', "")
            .substringAfterLast('.', "")
            .lowercase(Locale.ROOT)

        if (
            baseMime in BLOCKED_MIME_TYPES ||
            nameExt in BLOCKED_EXTENSIONS ||
            pathExt in BLOCKED_EXTENSIONS
        ) {
            return DownloadDecision.Blocked(DownloadBlockReason.DANGEROUS_FILE)
        }

        if (
            baseMime == "application/pdf" ||
            fileName.endsWith(".pdf", ignoreCase = true) ||
            isPdfUrl(rawUrl)
        ) {
            return DownloadDecision.OpenPdf(rawUrl)
        }

        return DownloadDecision.DownloadFile(
            url = rawUrl,
            fileName = fileName,
            mimeType = baseMime
        )
    }

    fun isPdfUrl(rawUrl: String): Boolean =
        UrlNormalizer.parseUriLenient(rawUrl)?.path?.endsWith(".pdf", ignoreCase = true) == true

    fun extractFileName(url: String, contentDisposition: String?, mimeType: String?): String {
        val fallbackExt = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
            ?.let { MIME_EXTENSIONS[it] }

        val disposition = contentDisposition.orEmpty()
        val starMatch = filenameStarRegex.find(disposition)?.groupValues?.getOrNull(1)?.trim()
        if (!starMatch.isNullOrBlank()) {
            val decoded = try {
                URLDecoder.decode(starMatch, StandardCharsets.UTF_8.name())
            } catch (_: Exception) {
                starMatch
            }
            return sanitizeFileName(decoded, fallbackExt)
        }

        val plainMatch = filenameRegex.find(disposition)?.groupValues?.getOrNull(1)?.trim()
        if (!plainMatch.isNullOrBlank()) {
            return sanitizeFileName(plainMatch, fallbackExt)
        }

        val rawSegment = UrlNormalizer.parseUriLenient(url)
            ?.path
            ?.trimEnd('/')
            ?.substringAfterLast('/', "")
            ?.takeIf { it.isNotBlank() }

        val decodedSegment = rawSegment?.let { seg ->
            try {
                URLDecoder.decode(seg, StandardCharsets.UTF_8.name())
            } catch (_: Exception) {
                seg
            }
        }

        return sanitizeFileName(decodedSegment.orEmpty(), fallbackExt)
    }

    fun sanitizeFileName(rawName: String, fallbackExt: String? = null): String {
        var name = rawName
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("\"", "")
            .replace("'", "")
            .replace("..", "")
            .filter { ch -> ch.code >= 0x20 && ch != '<' && ch != '>' && ch != ':' && ch != '|' && ch != '?' && ch != '*' }
            .trim()
            .trimStart('.')

        if (name.isEmpty()) {
            name = "download"
        }

        if (!name.contains('.') && !fallbackExt.isNullOrBlank()) {
            name = "$name.$fallbackExt"
        }

        return name.take(120)
    }
}
