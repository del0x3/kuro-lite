package com.kuro.lite

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.kuro.lite.core.telemetry.KuroTelemetry
import java.util.concurrent.ConcurrentHashMap

class KuroNotificationListenerService : NotificationListenerService() {
    private val postedAtByKey = ConcurrentHashMap<String, Long>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        KuroTelemetry.recordCollectorState(this, "notif", true, "connected")
    }

    override fun onListenerDisconnected() {
        KuroTelemetry.recordCollectorState(this, "notif", false, "disconnected")
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.isOngoing) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val key = sbn.key
        if (key != null) {
            if (postedAtByKey.size > 500) postedAtByKey.clear()
            postedAtByKey[key] = System.currentTimeMillis()
        }

        val notif = sbn.notification
        val extras = notif?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.take(120).orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()?.take(200).orEmpty()
        KuroTelemetry.recordNotificationEvent(
            context = this,
            type = "notif_posted",
            pkg = pkg,
            channelId = notif?.channelId ?: "default",
            category = notif?.category ?: "none",
            title = title,
            textPreview = text
        )
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int
    ) {
        if (sbn == null || sbn.isOngoing) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val postedAt = sbn.key?.let { postedAtByKey.remove(it) }
        val ageSec = if (postedAt != null) {
            ((System.currentTimeMillis() - postedAt) / 1000L).coerceAtLeast(0L)
        } else {
            null
        }
        val reasonLabel = when (reason) {
            REASON_CLICK -> "clicked"
            REASON_CANCEL -> "dismissed"
            REASON_CANCEL_ALL -> "dismissed_all"
            else -> "other"
        }
        val notif = sbn.notification
        KuroTelemetry.recordNotificationEvent(
            context = this,
            type = "notif_removed",
            pkg = pkg,
            channelId = notif?.channelId ?: "default",
            category = notif?.category ?: "none",
            reason = reasonLabel,
            postedAgeSec = ageSec
        )
    }
}
