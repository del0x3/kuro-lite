package com.kuro.lite.feature.browser.ui

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.kuro.lite.core.designsystem.theme.KuroColors

@Composable
fun BrowserScreen(
    webView: WebView,
    currentHost: String,
    isBlockedBanner: Boolean,
    loadProgress: Int,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onCopyUrl: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(KuroColors.Obsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        BrowserToolbar(
            currentHost = currentHost,
            isBlockedBanner = isBlockedBanner,
            loadProgress = loadProgress,
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            onBack = onBack,
            onForward = onForward,
            onReload = onReload,
            onCopyUrl = onCopyUrl
        )

        AndroidView(
            factory = { webView },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}
