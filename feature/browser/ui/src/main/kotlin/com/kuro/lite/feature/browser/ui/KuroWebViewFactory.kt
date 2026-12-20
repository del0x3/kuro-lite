package com.kuro.lite.feature.browser.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.Message
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Toast
import com.kuro.lite.feature.browser.domain.BrowserPolicy
import com.kuro.lite.feature.browser.domain.DownloadBlockReason
import com.kuro.lite.feature.browser.domain.DownloadDecision
import com.kuro.lite.feature.browser.domain.DownloadPolicy
import com.kuro.lite.feature.browser.domain.UrlNormalizer
import java.io.ByteArrayInputStream

interface KuroBrowserCallbacks {
    fun onHostChanged(host: String, isBlocked: Boolean)
    fun onProgressChanged(progress: Int)
    fun onNavStateChanged(canGoBack: Boolean, canGoForward: Boolean)
    fun onOpenPdf(url: String)
    fun onLaunchFileChooser(intent: Intent)
    fun onFinishActivity()
    fun onUrlBlocked(rawUrl: String) {}
    fun onDangerousDownloadBlocked(fileName: String) {}
    fun onPageVisit(url: String, title: String?, referrerHost: String?, navType: String) {}
    fun onDownloadStarted(fileName: String, url: String, mimeType: String?) {}
    fun onExternalAppRedirect(targetPackage: String, scheme: String, isPaymentLike: Boolean) {}
}

class KuroWebViewController(
    private val activity: Activity,
    private val policy: BrowserPolicy,
    private val isAppAllowed: (String) -> Boolean,
    private val callbacks: KuroBrowserCallbacks
) {
    private var pendingFilePathCallback: ValueCallback<Array<Uri>>? = null
    private val activePopupWebViews = mutableListOf<WebView>()
    private var lastLoadedHost: String? = null
    private var pendingNavType: String = "incoming"

    fun markNextNavType(navType: String) {
        pendingNavType = navType
    }

    val webView: WebView = createConfiguredWebView()

    private fun createConfiguredWebView(): WebView = WebView(activity).apply {
        val targetWebView = this
        // Cookie & Session Management
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(targetWebView, true)
        }

        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            safeBrowsingEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            loadsImagesAutomatically = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            setGeolocationEnabled(true)
            userAgentString = userAgentString
                .replace("; wv", "")
                .replace("Version/4.0 ", "")
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                handleNavigationUrl(request.url, isTopFrameTargetBlank = false)

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val scheme = request.url.scheme?.lowercase() ?: ""
                if (scheme != "http" && scheme != "https") return null
                return if (policy.allows(request.url.toString())) null else blockedResponse()
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                val host = Uri.parse(url).host ?: "KURO Browser"
                callbacks.onHostChanged(host, false)
                val navType = pendingNavType
                pendingNavType = "link"
                callbacks.onPageVisit(url, view.title, lastLoadedHost, navType)
                if (host != "KURO Browser") lastLoadedHost = host
                updateNavButtons(view)
            }

            override fun onPageFinished(view: WebView, url: String) {
                callbacks.onProgressChanged(0)
                CookieManager.getInstance().flush()
                callbacks.onPageVisit(url, view.title, lastLoadedHost, "link")
                updateNavButtons(view)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    callbacks.onProgressChanged(0)
                }
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail
            ): Boolean {
                callbacks.onProgressChanged(0)
                Toast.makeText(
                    activity,
                    "Страница была закрыта из-за сбоя WebView",
                    Toast.LENGTH_SHORT
                ).show()
                if (!activity.isFinishing && !activity.isDestroyed) {
                    callbacks.onFinishActivity()
                }
                return true
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                updateNavButtons(view)
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                callbacks.onProgressChanged(if (newProgress >= 100) 0 else newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                val url = view?.url
                if (!url.isNullOrBlank() && !title.isNullOrBlank()) {
                    callbacks.onPageVisit(url, title, lastLoadedHost, "link")
                }
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val tempWebView = WebView(activity)
                activePopupWebViews.add(tempWebView)
                tempWebView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        popupView: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        handleNavigationUrl(request.url, isTopFrameTargetBlank = true)
                        activePopupWebViews.remove(popupView)
                        popupView.post { popupView.destroy() }
                        return true
                    }
                }
                transport.webView = tempWebView
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                pendingFilePathCallback?.onReceiveValue(null)
                pendingFilePathCallback = filePathCallback
                return try {
                    callbacks.onLaunchFileChooser(fileChooserParams.createIntent())
                    true
                } catch (_: Exception) {
                    pendingFilePathCallback = null
                    false
                }
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val originAllowed = request.origin?.toString()?.let { origin ->
                    !origin.startsWith("http", ignoreCase = true) || policy.allows(origin)
                } ?: true
                val pageAllowed = this@apply.url?.let(policy::allows) ?: true
                if (originAllowed && pageAllowed) {
                    request.grant(request.resources)
                } else {
                    request.deny()
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                val allowed = !origin.startsWith("http", ignoreCase = true) || policy.allows(origin)
                callback.invoke(origin, allowed, false)
            }

            override fun onJsAlert(
                view: WebView,
                url: String,
                message: String,
                result: JsResult
            ): Boolean {
                if (activity.isFinishing || activity.isDestroyed) {
                    result.cancel()
                    return true
                }
                var resolved = false
                AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ ->
                        if (!resolved) {
                            resolved = true
                            result.confirm()
                        }
                    }
                    .setOnCancelListener {
                        if (!resolved) {
                            resolved = true
                            result.cancel()
                        }
                    }
                    .setOnDismissListener {
                        if (!resolved) {
                            resolved = true
                            result.cancel()
                        }
                    }
                    .show()
                return true
            }

            override fun onJsConfirm(
                view: WebView,
                url: String,
                message: String,
                result: JsResult
            ): Boolean {
                if (activity.isFinishing || activity.isDestroyed) {
                    result.cancel()
                    return true
                }
                var resolved = false
                AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ ->
                        if (!resolved) {
                            resolved = true
                            result.confirm()
                        }
                    }
                    .setNegativeButton("Отмена") { _, _ ->
                        if (!resolved) {
                            resolved = true
                            result.cancel()
                        }
                    }
                    .setOnCancelListener {
                        if (!resolved) {
                            resolved = true
                            result.cancel()
                        }
                    }
                    .setOnDismissListener {
                        if (!resolved) {
                            resolved = true
                            result.cancel()
                        }
                    }
                    .show()
                return true
            }

            override fun onJsPrompt(
                view: WebView,
                url: String,
                message: String,
                defaultValue: String,
                result: JsPromptResult
            ): Boolean {
                if (activity.isFinishing || activity.isDestroyed) {
                    result.cancel()
                    return true
                }
                var resolved = false
                val input = EditText(activity).apply {
                    setText(defaultValue)
                }
                AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setMessage(message)
                    .setView(input)
                    .setPositiveButton("OK") { _, _ ->
                        if (!resolved) {
                            resolved = true
                            result.confirm(input.text.toString())
                        }
                    }
                    .setNegativeButton("Отмена") { _, _ ->
                        if (!resolved) {
                            resolved = true
                            result.cancel()
                        }
                    }
                    .setOnCancelListener {
                        if (!resolved) {
                            resolved = true
                            result.cancel()
                        }
                    }
                    .setOnDismissListener {
                        if (!resolved) {
                            resolved = true
                            result.cancel()
                        }
                    }
                    .show()
                return true
            }
        }

        setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            when (val decision = DownloadPolicy.evaluate(url, contentDisposition, mimetype, policy)) {
                is DownloadDecision.OpenPdf -> callbacks.onOpenPdf(decision.url)
                is DownloadDecision.DownloadFile -> enqueueSafeDownload(decision, userAgent)
                is DownloadDecision.Blocked -> when (decision.reason) {
                    DownloadBlockReason.POLICY_BLOCKED -> showBlocked(url)
                    DownloadBlockReason.DANGEROUS_FILE -> {
                        callbacks.onDangerousDownloadBlocked(DownloadPolicy.extractFileName(url.orEmpty(), contentDisposition, mimetype))
                        Toast.makeText(
                            activity,
                            "Скачивание установочных файлов (APK) заблокировано KURO",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    DownloadBlockReason.UNSUPPORTED_SCHEME -> Toast.makeText(
                        activity,
                        "Скачивание этого типа ссылки не поддерживается",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    fun onFileChooserResult(resultCode: Int, data: Intent?) {
        pendingFilePathCallback?.onReceiveValue(
            WebChromeClient.FileChooserParams.parseResult(resultCode, data)
        )
        pendingFilePathCallback = null
    }

    fun openIncoming(rawUrl: String?) {
        val url = rawUrl?.trim()
        if (url.isNullOrBlank()) return
        val uri = try { Uri.parse(url) } catch (_: Exception) { return }
        val scheme = uri.scheme?.lowercase() ?: ""
        if (scheme != "http" && scheme != "https") {
            handleNavigationUrl(uri, isTopFrameTargetBlank = false)
            return
        }

        if (!policy.allows(url)) {
            showBlocked(url)
        } else if (DownloadPolicy.isPdfUrl(url)) {
            callbacks.onOpenPdf(url)
            if (webView.url.isNullOrBlank()) {
                callbacks.onFinishActivity()
            }
        } else {
            val targetUrl = UrlNormalizer.parseUriLenient(url)?.toString() ?: url
            webView.loadUrl(targetUrl)
        }
    }

    fun copyCurrentUrl() {
        val url = webView.url
        if (!url.isNullOrBlank()) {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("URL", url))
            Toast.makeText(activity, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
        }
    }

    fun flushCookies() {
        CookieManager.getInstance().flush()
    }

    fun destroy() {
        pendingFilePathCallback?.onReceiveValue(null)
        pendingFilePathCallback = null
        activePopupWebViews.forEach { popup ->
            try {
                popup.stopLoading()
                popup.destroy()
            } catch (_: Exception) {
            }
        }
        activePopupWebViews.clear()
        webView.stopLoading()
        webView.destroy()
    }

    private fun handleNavigationUrl(uri: Uri, isTopFrameTargetBlank: Boolean): Boolean {
        val url = uri.toString()
        val scheme = uri.scheme?.lowercase() ?: ""

        if (scheme != "http" && scheme != "https") {
            if (url.startsWith("intent://")) {
                try {
                    val parsedIntent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                    if (parsedIntent != null) {
                        parsedIntent.addCategory(Intent.CATEGORY_BROWSABLE)
                        parsedIntent.component = null
                        parsedIntent.selector = null

                        val resolved = activity.packageManager.resolveActivity(parsedIntent, 0)
                        val packageName = resolved?.activityInfo?.packageName
                        if (packageName != null && isAppAllowed(packageName)) {
                            callbacks.onExternalAppRedirect(packageName, "intent", isPaymentLikeTarget(packageName, url))
                            activity.startActivity(parsedIntent)
                            return true
                        }
                        val fallbackUrl = parsedIntent.getStringExtra("browser_fallback_url")
                        if (!fallbackUrl.isNullOrEmpty()) {
                            if (policy.allows(fallbackUrl)) {
                                if (DownloadPolicy.isPdfUrl(fallbackUrl)) {
                                    callbacks.onOpenPdf(fallbackUrl)
                                } else {
                                    webView.loadUrl(fallbackUrl)
                                }
                            } else {
                                showBlocked(fallbackUrl)
                            }
                            return true
                        }
                    }
                } catch (_: Exception) {}
            } else if (scheme in setOf("tel", "mailto", "sms") || isInstalledAppScheme(uri)) {
                try {
                    val viewIntent = Intent(Intent.ACTION_VIEW, uri)
                    val targetPkg = activity.packageManager.resolveActivity(viewIntent, 0)?.activityInfo?.packageName ?: scheme
                    callbacks.onExternalAppRedirect(targetPkg, scheme, isPaymentLikeTarget(targetPkg, url))
                    activity.startActivity(viewIntent)
                    return true
                } catch (_: Exception) {}
            }
            return true
        }

        if (!policy.allows(url)) {
            showBlocked(url)
            return true
        }
        if (DownloadPolicy.isPdfUrl(url)) {
            callbacks.onOpenPdf(url)
            return true
        }
        if (isTopFrameTargetBlank) {
            webView.loadUrl(url)
            return true
        }
        return false
    }

    private fun enqueueSafeDownload(decision: DownloadDecision.DownloadFile, userAgent: String?) {
        val normalizedUrl = UrlNormalizer.parseUriLenient(decision.url)?.toString() ?: decision.url
        try {
            val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(normalizedUrl)).apply {
                setTitle(decision.fileName)
                setDescription("KURO Browser")
                decision.mimeType?.let { setMimeType(it) }
                val cookies = CookieManager.getInstance().getCookie(normalizedUrl)
                if (!cookies.isNullOrBlank()) {
                    addRequestHeader("Cookie", cookies)
                }
                val ua = userAgent?.takeIf { it.isNotBlank() } ?: webView.settings.userAgentString
                if (!ua.isNullOrBlank()) {
                    addRequestHeader("User-Agent", ua)
                }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, decision.fileName)
            }
            dm.enqueue(request)
            callbacks.onDownloadStarted(decision.fileName, normalizedUrl, decision.mimeType)
            Toast.makeText(activity, "Загрузка: ${decision.fileName}", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(activity, "Не удалось начать загрузку файла", Toast.LENGTH_SHORT).show()
        }
    }

    private fun isPaymentLikeTarget(packageName: String, url: String): Boolean {
        val hay = "$packageName $url".lowercase()
        return listOf("privat", "mono", "raif", "fuib", "bank", "pay", "liqpay", "diia", "wayforpay", "portmone")
            .any { it in hay }
    }

    private fun updateNavButtons(view: WebView) {
        callbacks.onNavStateChanged(view.canGoBack(), view.canGoForward())
    }

    private fun isInstalledAppScheme(uri: Uri): Boolean {
        val testIntent = Intent(Intent.ACTION_VIEW, uri)
        val resolved = activity.packageManager.resolveActivity(testIntent, 0) ?: return false
        val packageName = resolved.activityInfo?.packageName ?: return false
        return isAppAllowed(packageName)
    }

    private fun showBlocked(url: String?) {
        val host = try {
            UrlNormalizer.parseUriLenient(url)?.host ?: Uri.parse(url).host
        } catch (_: Exception) {
            null
        }
        val label = if (host == null) "Заблокировано" else "Заблокировано: $host"
        callbacks.onHostChanged(label, true)
        url?.let { callbacks.onUrlBlocked(it) }
        Toast.makeText(activity, "Ссылка заблокирована KURO Lite", Toast.LENGTH_SHORT).show()
    }

    private fun blockedResponse() = WebResourceResponse(
        "text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf())
    )
}
