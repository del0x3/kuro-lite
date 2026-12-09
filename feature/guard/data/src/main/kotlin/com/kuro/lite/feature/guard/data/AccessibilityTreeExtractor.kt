package com.kuro.lite.feature.guard.data

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.kuro.lite.feature.guard.domain.TelegramNodeFact
import com.kuro.lite.feature.guard.domain.TelegramUiClassifier

object AccessibilityTreeExtractor {
    private const val MAX_NODES = 256

    fun collectSettingsFacts(root: AccessibilityNodeInfo): Pair<Set<String>, Set<String>> {
        val texts = LinkedHashSet<String>()
        val viewIds = LinkedHashSet<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited++

            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(texts::add)
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(texts::add)
            node.viewIdResourceName?.let(viewIds::add)

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(queue::add)
            }
        }
        return texts to viewIds
    }

    fun collectTelegramFacts(root: AccessibilityNodeInfo): List<TelegramNodeFact> {
        val screen = Rect().also(root::getBoundsInScreen)
        if (screen.height() <= 0) return emptyList()
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        while (queue.isNotEmpty() && nodes.size < MAX_NODES) {
            val node = queue.removeFirst()
            if (node.packageName?.toString() != TelegramUiClassifier.PACKAGE) continue
            nodes.add(node)
            if (node.isScrollable || node.className?.toString() == "android.webkit.WebView") continue
            for (index in 0 until node.childCount) node.getChild(index)?.let(queue::addLast)
        }
        val toolbarBottom = nodes.mapNotNull { node ->
            val bounds = Rect().also(node::getBoundsInScreen)
            if (node.className?.toString() == "android.widget.FrameLayout" && bounds.top == screen.top &&
                bounds.width() >= screen.width() * 0.8 && bounds.height() in 1..(screen.height() / 5)
            ) bounds.bottom else null
        }.maxOrNull() ?: screen.top
        return nodes.map { node ->
            val className = node.className?.toString().orEmpty()
            val bounds = Rect().also(node::getBoundsInScreen)
            val parent = node.parent
            val parentBounds = Rect().also { parent?.getBoundsInScreen(it) }
            val toolbarChild = parent?.className?.toString() == "android.widget.FrameLayout" &&
                parentBounds.top == screen.top && parentBounds.height() in 1..(screen.height() / 5) &&
                bounds.bottom <= toolbarBottom
            val upper = if (className == "android.widget.EditText") bounds.bottom <= toolbarBottom
            else bounds.top < screen.top + screen.height() * 0.3
            val text = if (className == "android.widget.TextView" && toolbarChild) node.text?.toString().orEmpty() else ""
            val label = if (!node.isScrollable && className != "android.view.ViewGroup") {
                listOf(node.contentDescription?.toString(), if (upper) node.text?.toString() else null)
                    .mapNotNull { it?.trim()?.lowercase() }.firstOrNull { it in TelegramUiClassifier.UI_LABELS }.orEmpty()
            } else ""
            TelegramNodeFact(
                className = className,
                label = label,
                upper = upper,
                toolbarChild = toolbarChild,
                composer = className == "android.widget.EditText" && bounds.top > screen.top + screen.height() * 0.5,
                subscribersSubtitle = toolbarChild && TelegramUiClassifier.isSubscribersSubtitle(text),
                messagingSubtitle = toolbarChild && TelegramUiClassifier.isMessagingSubtitle(text)
            )
        }
    }
}
