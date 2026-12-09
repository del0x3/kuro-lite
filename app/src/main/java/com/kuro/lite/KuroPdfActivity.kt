package com.kuro.lite

import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kuro.lite.core.designsystem.theme.KuroTheme
import com.kuro.lite.feature.browser.data.PdfDownloader
import com.kuro.lite.feature.browser.ui.PdfDocumentSession
import com.kuro.lite.feature.browser.ui.PdfViewerScreen

class KuroPdfActivity : ComponentActivity() {
    private lateinit var session: PdfDocumentSession
    private lateinit var userAgent: String

    private var pageIndex by mutableIntStateOf(0)
    private var pageCount by mutableIntStateOf(0)
    private var renderedBitmap by mutableStateOf<Bitmap?>(null)
    private var isLoading by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        session = PdfDocumentSession(cacheDir)
        session.cleanupStaleCache()

        userAgent = try {
            WebSettings.getDefaultUserAgent(this)
                .replace("; wv", "")
                .replace("Version/4.0 ", "")
        } catch (_: Exception) {
            "Mozilla/5.0"
        }

        setContent {
            KuroTheme {
                PdfViewerScreen(
                    pageIndex = pageIndex,
                    pageCount = pageCount,
                    renderedBitmap = renderedBitmap,
                    isLoading = isLoading,
                    onClose = { finish() },
                    onPreviousPage = { showPage(pageIndex - 1) },
                    onNextPage = { showPage(pageIndex + 1) }
                )
            }
        }

        val url = intent.dataString ?: return finish()
        val policy = (application as KuroLiteApplication).container.browserPolicy
        val cookieManager = CookieManager.getInstance()
        Thread {
            runCatching {
                PdfDownloader.download(
                    rawUrl = url,
                    policy = policy,
                    cacheDir = cacheDir,
                    userAgent = userAgent,
                    cookieProvider = { targetUrl -> cookieManager.getCookie(targetUrl) },
                    cookieSaver = { targetUrl, cookie -> cookieManager.setCookie(targetUrl, cookie) }
                )
            }
                .onSuccess { file ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed) {
                            file.delete()
                            return@runOnUiThread
                        }
                        runCatching {
                            val total = session.open(file)
                            pageCount = total
                            isLoading = false
                            showPage(0)
                        }.onFailure {
                            file.delete()
                            failAndClose()
                        }
                    }
                }
                .onFailure {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            failAndClose()
                        }
                    }
                }
        }.start()
    }

    private fun showPage(index: Int) {
        val bitmap = session.renderPage(index) ?: return
        pageIndex = index
        renderedBitmap = bitmap
    }

    private fun failAndClose() {
        Toast.makeText(this, "Не удалось открыть PDF", Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onDestroy() {
        if (::session.isInitialized) {
            session.close()
        }
        super.onDestroy()
    }
}
