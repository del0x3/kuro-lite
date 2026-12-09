package com.kuro.lite.feature.browser.domain

import kotlin.math.roundToInt

/**
 * Computes safe bitmap dimensions for PdfRenderer to avoid OOM on oversized pages.
 */
object PdfRenderSizing {
    fun computeTargetSize(
        pageWidth: Int,
        pageHeight: Int,
        maxDimension: Int = 2200
    ): Pair<Int, Int> {
        if (pageWidth <= 0 || pageHeight <= 0 || maxDimension <= 0) {
            return 1 to 1
        }
        val desiredMax = maxOf(pageWidth.toLong(), pageHeight.toLong()) * 2L
        if (desiredMax <= maxDimension.toLong()) {
            return (pageWidth * 2) to (pageHeight * 2)
        }
        val scale = maxDimension.toDouble() / maxOf(pageWidth, pageHeight).toDouble()
        val targetWidth = (pageWidth * scale).roundToInt().coerceIn(1, maxDimension)
        val targetHeight = (pageHeight * scale).roundToInt().coerceIn(1, maxDimension)
        return targetWidth to targetHeight
    }
}
