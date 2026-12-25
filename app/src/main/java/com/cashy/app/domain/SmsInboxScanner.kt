package com.cashy.app.domain

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.cashy.app.data.model.TransactionSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SmsInboxScanner {
    fun hasReadSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun scanHistoricalInbox(context: Context, maxCount: Int = 500): Int = withContext(Dispatchers.IO) {
        if (!hasReadSmsPermission(context)) return@withContext 0
        var imported = 0
        val uri = Uri.parse("content://sms/inbox")
        val projection = arrayOf("address", "body", "date", "sub_id")
        context.contentResolver.query(uri, projection, null, null, "date DESC")?.use { cursor ->
            val addrIdx = cursor.getColumnIndex("address")
            val bodyIdx = cursor.getColumnIndex("body")
            val dateIdx = cursor.getColumnIndex("date")
            val subIdx = cursor.getColumnIndex("sub_id")

            var count = 0
            while (cursor.moveToNext() && count < maxCount) {
                count++
                val sender = if (addrIdx >= 0) cursor.getString(addrIdx).orEmpty() else ""
                val body = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty() else ""
                val date = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()
                val subId = if (subIdx >= 0) cursor.getInt(subIdx).takeIf { it > 0 } else null

                val parsed = TransactionParser.parse(sender, body)
                if (parsed.isFinancial) {
                    SmsProcessor.processIncoming(
                        context = context,
                        sender = sender,
                        rawText = body,
                        timestampMs = date,
                        simSubscriptionId = subId,
                        source = TransactionSource.SMS,
                        applyToBalance = false
                    )
                    imported++
                }
            }
        }
        // Auto-seed balance from latest SMS for wallets still at 0.0
        val dao = com.cashy.app.data.db.CashyDatabase.getInstance(context).cashyDao()
        val wallets = dao.getAllWalletsOnce()
        val smsUri = Uri.parse("content://sms/inbox")
        for (w in wallets) {
            if (w.balance == 0.0 && w.type != com.cashy.app.data.model.WalletType.CRYPTO_API) {
                context.contentResolver.query(smsUri, projection, null, null, "date DESC")?.use { c ->
                    val aIdx = c.getColumnIndex("address")
                    val bIdx = c.getColumnIndex("body")
                    val sIdx = c.getColumnIndex("sub_id")
                    var checked = 0
                    while (c.moveToNext() && checked < maxCount) {
                        checked++
                        val s = if (aIdx >= 0) c.getString(aIdx).orEmpty() else ""
                        val b = if (bIdx >= 0) c.getString(bIdx).orEmpty() else ""
                        val sid = if (sIdx >= 0) c.getInt(sIdx).takeIf { it > 0 } else null
                        val p = TransactionParser.parse(s, b)
                        if (p.isFinancial && p.parsedBalance != null) {
                            val matched = SmsProcessor.matchWallet(listOf(w), s, sid, p.last4Digits)
                            if (matched != null) {
                                dao.updateWallet(w.copy(balance = p.parsedBalance, updatedAt = System.currentTimeMillis()))
                                break
                            }
                        }
                    }
                }
            }
        }
        imported
    }
}
