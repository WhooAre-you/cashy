package com.cashy.app.domain

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

data class SimInfoItem(
    val subscriptionId: Int,
    val slotIndex: Int,
    val carrierName: String,
    val displayLabel: String
)

object SimHelper {
    fun hasPhoneStatePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun getActiveSims(context: Context): List<SimInfoItem> {
        if (!hasPhoneStatePermission(context)) return emptyList()
        val manager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            ?: return emptyList()
        val list = manager.activeSubscriptionInfoList ?: return emptyList()
        return list.map { info ->
            val slot = info.simSlotIndex + 1
            val carrier = info.carrierName?.toString()?.ifBlank { "شريحة" } ?: "شريحة"
            SimInfoItem(
                subscriptionId = info.subscriptionId,
                slotIndex = slot,
                carrierName = carrier,
                displayLabel = "شريحة $slot — $carrier"
            )
        }
    }
}
