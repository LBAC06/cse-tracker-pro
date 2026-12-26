package lk.csetracker.pro.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import lk.csetracker.pro.domain.model.AppResult
import lk.csetracker.pro.domain.model.CompanyInfo
import lk.csetracker.pro.domain.model.DailyClose
import lk.csetracker.pro.domain.model.IntradayTick
import lk.csetracker.pro.domain.model.MarketQuote
import lk.csetracker.pro.domain.time.ColomboTime
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Native OkHttp client for public Colombo Stock Exchange JSON endpoints.
 * Includes timeouts, retry with exponential backoff, response-size guards,
 * and defensive JSON parsing that handles null/missing/0 values accurately.
 */
class CseApiClient(
    private val client: OkHttpClient = defaultClient()
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    companion object {
        private const val BASE_URL = "https://www.cse.lk/api/"
        private const val MAX_RESPONSE_BYTES = 8L * 1024L * 1024L // 8 MB safety cap

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private suspend fun postJson(
        endpoint: String,
        formParams: Map<String, String> = emptyMap(),
        maxAttempts: Int = 3
    ): AppResult<JsonElement> = withContext(Dispatchers.IO) {
        val body = if (formParams.isEmpty()) {
            ByteArray(0).toRequestBody(null)
        } else {
            FormBody.Builder().apply {
                formParams.forEach { (k, v) -> add(k, v) }
            }.build()
        }
        val request = Request.Builder()
            .url(BASE_URL + endpoint)
            .header("User-Agent", "Mozilla/5.0 (Android) CseTrackerPro/2.0")
            .header("Accept", "application/json")
            .header("Origin", "https://www.cse.lk")
            .header("Referer", "https://www.cse.lk/")
            .post(body)
            .build()

        var lastError: Throwable? = null
        var backoffMs = 500L
        repeat(maxAttempts) { attempt ->
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val msg = "CSE API $endpoint returned HTTP ${response.code}"
                        if (response.code in 500..599 && attempt < maxAttempts - 1) {
                            lastError = IOException(msg)
                            delay(backoffMs)
                            backoffMs *= 2
                            return@use
                        }
                        return@withContext AppResult.Error(msg)
                    }
                    val respBody = response.body ?: return@withContext AppResult.Error("Empty body from $endpoint")
                    val len = respBody.contentLength()
                    if (len > MAX_RESPONSE_BYTES) {
                        return@withContext AppResult.Error("Response from $endpoint exceeded size limit")
                    }
                    val text = respBody.string()
                    if (text.isBlank()) {
                        return@withContext AppResult.Error("Blank response from $endpoint")
                    }
                    return@withContext AppResult.Success(json.parseToJsonElement(text))
                }
            } catch (e: Exception) {
                lastError = e
                if (attempt < maxAttempts - 1) {
                    delay(backoffMs)
                    backoffMs *= 2
                }
            }
        }
        AppResult.Error(
            message = lastError?.message ?: "Network error contacting CSE ($endpoint)",
            cause = lastError
        )
    }

    suspend fun fetchTradeSummary(): AppResult<List<MarketQuote>> {
        return when (val res = postJson("tradeSummary")) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val obj = res.data as? JsonObject
                    ?: return AppResult.Error("Unexpected tradeSummary payload format")
                val arr = obj["reqTradeSummery"] as? JsonArray
                    ?: obj["reqTradeSummary"] as? JsonArray
                    ?: return AppResult.Error("Missing reqTradeSummery in CSE response")
                val parsed = arr.mapNotNull { el ->
                    val r = el as? JsonObject ?: return@mapNotNull null
                    val symbol = r.str("symbol")?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    val price = r.dbl("price") ?: r.dbl("lastTradedPrice") ?: 0.0
                    if (!price.isFinite() || price <= 0.0) return@mapNotNull null
                    MarketQuote(
                        symbol = symbol,
                        name = r.str("name") ?: "",
                        price = price,
                        percentageChange = r.dbl("percentageChange") ?: r.dbl("changePercentage") ?: 0.0,
                        change = r.dbl("change") ?: 0.0,
                        previousClose = r.dbl("previousClose"),
                        high = r.dbl("high") ?: r.dbl("hiTrade"),
                        low = r.dbl("low") ?: r.dbl("lowTrade"),
                        turnover = r.dbl("turnover") ?: 0.0,
                        shareVolume = r.lng("sharevolume") ?: r.lng("shareVolume") ?: 0L,
                        tradeVolume = r.lng("tradevolume") ?: r.lng("tradeVolume") ?: 0L,
                        lastTradedTimeRaw = r.strAny("lastTradedTime", "lastTradeTime", "tradeTime", "tradeDateTime")
                    )
                }
                if (parsed.isEmpty()) {
                    AppResult.Error("CSE returned an empty quote snapshot; keeping last successful values.")
                } else {
                    AppResult.Success(parsed)
                }
            }
        }
    }

    suspend fun fetchCompanyInfo(symbol: String): AppResult<CompanyInfo> {
        return when (val res = postJson("companyInfoSummery", mapOf("symbol" to symbol))) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val root = res.data as? JsonObject
                    ?: return AppResult.Error("Unexpected companyInfoSummery format")
                val info = (root["reqSymbolInfo"] as? JsonObject) ?: root
                val stockId = info.strAny("id", "stockId")
                AppResult.Success(
                    CompanyInfo(
                        stockId = stockId,
                        symbol = (info.str("symbol") ?: symbol).uppercase(),
                        name = info.str("name"),
                        lastTradedPrice = info.dbl("lastTradedPrice"),
                        previousClose = info.dbl("previousClose"),
                        change = info.dbl("change"),
                        changePercentage = info.dbl("changePercentage"),
                        hiTrade = info.dbl("hiTrade"),
                        lowTrade = info.dbl("lowTrade"),
                        shareVolume = info.lng("shareVolume"),
                        tradeVolume = info.lng("tradeVolume"),
                        turnover = info.dbl("turnover"),
                        marketCap = info.dbl("marketCap"),
                        lastTradedTimeRaw = info.strAny("lastTradedTime", "lastTradeTime")
                    )
                )
            }
        }
    }

    suspend fun fetchDailyHistory(symbol: String, stockId: String?, period: String = "5"): AppResult<List<DailyClose>> {
        val attempts = buildList {
            if (!stockId.isNullOrBlank()) {
                add("companyChartDataByStock" to mapOf("stockId" to stockId, "period" to period))
                add("chartData" to mapOf("symbol" to symbol, "chartId" to stockId, "period" to period))
            }
            add("chartData" to mapOf("symbol" to symbol, "period" to period))
        }
        val errors = mutableListOf<String>()
        for ((ep, params) in attempts) {
            when (val res = postJson(ep, params, maxAttempts = 2)) {
                is AppResult.Error -> errors.add("$ep: ${res.message}")
                is AppResult.Success -> {
                    val rows = parseDailyRows(findChartRows(res.data))
                    if (rows.size >= 60) {
                        return AppResult.Success(rows)
                    } else {
                        errors.add("$ep returned only ${rows.size} daily bars")
                    }
                }
            }
        }
        return AppResult.Error(
            "Unable to download sufficient daily history for $symbol (${errors.joinToString("; ")})"
        )
    }

    suspend fun fetchIntradayTicks(stockId: String): AppResult<List<IntradayTick>> {
        if (stockId.isBlank()) return AppResult.Success(emptyList())
        return when (val res = postJson("companyChartDataByStock", mapOf("stockId" to stockId, "period" to "1"), maxAttempts = 2)) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val rows = (res.data as? JsonObject)?.get("chartData") as? JsonArray
                    ?: findChartRows(res.data)
                val out = mutableListOf<IntradayTick>()
                for (el in rows) {
                    val r = el as? JsonObject ?: continue
                    val rawTime = r.strAny("t", "timestamp", "time") ?: continue
                    val price = r.dblAny("p", "price", "lastTradedPrice") ?: continue
                    if (!price.isFinite() || price <= 0.0) continue
                    val dt = ColomboTime.parseExchangeDateTime(rawTime) ?: continue
                    val vol = (r.dblAny("q", "quantity", "volume") ?: 0.0).coerceAtLeast(0.0)
                    out.add(IntradayTick(dt, price, vol))
                }
                out.sortBy { it.dateTime.toInstant() }
                AppResult.Success(out)
            }
        }
    }

    private fun findChartRows(element: JsonElement, depth: Int = 0): JsonArray {
        if (depth > 4) return JsonArray(emptyList())
        if (element is JsonArray && element.isNotEmpty() && element.first() is JsonObject) {
            return element
        }
        if (element is JsonObject) {
            // Prefer well-known chart keys before scanning other fields
            for (preferred in listOf("chartData", "data", "reqChartData", "history")) {
                element[preferred]?.let { child ->
                    val found = findChartRows(child, depth + 1)
                    if (found.isNotEmpty()) return found
                }
            }
            for ((_, child) in element) {
                val found = findChartRows(child, depth + 1)
                if (found.isNotEmpty()) return found
            }
        }
        return JsonArray(emptyList())
    }

    private fun parseDailyRows(rows: JsonArray): List<DailyClose> {
        val byDate = sortedMapOf<LocalDate, Double>()
        for (el in rows) {
            val r = el as? JsonObject ?: continue
            val tRaw = r.strAny("t", "timestamp", "date", "time", "tradeDate") ?: continue
            val price = r.dblAny("p", "c", "close", "price", "lastTradedPrice") ?: continue
            if (!price.isFinite() || price <= 0.0) continue
            val date = ColomboTime.parseExchangeDate(tRaw) ?: continue
            byDate[date] = price
        }
        return byDate.map { (d, p) -> DailyClose(d, p) }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.strAny(vararg keys: String): String? {
        for (k in keys) {
            val v = this[k]
            if (v is JsonPrimitive && !v.contentOrNull.isNullOrBlank()) {
                return v.content
            }
        }
        return null
    }

    private fun JsonObject.dbl(key: String): Double? =
        (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }

    private fun JsonObject.dblAny(vararg keys: String): Double? {
        for (k in keys) {
            val v = dbl(k)
            if (v != null && v.isFinite()) return v
        }
        return null
    }

    private fun JsonObject.lng(key: String): Long? =
        (this[key] as? JsonPrimitive)?.let {
            it.longOrNull ?: it.doubleOrNull?.toLong() ?: it.contentOrNull?.toLongOrNull()
        }
}
