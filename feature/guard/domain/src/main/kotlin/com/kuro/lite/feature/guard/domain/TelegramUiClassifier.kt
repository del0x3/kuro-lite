package com.kuro.lite.feature.guard.domain

enum class TelegramSurface { DISCOVERY, BROADCAST, WEBVIEW, MESSAGING, UNCERTAIN_SEARCH, UNCERTAIN }

data class TelegramNodeFact(
    val className: String,
    val label: String = "",
    val upper: Boolean = false,
    val toolbarChild: Boolean = false,
    val composer: Boolean = false,
    val subscribersSubtitle: Boolean = false,
    val messagingSubtitle: Boolean = false
)

class TelegramUiClassifier {
    private var conversation: TelegramSurface? = null

    fun classify(nodes: List<TelegramNodeFact>): TelegramSurface {
        if (nodes.any { it.className == "android.webkit.WebView" }) return TelegramSurface.WEBVIEW
        val upper = nodes.filter { it.upper }
        val search = upper.any { it.className == "android.widget.EditText" }
        val discoveryTabs = (upper.any { it.label in CHANNEL_LABELS } && upper.any { it.label in MEDIA_LABELS }) ||
            upper.any { it.label in POSTS_OR_APPS_LABELS }
        if (search && discoveryTabs) {
            conversation = null
            return TelegramSurface.DISCOVERY
        }
        if (nodes.any { it.label in SIMILAR_CHANNELS_LABELS }) {
            conversation = null
            return TelegramSurface.DISCOVERY
        }
        if (nodes.any { it.toolbarChild && it.subscribersSubtitle }) {
            conversation = TelegramSurface.BROADCAST
            return TelegramSurface.BROADCAST
        }
        if (search) return conversation ?: TelegramSurface.UNCERTAIN_SEARCH
        val chatList = nodes.any { it.label in NEW_MESSAGE_LABELS } && nodes.any { it.label in CHAT_SEARCH_LABELS }
        val messaging = nodes.any { it.composer } || nodes.any { it.toolbarChild && it.messagingSubtitle } ||
            upper.any { it.toolbarChild && it.label in SAVED_MESSAGE_LABELS }
        if (chatList || messaging) {
            conversation = if (messaging) TelegramSurface.MESSAGING else null
            return TelegramSurface.MESSAGING
        }
        return TelegramSurface.UNCERTAIN
    }

    companion object {
        const val PACKAGE = "org.telegram.messenger"
        val CHANNEL_LABELS = setOf("channels", "каналы", "канали")
        val MEDIA_LABELS = setOf("media", "медиа", "медіа")
        val POSTS_OR_APPS_LABELS = setOf(
            "posts", "посты", "дописи",
            "public posts", "публичные посты", "публічні дописи",
            "apps", "приложения", "додатки"
        )
        val SIMILAR_CHANNELS_LABELS = setOf(
            "similar channels", "похожие каналы", "схожі канали",
            "recommended", "рекомендации", "рекомендації"
        )
        val NEW_MESSAGE_LABELS = setOf("new message", "новое сообщение", "нове повідомлення")
        val CHAT_SEARCH_LABELS = setOf("search chats", "поиск чатов", "пошук чатів")
        val SAVED_MESSAGE_LABELS = setOf("saved messages", "избранное", "збережені повідомлення")
        val UI_LABELS = CHANNEL_LABELS + MEDIA_LABELS + POSTS_OR_APPS_LABELS +
            SIMILAR_CHANNELS_LABELS + NEW_MESSAGE_LABELS + CHAT_SEARCH_LABELS + SAVED_MESSAGE_LABELS
        private val subscribers = Regex("^[\\d\\s.,KMКМ]+ (subscribers|подписчик\\p{L}*|підписник\\p{L}*)$", RegexOption.IGNORE_CASE)
        private val messaging = Regex("^(bot|бот|support|online|в сети|у мережі|last seen .+|был\\p{L}* .+|був\\p{L}* .+|[\\d\\s.,KMКМ]+ (members|participants|users?|monthly users|пользовател\\p{L}*|користувач\\p{L}*|участник\\p{L}*|учасник\\p{L}*)(,.*)?)$", RegexOption.IGNORE_CASE)
        fun isSubscribersSubtitle(value: String) = subscribers.matches(value.trim())
        fun isMessagingSubtitle(value: String) = messaging.matches(value.trim())
    }
}
