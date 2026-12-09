package com.kuro.lite.feature.guard.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TelegramUiClassifierTest {
    @Test
    fun classifiesMessagingGroupsBotsSavedMessagesAndChatList() {
        val classifier = TelegramUiClassifier()

        val chatList = classifier.classify(
            listOf(
                TelegramNodeFact("android.widget.ImageButton", label = "search chats", upper = true),
                TelegramNodeFact("android.widget.ImageButton", label = "new message", upper = false)
            )
        )
        assertEquals(TelegramSurface.MESSAGING, chatList)

        val directChat = classifier.classify(
            listOf(
                TelegramNodeFact("android.widget.TextView", toolbarChild = true, messagingSubtitle = true),
                TelegramNodeFact("android.widget.EditText", composer = true)
            )
        )
        assertEquals(TelegramSurface.MESSAGING, directChat)

        val inChatSearch = classifier.classify(
            listOf(TelegramNodeFact("android.widget.EditText", upper = true))
        )
        assertEquals(TelegramSurface.MESSAGING, inChatSearch)

        val savedMessages = classifier.classify(
            listOf(
                TelegramNodeFact(
                    className = "android.widget.TextView",
                    label = "избранное",
                    upper = true,
                    toolbarChild = true
                )
            )
        )
        assertEquals(TelegramSurface.MESSAGING, savedMessages)
    }

    @Test
    fun classifiesBroadcastChannelsDiscoverySearchAppsAndWebView() {
        val classifier = TelegramUiClassifier()

        val globalSearchTabs = classifier.classify(
            listOf(
                TelegramNodeFact("android.widget.EditText", upper = true),
                TelegramNodeFact("android.widget.TextView", label = "channels", upper = true),
                TelegramNodeFact("android.widget.TextView", label = "media", upper = true)
            )
        )
        assertEquals(TelegramSurface.DISCOVERY, globalSearchTabs)

        val appsTab = classifier.classify(
            listOf(
                TelegramNodeFact("android.widget.EditText", upper = true),
                TelegramNodeFact("android.widget.TextView", label = "додатки", upper = true)
            )
        )
        assertEquals(TelegramSurface.DISCOVERY, appsTab)

        val uncategorizedGlobalSearch = classifier.classify(
            listOf(TelegramNodeFact("android.widget.EditText", upper = true))
        )
        assertEquals(TelegramSurface.UNCERTAIN_SEARCH, uncategorizedGlobalSearch)

        val broadcast = classifier.classify(
            listOf(
                TelegramNodeFact("android.widget.TextView", toolbarChild = true, subscribersSubtitle = true)
            )
        )
        assertEquals(TelegramSurface.BROADCAST, broadcast)

        val similarChannels = classifier.classify(
            listOf(
                TelegramNodeFact("android.widget.TextView", label = "похожие каналы")
            )
        )
        assertEquals(TelegramSurface.DISCOVERY, similarChannels)

        val miniAppWebView = classifier.classify(
            listOf(TelegramNodeFact("android.webkit.WebView"))
        )
        assertEquals(TelegramSurface.WEBVIEW, miniAppWebView)
    }

    @Test
    fun validatesLocalizedSubtitleMatchers() {
        assertTrueOrFail(
            TelegramUiClassifier.isSubscribersSubtitle("12.4K subscribers"),
            TelegramUiClassifier.isSubscribersSubtitle("1 240 подписчиков"),
            TelegramUiClassifier.isSubscribersSubtitle("340 підписників"),
            TelegramUiClassifier.isMessagingSubtitle("online"),
            TelegramUiClassifier.isMessagingSubtitle("в сети"),
            TelegramUiClassifier.isMessagingSubtitle("у мережі"),
            TelegramUiClassifier.isMessagingSubtitle("bot"),
            TelegramUiClassifier.isMessagingSubtitle("42 участника, 5 в сети"),
            TelegramUiClassifier.isMessagingSubtitle("18 користувачів")
        )
    }

    private fun assertTrueOrFail(vararg values: Boolean) {
        values.forEachIndexed { idx, value ->
            assertEquals("Expected true at index $idx", true, value)
        }
    }
}
