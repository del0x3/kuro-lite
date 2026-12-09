package com.kuro.lite.feature.browser.data

import com.kuro.lite.feature.browser.domain.BrowserPolicy

object BrowserPolicyLoader {
    private const val RESOURCE_PATH = "/kuro/browser-blocked-domains.txt"

    fun loadDefault(): BrowserPolicy = try {
        val stream = BrowserPolicyLoader::class.java.getResourceAsStream(RESOURCE_PATH)
        stream?.bufferedReader()?.use { BrowserPolicy.fromLines(it.readText()) }
            ?: BrowserPolicy(emptyList())
    } catch (_: Exception) {
        BrowserPolicy(emptyList())
    }
}
