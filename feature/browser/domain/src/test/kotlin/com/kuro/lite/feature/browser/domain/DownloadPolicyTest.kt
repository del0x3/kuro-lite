package com.kuro.lite.feature.browser.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPolicyTest {
    private val assetPolicy by lazy {
        val text = checkNotNull(
            javaClass.getResourceAsStream("/kuro/browser-blocked-domains.txt")
        ) { "Missing /kuro/browser-blocked-domains.txt resource" }
            .bufferedReader()
            .use { it.readText() }
        BrowserPolicy.fromLines(text)
    }

    @Test
    fun routesPdfUrlsAndMimeTypesToOpenPdf() {
        val pdfCases = listOf(
            Triple("https://example.com/docs/invoice.pdf", null, null),
            Triple("https://bank.ua/statement?id=42", null, "application/pdf"),
            Triple("https://bank.ua/statement?id=42", null, "Application/PDF; charset=utf-8"),
            Triple("https://portal.gov.ua/file?id=9", "attachment; filename=\"Договір.pdf\"", "application/octet-stream"),
            Triple("https://shop.ua/прайс 2026.pdf?download=1", null, null)
        )
        for ((url, disposition, mime) in pdfCases) {
            val decision = DownloadPolicy.evaluate(url, disposition, mime, assetPolicy)
            assertTrue("Expected OpenPdf for $url / $mime", decision is DownloadDecision.OpenPdf)
        }
        assertTrue(DownloadPolicy.isPdfUrl("https://shop.ua/прайс 2026.pdf?v=2"))
        assertFalse(DownloadPolicy.isPdfUrl("https://shop.ua/file.docx"))
    }

    @Test
    fun allowsSafeDocumentsImagesArchivesAndTickets() {
        val doc = DownloadPolicy.evaluate(
            url = "https://company.ua/files/export?id=10",
            contentDisposition = "attachment; filename*=UTF-8''%D0%97%D0%B2%D1%96%D1%82_2026.xlsx",
            mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            browserPolicy = assetPolicy
        )
        assertTrue(doc is DownloadDecision.DownloadFile)
        assertEquals("Звіт_2026.xlsx", (doc as DownloadDecision.DownloadFile).fileName)

        val noExtWithMime = DownloadPolicy.evaluate(
            url = "https://tickets.ua/download?id=55",
            contentDisposition = null,
            mimeType = "text/calendar; charset=utf-8",
            browserPolicy = assetPolicy
        )
        assertTrue(noExtWithMime is DownloadDecision.DownloadFile)
        assertEquals("download.ics", (noExtWithMime as DownloadDecision.DownloadFile).fileName)

        val safeExts = listOf("report.docx", "photo.jpg", "backup.zip", "boarding.pkpass", "notes.txt")
        for (name in safeExts) {
            val d = DownloadPolicy.evaluate("https://example.com/$name", null, null, assetPolicy)
            assertTrue("Expected DownloadFile for $name", d is DownloadDecision.DownloadFile)
        }
    }

    @Test
    fun blocksApkAndExecutableInstallersEvenFromAllowedDomains() {
        val dangerousCases = listOf(
            Triple("https://example.com/browser-alt.apk", null, null),
            Triple("https://example.com/bundle.xapk?v=1", null, null),
            Triple("https://example.com/split.apkm", null, null),
            Triple("https://example.com/get", "attachment; filename=\"telegram.apk\"", "application/octet-stream"),
            Triple("https://example.com/get?id=1", null, "application/vnd.android.package-archive"),
            Triple("https://example.com/setup.exe", null, "application/x-msdownload"),
            Triple("https://example.com/install.sh", null, "application/x-sh"),
            Triple("https://example.com/app.aab", null, null)
        )
        for ((url, disp, mime) in dangerousCases) {
            val decision = DownloadPolicy.evaluate(url, disp, mime, assetPolicy)
            assertEquals(
                "Expected DANGEROUS_FILE block for $url",
                DownloadDecision.Blocked(DownloadBlockReason.DANGEROUS_FILE),
                decision
            )
        }
    }

    @Test
    fun blocksBlockedDomainsAndUnsupportedSchemes() {
        val blockedPdf = DownloadPolicy.evaluate(
            "https://pornhub.com/brochure.pdf",
            null,
            "application/pdf",
            assetPolicy
        )
        assertEquals(DownloadDecision.Blocked(DownloadBlockReason.POLICY_BLOCKED), blockedPdf)

        val blobUrl = DownloadPolicy.evaluate("blob:https://example.com/abc", null, "application/pdf", assetPolicy)
        assertEquals(DownloadDecision.Blocked(DownloadBlockReason.UNSUPPORTED_SCHEME), blobUrl)

        val blankUrl = DownloadPolicy.evaluate("  ", null, null, assetPolicy)
        assertEquals(DownloadDecision.Blocked(DownloadBlockReason.UNSUPPORTED_SCHEME), blankUrl)
    }

    @Test
    fun sanitizesPathTraversalAndInvalidCharactersInFileNames() {
        assertEquals("secret.pdf", DownloadPolicy.sanitizeFileName("../../etc/passwd/../../secret.pdf"))
        assertEquals("clean.docx", DownloadPolicy.sanitizeFileName("C:\\temp\\..\\clean:?.docx"))
        assertEquals("download.zip", DownloadPolicy.sanitizeFileName("...", "zip"))
    }
}
