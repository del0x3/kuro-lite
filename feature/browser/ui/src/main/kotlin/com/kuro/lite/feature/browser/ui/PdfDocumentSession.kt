package com.kuro.lite.feature.browser.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.kuro.lite.feature.browser.domain.PdfRenderSizing
import java.io.File

class PdfDocumentSession(private val cacheDir: File) {
    private var renderer: PdfRenderer? = null
    private var descriptor: ParcelFileDescriptor? = null
    private var tempPdfFile: File? = null

    fun cleanupStaleCache() {
        val cutoff = System.currentTimeMillis() - STALE_PDF_AGE_MS
        cacheDir.listFiles { file ->
            file.isFile && file.name.startsWith("kuro-") && file.name.endsWith(".pdf")
        }?.forEach { file ->
            if (file.lastModified() < cutoff) {
                file.delete()
            }
        }
    }

    fun open(file: File): Int {
        close()
        tempPdfFile = file
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        descriptor = pfd
        val pdf = PdfRenderer(pfd)
        if (pdf.pageCount <= 0) {
            pdf.close()
            error("Empty PDF")
        }
        renderer = pdf
        return pdf.pageCount
    }

    fun renderPage(index: Int): Bitmap? {
        val pdf = renderer ?: return null
        if (index !in 0 until pdf.pageCount) return null
        return pdf.openPage(index).use { source ->
            val (targetWidth, targetHeight) = PdfRenderSizing.computeTargetSize(
                source.width,
                source.height
            )
            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            source.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    }

    fun close() {
        try {
            renderer?.close()
        } catch (_: Exception) {
        }
        renderer = null
        try {
            descriptor?.close()
        } catch (_: Exception) {
        }
        descriptor = null
        tempPdfFile?.delete()
        tempPdfFile = null
    }

    companion object {
        private const val STALE_PDF_AGE_MS = 60L * 60L * 1000L
    }
}
