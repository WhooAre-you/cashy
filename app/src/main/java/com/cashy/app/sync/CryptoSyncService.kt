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
                json.getJSONObject("rates").getDouble("EGP")
            }
        }
    }

    private fun getBinanceServerTime(): Long {
        return runCatching {
            val req = Request.Builder().url("https://api.binance.com/api/v3/time").build()
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    JSONObject(res.body?.string() ?: "{}").optLong("serverTime", System.currentTimeMillis())
                } else System.currentTimeMillis()
            }
        }.getOrDefault(System.currentTimeMillis())
    }

    private fun getBybitServerTimeMs(): Long {
        return runCatching {
            val req = Request.Builder().url("https://api.bybit.com/v5/market/time").build()
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    val json = JSONObject(res.body?.string() ?: "{}")
                    val nano = json.optJSONObject("result")?.optString("timeNano")?.toLongOrNull()
                    if (nano != null && nano > 0) nano / 1_000_000L else System.currentTimeMillis()
                } else System.currentTimeMillis()
            }
        }.getOrDefault(System.currentTimeMillis())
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
            val btcUsd = priceMap["BTCUSDT"] ?: 0.0
            val serverTs = getBinanceServerTime()

            // 1. Try unified wallet/balance endpoint (Spot + Funding + Earn + Margin + Futures in BTC)
            if (btcUsd > 0.0) {
                val query = "timestamp=$serverTs&recvWindow=20000"
                val sig = hmacSha256Hex(apiSecret, query)
                val walletReq = Request.Builder()
                    .url("https://api.binance.com/sapi/v1/asset/wallet/balance?$query&signature=$sig")
                    .header("X-MBX-APIKEY", apiKey)
                    .build()

                val unifiedUsd = runCatching {
                    client.newCall(walletReq).execute().use { res ->
                        if (!res.isSuccessful) error("HTTP ${res.code}")
                        val arr = JSONArray(res.body?.string() ?: "[]")
                        var totalBtc = 0.0
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            if (obj.optBoolean("activate", true)) {
                                totalBtc += obj.optString("balance", "0").toDoubleOrNull() ?: 0.0
                            }
                        }
                        totalBtc * btcUsd
                    }
                }.getOrNull()

                if (unifiedUsd != null) {
                    return@runCatching unifiedUsd
                }
            }

            // 2. Fallback to Spot /api/v3/account
            val stableCoins = setOf("USD", "USDT", "USDC", "BUSD", "FDUSD", "TUSD", "DAI", "USDD", "PYUSD")
            val ts2 = getBinanceServerTime()
            val query2 = "timestamp=$ts2&recvWindow=20000"
            val sig2 = hmacSha256Hex(apiSecret, query2)
            val accReq = Request.Builder()
                .url("https://api.binance.com/api/v3/account?$query2&signature=$sig2")
                .header("X-MBX-APIKEY", apiKey)
                .build()

            client.newCall(accReq).execute().use { res ->
                val bodyStr = res.body?.string() ?: ""
                if (!res.isSuccessful) {
                    val msg = runCatching { JSONObject(bodyStr).optString("msg") }.getOrDefault("")
                    error("Binance خطأ (${res.code}): $msg")
                }
                val json = JSONObject(bodyStr)
                val balances = json.getJSONArray("balances")
                var totalUsd = 0.0
                for (i in 0 until balances.length()) {
                    val b = balances.getJSONObject(i)
                    val asset = b.getString("asset")
                    val qty = (b.getString("free").toDoubleOrNull() ?: 0.0) +
                        (b.getString("locked").toDoubleOrNull() ?: 0.0)
                    if (qty <= 0.0) continue
                    totalUsd += if (asset in stableCoins) qty else qty * (priceMap["${asset}USDT"] ?: 0.0)
                }
                totalUsd
            }
        }
    }

    suspend fun fetchBybitUsd(apiKey: String, apiSecret: String): Result<Double> = withContext(Dispatchers.IO) {
        runCatching {
            val priceMap = mutableMapOf<String, Double>()
            runCatching {
                val tReq = Request.Builder().url("https://api.bybit.com/v5/market/tickers?category=spot").build()
                client.newCall(tReq).execute().use { res ->
                    if (res.isSuccessful) {
                        val list = JSONObject(res.body?.string() ?: "{}")
                            .optJSONObject("result")?.optJSONArray("list") ?: JSONArray()
                        for (i in 0 until list.length()) {
                            val o = list.getJSONObject(i)
                            priceMap[o.optString("symbol")] = o.optString("lastPrice").toDoubleOrNull() ?: 0.0
                        }
                    }
                }
            }

            var totalUsd = 0.0
            var anySuccess = false
            var lastError = ""
            val serverTs = getBybitServerTimeMs()
            val recvWindow = "20000"

            // 1. Unified Trading Account
            runCatching {
                val ts = serverTs.toString()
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
                    val bodyStr = res.body?.string() ?: "{}"
                    if (!res.isSuccessful) error("Bybit HTTP ${res.code}")
                    val json = JSONObject(bodyStr)
                    if (json.optInt("retCode", -1) != 0) error(json.optString("retMsg"))
                    anySuccess = true
                    val list = json.getJSONObject("result").getJSONArray("list")
                    if (list.length() > 0) {
                        val acc = list.getJSONObject(0)
                        val eq = acc.optString("totalEquity", "0").toDoubleOrNull() ?: 0.0
                        if (eq > 0.0) {
                            totalUsd += eq
                        } else {
                            val coins = acc.optJSONArray("coin") ?: JSONArray()
                            for (i in 0 until coins.length()) {
                                totalUsd += coins.getJSONObject(i).optString("usdValue", "0").toDoubleOrNull() ?: 0.0
                            }
                        }
                    }
                }
            }.onFailure { lastError = it.message ?: "UNIFIED error" }

            val stable = setOf("USD", "USDT", "USDC", "DAI", "USDE", "USDD", "PYUSD", "TUSD")

            // 2. Funding Account (all coins + USD)
            runCatching {
                val ts = getBybitServerTimeMs().toString()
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
                    val bodyStr = res.body?.string() ?: "{}"
                    if (!res.isSuccessful) error("Bybit FUND HTTP ${res.code}")
                    val json = JSONObject(bodyStr)
                    if (json.optInt("retCode", -1) != 0) error(json.optString("retMsg"))
                    anySuccess = true
                    val coins = json.getJSONObject("result").optJSONArray("balance") ?: JSONArray()
                    for (i in 0 until coins.length()) {
                        val c = coins.getJSONObject(i)
                        val coin = c.optString("coin", "")
                        val bal = c.optString("walletBalance", "0").toDoubleOrNull() ?: 0.0
                        if (bal <= 0.0) continue
                        totalUsd += if (coin in stable) bal else bal * (priceMap["${coin}USDT"] ?: 0.0)
                    }
                }
            }.onFailure { if (lastError.isBlank()) lastError = it.message ?: "FUND error" }

            // 3. Bybit Earn (FlexibleSaving)
            runCatching {
                val ts = getBybitServerTimeMs().toString()
                val query = "category=FlexibleSaving"
                val sig = hmacSha256Hex(apiSecret, "$ts$apiKey$recvWindow$query")
                val req = Request.Builder()
                    .url("https://api.bybit.com/v5/earn/position?$query")
                    .header("X-BAPI-API-KEY", apiKey)
                    .header("X-BAPI-SIGN", sig)
                    .header("X-BAPI-TIMESTAMP", ts)
                    .header("X-BAPI-RECV-WINDOW", recvWindow)
                    .build()
                client.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        val json = JSONObject(res.body?.string() ?: "{}")
                        if (json.optInt("retCode", -1) == 0) {
                            val list = json.getJSONObject("result").optJSONArray("list") ?: JSONArray()
                            for (i in 0 until list.length()) {
                                val item = list.getJSONObject(i)
                                val coin = item.optString("coin", "")
                                val amt = item.optString("amount", "0").toDoubleOrNull() ?: 0.0
                                if (amt <= 0.0) continue
                                totalUsd += if (coin in stable) amt else amt * (priceMap["${coin}USDT"] ?: 0.0)
                            }
                        }
                    }
                }
            }

            if (!anySuccess) error("Bybit خطأ: $lastError")
            totalUsd
        }
    }
}
