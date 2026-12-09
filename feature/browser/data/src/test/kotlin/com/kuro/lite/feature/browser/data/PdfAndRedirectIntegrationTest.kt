package com.kuro.lite.feature.browser.data

import com.kuro.lite.feature.browser.domain.PdfRenderSizing
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files

class PdfAndRedirectIntegrationTest {
    private val assetPolicy by lazy { BrowserPolicyLoader.loadDefault() }

    @Test
    fun loaderLoadsBlockedDomainsFromClasspathResource() {
        assertFalse(assetPolicy.allows("https://pornhub.com/"))
        assertTrue(assetPolicy.allows("https://monobank.ua/"))
    }

    @Test
    fun followsMultiHopRedirectsPropagatesCookiesAndValidatesPdf() {
        val tempDir = Files.createTempDirectory("kuro-pdf-test").toFile()
        val observedCookies = mutableListOf<String?>()
        val savedCookies = mutableListOf<String>()

        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        try {
            server.createContext("/qr/start") { ex ->
                ex.responseHeaders.add("Set-Cookie", "sid=kuro42; Path=/")
                ex.responseHeaders.add("Location", "/step2")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            server.createContext("/step2") { ex ->
                observedCookies.add(ex.requestHeaders.getFirst("Cookie"))
                ex.responseHeaders.add("Location", "/docs/%D0%BF%D1%80%D0%B0%D0%B9%D1%81 2026.pdf")
                ex.sendResponseHeaders(307, -1)
                ex.close()
            }
            server.createContext("/docs/") { ex ->
                assertEquals("/docs/прайс 2026.pdf", ex.requestURI.path)
                observedCookies.add(ex.requestHeaders.getFirst("Cookie"))
                val payload = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%%EOF\n".toByteArray(Charsets.US_ASCII)
                ex.responseHeaders.add("Content-Type", "application/pdf")
                ex.sendResponseHeaders(200, payload.size.toLong())
                ex.responseBody.use { it.write(payload) }
            }
            server.start()

            val port = server.address.port
            val jar = mutableMapOf<String, String>()
            val result = PdfDownloader.download(
                rawUrl = "http://127.0.0.1:$port/qr/start",
                policy = assetPolicy,
                cacheDir = tempDir,
                userAgent = "KURO-Test/2.0",
                cookieProvider = { jar["cookie"] },
                cookieSaver = { _, cookie ->
                    savedCookies.add(cookie)
                    jar["cookie"] = cookie.substringBefore(';')
                }
            )

            assertTrue(result.exists())
            assertTrue(result.readText().startsWith("%PDF-1.4"))
            assertEquals(listOf("sid=kuro42; Path=/"), savedCookies)
            assertEquals(listOf("sid=kuro42", "sid=kuro42"), observedCookies)
        } finally {
            server.stop(0)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun blocksQrShortlinkRedirectingToAdultOrYoutubeDomain() {
        val tempDir = Files.createTempDirectory("kuro-pdf-block").toFile()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        try {
            server.createContext("/qr/adult") { ex ->
                ex.responseHeaders.add("Location", "https://pornhub.com/brochure.pdf")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            server.createContext("/qr/yt") { ex ->
                ex.responseHeaders.add("Location", "https://youtube.com/watch?v=123")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            server.start()
            val port = server.address.port

            var blockedAdult = false
            try {
                PdfDownloader.download("http://127.0.0.1:$port/qr/adult", assetPolicy, tempDir, "KURO-Test")
            } catch (_: SecurityException) {
                blockedAdult = true
            }
            assertTrue(blockedAdult)

            var blockedYt = false
            try {
                PdfDownloader.download("http://127.0.0.1:$port/qr/yt", assetPolicy, tempDir, "KURO-Test")
            } catch (_: SecurityException) {
                blockedYt = true
            }
            assertTrue(blockedYt)
            assertEquals(0, tempDir.listFiles()?.size ?: 0)
        } finally {
            server.stop(0)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun rejectsHtmlErrorPagesRedirectLoopsAndOversizedPdfsWithoutTempLeaks() {
        val tempDir = Files.createTempDirectory("kuro-pdf-err").toFile()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        try {
            server.createContext("/html.pdf") { ex ->
                val html = "<!DOCTYPE html><html><body>Please log in</body></html>".toByteArray()
                ex.responseHeaders.add("Content-Type", "text/html")
                ex.sendResponseHeaders(200, html.size.toLong())
                ex.responseBody.use { it.write(html) }
            }
            server.createContext("/loop") { ex ->
                ex.responseHeaders.add("Location", "/loop")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            server.createContext("/big.pdf") { ex ->
                val big = "%PDF-1.4\n".toByteArray() + ByteArray(2048) { 'A'.code.toByte() }
                ex.sendResponseHeaders(200, big.size.toLong())
                ex.responseBody.use { it.write(big) }
            }
            server.start()
            val port = server.address.port

            var threwHtml = false
            try {
                PdfDownloader.download("http://127.0.0.1:$port/html.pdf", assetPolicy, tempDir, "KURO-Test")
            } catch (_: IOException) {
                threwHtml = true
            }
            assertTrue(threwHtml)

            var threwLoop = false
            try {
                PdfDownloader.download("http://127.0.0.1:$port/loop", assetPolicy, tempDir, "KURO-Test")
            } catch (_: IOException) {
                threwLoop = true
            }
            assertTrue(threwLoop)

            var threwSize = false
            try {
                PdfDownloader.download(
                    rawUrl = "http://127.0.0.1:$port/big.pdf",
                    policy = assetPolicy,
                    cacheDir = tempDir,
                    userAgent = "KURO-Test",
                    maxBytes = 512L
                )
            } catch (_: IOException) {
                threwSize = true
            }
            assertTrue(threwSize)
            assertEquals("No leaked temp PDF files expected", 0, tempDir.listFiles()?.size ?: 0)
        } finally {
            server.stop(0)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun renderSizingCapsOversizedPagesWhileKeepingA4Crisp() {
        assertEquals(1190 to 1684, PdfRenderSizing.computeTargetSize(595, 842))
        assertEquals(1650 to 2200, PdfRenderSizing.computeTargetSize(3000, 4000))
        assertEquals(2200 to 550, PdfRenderSizing.computeTargetSize(4000, 1000))
        assertEquals(1 to 1, PdfRenderSizing.computeTargetSize(0, 100))
        assertEquals(1 to 1, PdfRenderSizing.computeTargetSize(-5, 10))
        assertFalse(PdfDownloader.hasPdfSignature("<html>".toByteArray(), 6))
        assertTrue(PdfDownloader.hasPdfSignature("\n  %PDF-1.7".toByteArray(), 10))
    }
}
