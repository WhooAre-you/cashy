package com.cashy.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.cashy.app.data.SettingsRepository
import com.cashy.app.data.model.TransactionSource
import com.cashy.app.domain.SmsProcessor
import com.cashy.app.sync.CloudSyncService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val sender = messages[0].displayOriginatingAddress ?: "SMS"
        val body = messages.joinToString("") { it.messageBody ?: "" }
        val timestamp = messages[0].timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
        val subId = intent.extras?.let { bundle ->
            val s1 = bundle.getInt("subscription", -1)
            if (s1 > 0) s1 else bundle.getInt("android.telephony.extra.SUBSCRIPTION_INDEX", -1)
        }?.takeIf { it > 0 }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val cfg = SettingsRepository(context).settings.value
                if (cfg.forwarderMode && cfg.cloudSyncUrl.isNotBlank()) {
                    CloudSyncService.pushForwardedSms(
                        syncUrl = cfg.cloudSyncUrl,
                        syncKey = cfg.cloudSyncKey,
                        sender = sender,
                        body = body,
                        subId = subId,
                        timestamp = timestamp
                    )
                } else {
                    SmsProcessor.processIncoming(
                        context = context,
                        sender = sender,
                        rawText = body,
                        timestampMs = timestamp,
                        simSubscriptionId = subId,
                        source = TransactionSource.SMS,
                        applyToBalance = true
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
