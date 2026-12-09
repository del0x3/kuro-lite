package com.kuro.lite.feature.browser.data

import com.kuro.lite.feature.browser.domain.BrowserPolicy
import com.kuro.lite.feature.browser.domain.RedirectPolicy
import com.kuro.lite.feature.browser.domain.UrlNormalizer
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pure Kotlin HTTP PDF downloader that enforces BrowserPolicy across every redirect hop,
 * forwards cookies, validates `%PDF-` headers, and limits size.
 */
object PdfDownloader {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val HEADER_SCAN_LIMIT_BYTES = 1024
    private val PDF_MAGIC = "%PDF-".toByteArray(Charsets.US_ASCII)

    fun download(
        rawUrl: String,
        policy: BrowserPolicy,
        cacheDir: File,
        userAgent: String,
        cookieProvider: (String) -> String? = { null },
        cookieSaver: (String, String) -> Unit = { _, _ -> },
        maxRedirects: Int = 5,
        maxBytes: Long = 50L * 1024L * 1024L
    ): File {
        var url = UrlNormalizer.parseUriLenient(rawUrl)?.toString() ?: rawUrl.trim()

        repeat(maxRedirects + 1) { hop ->
            if (!policy.allows(url)) {
                throw SecurityException("Blocked URL: $url")
            }

            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", userAgent)
                val cookies = cookieProvider(url)
                if (!cookies.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
            }

            try {
                val responseCode = connection.responseCode
                saveResponseCookies(url, connection, cookieSaver)

                when (responseCode) {
                    in 300..399 -> {
                        if (hop >= maxRedirects) {
                            throw IOException("Too many redirects")
                        }
                        val location = connection.getHeaderField("Location")
                            ?: throw IOException("Missing Location header")
                        url = RedirectPolicy.resolve(url, location)
                    }

                    in 200..299 -> {
                        return saveValidatedPdf(connection, cacheDir, maxBytes)
                    }

                    else -> {
                        throw IOException("HTTP $responseCode while downloading PDF")
                    }
                }
            } finally {
                connection.disconnect()
            }
        }

        throw IOException("Too many redirects")
    }

    private fun saveResponseCookies(
        url: String,
        connection: HttpURLConnection,
        cookieSaver: (String, String) -> Unit
    ) {
        for ((headerName, values) in connection.headerFields) {
            if (headerName.equals("Set-Cookie", ignoreCase = true)) {
                values?.forEach { cookie ->
                    if (!cookie.isNullOrBlank()) {
                        cookieSaver(url, cookie)
                    }
                }
            }
        }
    }

    private fun saveValidatedPdf(
        connection: HttpURLConnection,
        cacheDir: File,
        maxBytes: Long
    ): File {
        cacheDir.mkdirs()
        val tempFile = File.createTempFile("kuro-", ".pdf", cacheDir)
        var totalBytes = 0L
        val headBuffer = ByteArray(HEADER_SCAN_LIMIT_BYTES)
        var headLen = 0

        try {
            connection.inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    val chunk = ByteArray(8192)
                    while (true) {
                        val read = input.read(chunk)
                        if (read == -1) break
                        totalBytes += read
                        if (totalBytes > maxBytes) {
                            throw IOException("PDF exceeds maximum allowed size ($maxBytes bytes)")
                        }
                        if (headLen < headBuffer.size) {
                            val toCopy = minOf(read, headBuffer.size - headLen)
                            System.arraycopy(chunk, 0, headBuffer, headLen, toCopy)
                            headLen += toCopy
                        }
                        output.write(chunk, 0, read)
                    }
                }
            }

            if (!hasPdfSignature(headBuffer, headLen)) {
                throw IOException("Response is not a valid PDF document")
            }
            return tempFile
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    fun hasPdfSignature(bytes: ByteArray, length: Int): Boolean {
        if (length < PDF_MAGIC.size) return false
        var offset = 0
        if (
            length >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB &&
            (bytes[2].toInt() and 0xFF) == 0xBF
        ) {
            offset = 3
        }
        while (offset < length) {
            val b = bytes[offset].toInt() and 0xFF
            if (b == ' '.code || b == '\t'.code || b == '\r'.code || b == '\n'.code) {
                offset++
            } else {
                break
            }
        }
        if (offset + PDF_MAGIC.size > length) return false
        for (i in PDF_MAGIC.indices) {
            if (bytes[offset + i] != PDF_MAGIC[i]) return false
        }
        return true
    }
}
