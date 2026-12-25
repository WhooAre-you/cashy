package com.cashy.app.sync

import android.content.Context
import com.cashy.app.data.model.TransactionSource
import com.cashy.app.domain.SmsProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

object CloudSyncService {
    private val client = OkHttpClient()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun pushForwardedSms(
        syncUrl: String,
        syncKey: String,
        sender: String,
        body: String,
        subId: Int?,
        timestamp: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = syncUrl.trim().trimEnd('/')
            if (base.isBlank()) error("رابط المزامنة غير مضبوط")
            val payload = JSONObject().apply {
                put("sender", sender)
                put("body", body)
                put("subId", subId ?: -1)
                put("timestamp", timestamp)
            }.toString()

            val req = Request.Builder()
                .url("$base/cashy/$syncKey/forwarded_sms.json")
                .post(payload.toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("فشل رفع الرسالة (${res.code})")
            }
        }
    }

    suspend fun pullForwardedSms(
        context: Context,
        syncUrl: String,
        syncKey: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val base = syncUrl.trim().trimEnd('/')
            if (base.isBlank()) error("أدخل رابط Firebase Realtime DB في الإعدادات أولاً")

            val req = Request.Builder()
                .url("$base/cashy/$syncKey/forwarded_sms.json")
                .build()

            var count = 0
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("فشل جلب الرسائل (${res.code})")
                val bodyStr = res.body?.string().orEmpty()
                if (bodyStr.isBlank() || bodyStr == "null") return@runCatching 0

                val obj = JSONObject(bodyStr)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val item = obj.optJSONObject(k) ?: continue
                    val sender = item.optString("sender", "SMS")
                    val text = item.optString("body", "")
                    val subId = item.optInt("subId", -1).takeIf { it > 0 }
                    val ts = item.optLong("timestamp", System.currentTimeMillis())
                    if (text.isNotBlank()) {
                        SmsProcessor.processIncoming(
                            context = context,
                            sender = sender,
                            rawText = text,
                            timestampMs = ts,
                            simSubscriptionId = subId,
                            source = TransactionSource.SMS,
                            applyToBalance = true
                        )
                        count++
                    }
                }
            }
            count
        }
    }
}
