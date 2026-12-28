package com.cashy.app.data

import android.content.Context
import com.cashy.app.data.model.AccountMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val usdToEgpRate: Double = 50.5,
    val defaultFeeRate: Double = 2.0,
    val minFeeEgp: Double = 5.0,
    val forwarderMode: Boolean = false,
    val cloudSyncUrl: String = "",
    val cloudSyncKey: String = "cashy_main",
    val activeProfile: AccountMode = AccountMode.PERSONAL
)

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("cashy_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val profStr = prefs.getString("active_profile", AccountMode.PERSONAL.name)
        val prof = runCatching { AccountMode.valueOf(profStr ?: AccountMode.PERSONAL.name) }.getOrDefault(AccountMode.PERSONAL)
        return AppSettings(
            usdToEgpRate = prefs.getFloat("usd_rate", 50.5f).toDouble(),
            defaultFeeRate = prefs.getFloat("default_fee_rate", 2.0f).toDouble(),
            minFeeEgp = prefs.getFloat("min_fee_egp", 5.0f).toDouble(),
            forwarderMode = prefs.getBoolean("forwarder_mode", false),
            cloudSyncUrl = prefs.getString("cloud_sync_url", "").orEmpty(),
            cloudSyncKey = prefs.getString("cloud_sync_key", "cashy_main").orEmpty().ifBlank { "cashy_main" },
            activeProfile = prof
        )
    }

    fun setActiveProfile(mode: AccountMode) {
        prefs.edit().putString("active_profile", mode.name).apply()
        _settings.value = _settings.value.copy(activeProfile = mode)
    }

    fun updateUsdRate(rate: Double) {
        if (rate <= 0) return
        prefs.edit().putFloat("usd_rate", rate.toFloat()).apply()
        _settings.value = _settings.value.copy(usdToEgpRate = rate)
    }

    fun updateFeeConfig(ratePercent: Double, minFee: Double) {
        prefs.edit()
            .putFloat("default_fee_rate", ratePercent.coerceAtLeast(0.0).toFloat())
            .putFloat("min_fee_egp", minFee.coerceAtLeast(0.0).toFloat())
            .apply()
        _settings.value = _settings.value.copy(
            defaultFeeRate = ratePercent.coerceAtLeast(0.0),
            minFeeEgp = minFee.coerceAtLeast(0.0)
        )
    }

    fun setForwarderMode(enabled: Boolean) {
        prefs.edit().putBoolean("forwarder_mode", enabled).apply()
        _settings.value = _settings.value.copy(forwarderMode = enabled)
    }

    fun updateCloudSync(url: String, key: String) {
        val cleanUrl = url.trim().trimEnd('/')
        val cleanKey = key.trim().ifBlank { "cashy_main" }
        prefs.edit()
            .putString("cloud_sync_url", cleanUrl)
            .putString("cloud_sync_key", cleanKey)
            .apply()
        _settings.value = _settings.value.copy(cloudSyncUrl = cleanUrl, cloudSyncKey = cleanKey)
    }
}
