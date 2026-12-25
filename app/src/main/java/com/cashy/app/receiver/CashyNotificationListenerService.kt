package com.cashy.app.receiver

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.cashy.app.data.model.TransactionSource
import com.cashy.app.domain.SmsProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CashyNotificationListenerService : NotificationListenerService() {

    private val watchedKeywords = listOf(
        "instapay", "telda", "fawry", "banquemisr", "nbe", "alahly", "vodafone", "etisalat"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName?.lowercase() ?: return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        if (text.isBlank()) return
        val combinedMeta = "$pkg $title".lowercase()
        if (watchedKeywords.none { combinedMeta.contains(it) }) return

        val senderLabel = when {
            combinedMeta.contains("instapay") -> "InstaPay"
            combinedMeta.contains("telda") -> "Telda"
            combinedMeta.contains("fawry") -> "Fawry"
            combinedMeta.contains("banquemisr") -> "BanqueMisr"
            combinedMeta.contains("nbe") || combinedMeta.contains("alahly") -> "NBE"
            else -> title.ifBlank { pkg }
        }

        val fullText = if (title.isNotBlank() && !text.contains(title)) "$title: $text" else text
        val ts = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis()

        CoroutineScope(Dispatchers.IO).launch {
            SmsProcessor.processIncoming(
                context = applicationContext,
                sender = senderLabel,
                rawText = fullText,
                timestampMs = ts,
                simSubscriptionId = null,
                source = TransactionSource.NOTIFICATION,
                applyToBalance = true
            )
        }
    }
}
