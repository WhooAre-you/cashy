package com.cashy.app.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object CryptoSyncService {
    private val client = OkHttpClient()
    private val emptyBody = ByteArray(0).toRequestBody("application/x-www-form-urlencoded".toMediaType())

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
                json.getJSONObject("rates").getDouble("EGP")
            }
        }
    }

    suspend fun fetchBinanceSpotUsd(apiKey: String, apiSecret: String): Result<Double> = withContext(Dispatchers.IO) {
        runCatching {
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

            val stableCoins = setOf("USDT", "USDC", "BUSD", "FDUSD", "TUSD", "DAI")
            fun toUsd(asset: String, qty: Double): Double {
                if (qty <= 0.0) return 0.0
                return if (asset in stableCoins) qty else qty * (priceMap["${asset}USDT"] ?: 0.0)
            }

            // 1. Spot account
            val ts = System.currentTimeMillis()
            val query = "timestamp=$ts&recvWindow=5000"
            val sig = hmacSha256Hex(apiSecret, query)
            val accReq = Request.Builder()
                .url("https://api.binance.com/api/v3/account?$query&signature=$sig")
                .header("X-MBX-APIKEY", apiKey)
                .build()

            var totalUsd = 0.0
            client.newCall(accReq).execute().use { res ->
                if (!res.isSuccessful) error("Binance API خطأ (${res.code})")
                val json = JSONObject(res.body?.string() ?: error("استجابة فارغة"))
                val balances = json.getJSONArray("balances")
                for (i in 0 until balances.length()) {
                    val b = balances.getJSONObject(i)
                    val asset = b.getString("asset")
                    val qty = (b.getString("free").toDoubleOrNull() ?: 0.0) +
                        (b.getString("locked").toDoubleOrNull() ?: 0.0)
                    totalUsd += toUsd(asset, qty)
                }
            }

            // 2. Funding wallet (P2P), optional best-effort
            runCatching {
                val ts2 = System.currentTimeMillis()
                val q2 = "timestamp=$ts2&recvWindow=5000"
                val sig2 = hmacSha256Hex(apiSecret, q2)
                val fundReq = Request.Builder()
                    .url("https://api.binance.com/sapi/v1/asset/get-funding-asset?$q2&signature=$sig2")
                    .header("X-MBX-APIKEY", apiKey)
                    .post(emptyBody)
                    .build()
                client.newCall(fundReq).execute().use { res ->
                    if (res.isSuccessful) {
                        val arr = JSONArray(res.body?.string() ?: "[]")
                        for (i in 0 until arr.length()) {
                            val item = arr.getJSONObject(i)
                            val asset = item.getString("asset")
                            val qty = (item.optString("free", "0").toDoubleOrNull() ?: 0.0) +
                                (item.optString("locked", "0").toDoubleOrNull() ?: 0.0) +
                                (item.optString("freeze", "0").toDoubleOrNull() ?: 0.0)
                            totalUsd += toUsd(asset, qty)
                        }
                    }
                }
            }

            totalUsd
        }
    }

    suspend fun fetchBybitUsd(apiKey: String, apiSecret: String): Result<Double> = withContext(Dispatchers.IO) {
        runCatching {
            var totalUsd = 0.0

            // 1. Unified Trading Account
            runCatching {
                val ts = System.currentTimeMillis().toString()
                val recvWindow = "5000"
                val query = "accountType=UNIFIED"
                val sig = hmacSha256Hex(apiSecret, "$ts$apiKey$recvWindow$query")
                val req = Request.Builder()
                    .url("https://api.bybit.com/v5/account/wallet-balance?$query")
                    .header("X-BAPI-API-KEY", apiKey)
                    .header("X-BAPI-SIGN", sig)
                    .header("X-BAPI-TIMESTAMP", ts)
                    .header("X-BAPI-RECV-WINDOW", recvWindow)
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) error("Bybit HTTP ${res.code}")
                    val json = JSONObject(res.body?.string() ?: "{}")
                    if (json.optInt("retCode", -1) != 0) error(json.optString("retMsg"))
                    val list = json.getJSONObject("result").getJSONArray("list")
                    if (list.length() > 0) {
                        totalUsd += list.getJSONObject(0).optString("totalEquity", "0").toDoubleOrNull() ?: 0.0
                    }
                }
            }.onFailure { throw it }

            // 2. Funding Account (P2P / Main Funding)
            runCatching {
                val ts = System.currentTimeMillis().toString()
                val recvWindow = "5000"
                val query = "accountType=FUND"
                val sig = hmacSha256Hex(apiSecret, "$ts$apiKey$recvWindow$query")
                val req = Request.Builder()
                    .url("https://api.bybit.com/v5/asset/transfer/query-account-coins-balance?$query")
                    .header("X-BAPI-API-KEY", apiKey)
                    .header("X-BAPI-SIGN", sig)
                    .header("X-BAPI-TIMESTAMP", ts)
                    .header("X-BAPI-RECV-WINDOW", recvWindow)
                    .build()
                client.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        val json = JSONObject(res.body?.string() ?: "{}")
                        if (json.optInt("retCode", -1) == 0) {
                            val coins = json.getJSONObject("result").optJSONArray("balance") ?: JSONArray()
                            val stable = setOf("USDT", "USDC", "DAI")
                            for (i in 0 until coins.length()) {
                                val c = coins.getJSONObject(i)
                                val coin = c.optString("coin", "")
                                val bal = c.optString("walletBalance", "0").toDoubleOrNull() ?: 0.0
                                if (coin in stable && bal > 0) totalUsd += bal
                            }
                        }
                    }
                }
            }

            totalUsd
        }
    }
}
