package com.cashy.app.domain

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

data class SimInfoItem(
    val subscriptionId: Int,
    val slotIndex: Int,
    val carrierName: String,
    val phoneNumber: String,
    val displayLabel: String
)

object SimHelper {
    fun hasPhoneStatePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission", "HardwareIds")
    fun getActiveSims(context: Context): List<SimInfoItem> {
        if (!hasPhoneStatePermission(context)) return emptyList()
        val manager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            ?: return emptyList()
        val list = manager.activeSubscriptionInfoList ?: return emptyList()
        return list.map { info ->
            val slot = info.simSlotIndex + 1
            val carrier = info.carrierName?.toString()?.ifBlank { "شريحة" } ?: "شريحة"
            val number = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    manager.getPhoneNumber(info.subscriptionId)
                } else {
                    @Suppress("DEPRECATION")
                    info.number ?: ""
                }
            }.getOrDefault("").orEmpty().trim()

            val label = if (number.isNotBlank()) {
                "شريحة $slot — $carrier ($number)"
            } else {
                "شريحة $slot — $carrier"
            }

            SimInfoItem(
                subscriptionId = info.subscriptionId,
                slotIndex = slot,
                carrierName = carrier,
                phoneNumber = number,
                displayLabel = label
            )
        }
    }
}
