package com.kuro.lite

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kuro.lite.core.designsystem.theme.KuroTheme
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.core.telemetry.TelemetryAggregator
import com.kuro.lite.feature.browser.ui.BrowserScreen
import com.kuro.lite.feature.browser.ui.KuroBrowserCallbacks
import com.kuro.lite.feature.browser.ui.KuroWebViewController

class KuroLinkBrowserActivity : ComponentActivity() {
    private lateinit var controller: KuroWebViewController

    private var currentHost by mutableStateOf("KURO Browser")
    private var isBlockedBanner by mutableStateOf(false)
    private var loadProgress by mutableIntStateOf(0)
    private var canGoBack by mutableStateOf(false)
    private var canGoForward by mutableStateOf(false)

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        controller.onFileChooserResult(result.resultCode, result.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        val container = (application as KuroLiteApplication).container

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::controller.isInitialized && controller.webView.canGoBack()) {
                    controller.webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        controller = KuroWebViewController(
            activity = this,
            policy = container.browserPolicy,
            isAppAllowed = container::isAppAllowed,
            callbacks = object : KuroBrowserCallbacks {
                override fun onHostChanged(host: String, isBlocked: Boolean) {
                    currentHost = host
                    isBlockedBanner = isBlocked
                    if (isBlocked) {
                        KuroTelemetry.flushBrowserSession(this@KuroLinkBrowserActivity)
                    }
                }

                override fun onPageVisit(url: String, title: String?, referrerHost: String?, navType: String) {
                    KuroTelemetry.recordBrowserVisitTransition(
                        context = this@KuroLinkBrowserActivity,
                        rawUrl = url,
                        title = title.orEmpty(),
                        referrerHost = referrerHost.orEmpty(),
                        navType = navType
                    )
                }

                override fun onDownloadStarted(fileName: String, url: String, mimeType: String?) {
                    KuroTelemetry.recordBrowserDownloadStarted(this@KuroLinkBrowserActivity, fileName, url, mimeType)
                }

                override fun onExternalAppRedirect(targetPackage: String, scheme: String, isPaymentLike: Boolean) {
                    KuroTelemetry.recordBrowserExternalRedirect(
                        this@KuroLinkBrowserActivity,
                        targetPackage,
                        scheme,
                        isPaymentLike
                    )
                }

                override fun onProgressChanged(progress: Int) {
                    loadProgress = progress
                }

                override fun onNavStateChanged(canGoBack: Boolean, canGoForward: Boolean) {
                    this@KuroLinkBrowserActivity.canGoBack = canGoBack
                    this@KuroLinkBrowserActivity.canGoForward = canGoForward
                }

                override fun onOpenPdf(url: String) {
                    KuroTelemetry.logEvent(
                        this@KuroLinkBrowserActivity,
                        "browser_pdf_opened",
                        mapOf("host" to TelemetryAggregator.sanitizeHost(url))
                    )
                    startActivity(
                        Intent(this@KuroLinkBrowserActivity, KuroPdfActivity::class.java)
                            .setData(Uri.parse(url))
                    )
                }

                override fun onLaunchFileChooser(intent: Intent) {
                    fileChooserLauncher.launch(intent)
                }

                override fun onFinishActivity() {
                    finish()
                }

                override fun onUrlBlocked(rawUrl: String) {
                    KuroTelemetry.recordBrowserBlocked(this@KuroLinkBrowserActivity, rawUrl)
                }

                override fun onDangerousDownloadBlocked(fileName: String) {
                    KuroTelemetry.recordDownloadBlocked(
                        this@KuroLinkBrowserActivity,
                        fileName,
                        "DANGEROUS_FILE"
                    )
                }
            }
        )

        setContent {
            KuroTheme {
                BrowserScreen(
                    webView = controller.webView,
                    currentHost = currentHost,
                    isBlockedBanner = isBlockedBanner,
                    loadProgress = loadProgress,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    onBack = {
                        if (controller.webView.canGoBack()) {
                            controller.markNextNavType("back")
                            controller.webView.goBack()
                        }
                    },
                    onForward = {
                        if (controller.webView.canGoForward()) {
                            controller.markNextNavType("forward")
                            controller.webView.goForward()
                        }
                    },
                    onReload = {
                        controller.markNextNavType("reload")
                        controller.webView.reload()
                    },
                    onCopyUrl = { controller.copyCurrentUrl() }
                )
            }
        }

        controller.openIncoming(intent.dataString)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        controller.openIncoming(intent.dataString)
    }

    override fun onPause() {
        super.onPause()
        KuroTelemetry.flushBrowserSession(this)
        controller.flushCookies()
    }

    override fun onDestroy() {
        KuroTelemetry.flushBrowserSession(this)
        if (::controller.isInitialized) {
            controller.destroy()
        }
        super.onDestroy()
    }
}
