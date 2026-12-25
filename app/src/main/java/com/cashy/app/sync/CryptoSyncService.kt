package com.cashy.app.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object CryptoSyncService {
    private val client = OkHttpClient()

    private fun hmacSha256Hex(secret: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    suspend fun fetchUsdToEgpRate(): Result<Double> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("https://open.er-api.com/v6/latest/USD").build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("فشل جلب سعر الدولار (${res.code})")
                val json = JSONObject(res.body?.string() ?: error("استجابة فارغة"))
                val rates = json.getJSONObject("rates")
                rates.getDouble("EGP")
            }
        }
    }

    suspend fun fetchBinanceSpotUsd(apiKey: String, apiSecret: String): Result<Double> = withContext(Dispatchers.IO) {
        runCatching {
            // 1. Fetch ticker prices
            val priceMap = mutableMapOf<String, Double>()
            val priceReq = Request.Builder().url("https://api.binance.com/api/v3/ticker/price").build()
            client.newCall(priceReq).execute().use { res ->
                if (res.isSuccessful) {
                    val arr = JSONArray(res.body?.string() ?: "[]")
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        priceMap[obj.getString("symbol")] = obj.getString("price").toDoubleOrNull() ?: 0.0
                    }
                }
            }

            // 2. Fetch signed account balances
            val ts = System.currentTimeMillis()
            val query = "timestamp=$ts&recvWindow=5000"
            val sig = hmacSha256Hex(apiSecret, query)
            val accReq = Request.Builder()
                .url("https://api.binance.com/api/v3/account?$query&signature=$sig")
                .header("X-MBX-APIKEY", apiKey)
                .build()

            client.newCall(accReq).execute().use { res ->
                if (!res.isSuccessful) error("Binance API خطأ (${res.code})")
                val json = JSONObject(res.body?.string() ?: error("استجابة فارغة"))
                val balances = json.getJSONArray("balances")
                var totalUsd = 0.0
                val stableCoins = setOf("USDT", "USDC", "BUSD", "FDUSD", "TUSD", "DAI")
                for (i in 0 until balances.length()) {
                    val b = balances.getJSONObject(i)
                    val asset = b.getString("asset")
                    val qty = (b.getString("free").toDoubleOrNull() ?: 0.0) +
                        (b.getString("locked").toDoubleOrNull() ?: 0.0)
                    if (qty <= 0.0) continue
                    totalUsd += if (asset in stableCoins) {
                        qty
                    } else {
                        qty * (priceMap["${asset}USDT"] ?: 0.0)
                    }
                }
                totalUsd
            }
        }
    }

    suspend fun fetchBybitUsd(apiKey: String, apiSecret: String): Result<Double> = withContext(Dispatchers.IO) {
        runCatching {
            val ts = System.currentTimeMillis().toString()
            val recvWindow = "5000"
            val query = "accountType=UNIFIED"
            val payload = "$ts$apiKey$recvWindow$query"
            val sig = hmacSha256Hex(apiSecret, payload)

            val req = Request.Builder()
                .url("https://api.bybit.com/v5/account/wallet-balance?$query")
                .header("X-BAPI-API-KEY", apiKey)
                .header("X-BAPI-SIGN", sig)
                .header("X-BAPI-TIMESTAMP", ts)
                .header("X-BAPI-RECV-WINDOW", recvWindow)
                .build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("Bybit API خطأ (${res.code})")
                val json = JSONObject(res.body?.string() ?: error("استجابة فارغة"))
                val retCode = json.optInt("retCode", -1)
                if (retCode != 0) error("Bybit: ${json.optString("retMsg")}")
                val list = json.getJSONObject("result").getJSONArray("list")
                if (list.length() == 0) return@runCatching 0.0
                val acc = list.getJSONObject(0)
                acc.optString("totalEquity", "0").toDoubleOrNull() ?: 0.0
            }
        }
    }
}
