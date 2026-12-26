package lk.csetracker.pro.domain.analysis

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import lk.csetracker.pro.domain.math.TechnicalIndicators
import lk.csetracker.pro.domain.model.Bias
import lk.csetracker.pro.domain.model.CompanyInfo
import lk.csetracker.pro.domain.model.DailyAnalysis
import lk.csetracker.pro.domain.model.DailyClose
import lk.csetracker.pro.domain.model.ForecastStep
import lk.csetracker.pro.domain.model.IntradayAnalysis
import lk.csetracker.pro.domain.model.IntradayStatus
import lk.csetracker.pro.domain.model.IntradayTick
import lk.csetracker.pro.domain.model.LegTiming
import lk.csetracker.pro.domain.model.OhlcvBar
import lk.csetracker.pro.domain.model.SwingTrend
import lk.csetracker.pro.domain.model.Verdict
import lk.csetracker.pro.domain.time.ColomboTime
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

object MarketAnalyzer {

    private val prettyJson = Json { prettyPrint = true }

    private val LIMITS = listOf(
        "Price-only data: no fundamentals, news, dividends, rights issues or index context.",
        "Scores are rule counts (0-100), not backtested probabilities.",
        "Forecast is a smoothed-trend extrapolation with a volatility band; it is not a prediction of events.",
        "History parser currently uses closing prices only; OHLC candles and historical volume are unavailable.",
        "Market-open status is an approximate weekday schedule; exchange holidays are not modelled.",
        "Quote freshness cannot be confirmed unless the API supplies a trade/quote timestamp."
    )

    fun roundTo(value: Double, decimals: Int): Double {
        if (!value.isFinite()) return 0.0
        val factor = Math.pow(10.0, decimals.toDouble())
        return round(value * factor) / factor
    }

    /** Aggregate CSE intraday ticks into session-anchored OHLCV bars (09:30–14:30 SLT). */
    fun aggregateIntradayBars(
        ticks: List<IntradayTick>,
        minutes: Int = 15,
        nowSlt: ZonedDateTime = ColomboTime.now()
    ): List<OhlcvBar> {
        require(minutes == 15 || minutes == 60) { "Only 15- and 60-minute bars are supported." }
        val sortedTicks = ticks.sortedBy { it.dateTime.toInstant() }
        val buckets = linkedMapOf<ZonedDateTime, MutableBar>()

        for (tick in sortedTicks) {
            val dt = tick.dateTime.withZoneSameInstant(ColomboTime.ZONE)
            val minuteOfDay = dt.hour * 60 + dt.minute
            if (minuteOfDay < ColomboTime.SESSION_OPEN_MIN || minuteOfDay >= ColomboTime.SESSION_CLOSE_MIN) {
                continue
            }
            val slot = (minuteOfDay - ColomboTime.SESSION_OPEN_MIN) / minutes
            val startMinute = ColomboTime.SESSION_OPEN_MIN + slot * minutes
            val start = dt.toLocalDate()
                .atTime(startMinute / 60, startMinute % 60, 0, 0)
                .atZone(ColomboTime.ZONE)
            val existing = buckets[start]
            if (existing == null) {
                buckets[start] = MutableBar(
                    start = start,
                    open = tick.price,
                    high = tick.price,
                    low = tick.price,
                    close = tick.price,
                    volume = max(0.0, tick.volume),
                    trades = 1
                )
            } else {
                existing.high = max(existing.high, tick.price)
                existing.low = min(existing.low, tick.price)
                existing.close = tick.price
                existing.volume += max(0.0, tick.volume)
                existing.trades += 1
            }
        }

        val completed = mutableListOf<OhlcvBar>()
        for (b in buckets.values.sortedBy { it.start.toInstant() }) {
            val end = b.start.plusMinutes(minutes.toLong())
            if (b.start.toLocalDate().isBefore(nowSlt.toLocalDate()) || !end.isAfter(nowSlt)) {
                completed.add(
                    OhlcvBar(
                        timeIso = b.start.toOffsetDateTime().toString(),
                        start = b.start,
                        open = b.open,
                        high = b.high,
                        low = b.low,
                        close = b.close,
                        volume = b.volume,
                        trades = b.trades
                    )
                )
            }
        }
        return completed
    }

    private class MutableBar(
        val start: ZonedDateTime,
        val open: Double,
        var high: Double,
        var low: Double,
        var close: Double,
        var volume: Double,
        var trades: Int
    )

    fun analyzeIntraday(bars: List<OhlcvBar>, timeframe: String): IntradayAnalysis {
        val closes = bars.map { it.close }
        val minimum = if (timeframe == "15m") 3 else 2
        if (closes.size < minimum) {
            return IntradayAnalysis(
                status = IntradayStatus.INSUFFICIENT,
                timeframe = timeframe,
                count = bars.size,
                bars = bars,
                message = "Need at least $minimum completed $timeframe bars; received ${bars.size}."
            )
        }
        val e5 = TechnicalIndicators.ema(closes, 5)
        val e20 = TechnicalIndicators.ema(closes, 20)
        val recent = closes.takeLast(min(6, closes.size))
        val slope = if (recent.first() != 0.0) {
            (recent.last() - recent.first()) / recent.first() * 100.0
        } else 0.0
        val rsiSeries = TechnicalIndicators.rsi(closes)
        var bull = 0
        var bear = 0
        val reasons = mutableListOf<String>()

        if (e5.last() > e20.last()) {
            bull += 1
            reasons.add("EMA5 above EMA20")
        } else if (e5.last() < e20.last()) {
            bear += 1
            reasons.add("EMA5 below EMA20")
        }
        if (slope > 0.05) {
            bull += 1
            reasons.add("recent closes rising")
        } else if (slope < -0.05) {
            bear += 1
            reasons.add("recent closes falling")
        }
        if (closes.size > 14 && rsiSeries.last() < 35.0) {
            bull += 1
            reasons.add("RSI in low zone")
        } else if (closes.size > 14 && rsiSeries.last() > 65.0) {
            bear += 1
            reasons.add("RSI in high zone")
        }

        val bias = when {
            bull > bear -> Bias.BULLISH
            bear > bull -> Bias.BEARISH
            else -> Bias.MIXED
        }
        val changePct = if (closes.first() != 0.0) (closes.last() / closes.first() - 1.0) * 100.0 else 0.0

        return IntradayAnalysis(
            status = IntradayStatus.OK,
            timeframe = timeframe,
            count = bars.size,
            lastBar = bars.last().timeIso,
            lastClose = roundTo(closes.last(), 2),
            changePct = roundTo(changePct, 2),
            ema5 = roundTo(e5.last(), 3),
            ema20 = roundTo(e20.last(), 3),
            rsi14 = if (closes.size > 14) roundTo(rsiSeries.last(), 1) else null,
            bias = bias,
            bullScore = bull,
            bearScore = bear,
            reasons = reasons,
            bars = bars,
            quality = "LIMITED: today's intraday history only; short sample"
        )
    }

    /** Exact Kotlin port of cse_predictor.py `analyze(p, horizon=5)`. */
    fun analyzeDaily(prices: List<Double>, horizon: Int = 5): DailyAnalysis {
        require(prices.size >= 60) { "Need at least 60 valid daily closes; received ${prices.size}." }
        require(prices.all { it.isFinite() && it > 0.0 }) { "Prices must all be finite positive numbers." }
        require(horizon >= 1) { "Horizon must be at least 1." }

        val n = prices.size
        val returns = List(n - 1) { i -> ln(prices[i + 1] / prices[i]) }
        val vol = TechnicalIndicators.std(returns.takeLast(30), sample = true)
        val r = TechnicalIndicators.rsi(prices)
        val macd = TechnicalIndicators.macd(prices)
        val bb = TechnicalIndicators.bollinger(prices)
        val (bbUpperSeries, bbLowerSeries) = TechnicalIndicators.rollingBollinger(prices)
        val e5 = TechnicalIndicators.ema(prices, 5)
        val e20 = TechnicalIndicators.ema(prices, 20)
        val e50 = TechnicalIndicators.ema(prices, 50)
        val sShort = TechnicalIndicators.ols(prices.takeLast(10).map(::ln)).slope
        val sLong = TechnicalIndicators.ols(prices.takeLast(40).map(::ln)).slope

        // Forecast = 50/50 blend of Holt trend and log-OLS(20) extrapolation
        val (lvl, tr) = TechnicalIndicators.holt(prices)
        val (b, a, _) = TechnicalIndicators.ols(prices.takeLast(20).map(::ln))
        val forecast = List(horizon) { idx ->
            val h = idx + 1
            val fH = lvl + h * tr
            val fO = exp(a + b * (19 + h))
            val f = 0.5 * fH + 0.5 * fO
            val band = 1.64 * vol * sqrt(h.toDouble()) * prices.last()
            ForecastStep(day = h, mid = f, low = f - band, high = f + band)
        }

        // Swing structure
        val thr = max(0.025, min(0.12, 3.0 * vol * sqrt(5.0)))
        val (pivots, d) = TechnicalIndicators.zigzag(prices, thr)

        var bull = 0.0
        var bear = 0.0
        val whyBull = mutableListOf<String>()
        val whyBear = mutableListOf<String>()

        fun addBull(pts: Double, msg: String) {
            bull += pts
            whyBull.add(msg)
        }

        fun addBear(pts: Double, msg: String) {
            bear += pts
            whyBear.add(msg)
        }

        val lastRsi = r[n - 1]
        val prevRsi = r[n - 2]
        val prev2Rsi = r[n - 3]
        if (lastRsi < 30.0) addBull(2.0, "RSI oversold (${round(lastRsi).toInt()})")
        if (lastRsi > 70.0) addBear(2.0, "RSI overbought (${round(lastRsi).toInt()})")
        if ((prevRsi < 35.0 && lastRsi >= 35.0) || (prev2Rsi < prevRsi && prevRsi < lastRsi && lastRsi < 40.0)) {
            addBull(1.0, "RSI turning up from low zone")
        }
        if ((prevRsi > 65.0 && lastRsi <= 65.0) || (prev2Rsi > prevRsi && prevRsi > lastRsi && lastRsi > 60.0)) {
            addBear(1.0, "RSI turning down from high zone")
        }

        if (prices.last() <= bb.lower) addBull(1.5, "price at/below lower Bollinger band")
        if (prices.last() >= bb.upper) addBear(1.5, "price at/above upper Bollinger band")

        val ml = macd.line
        val ms = macd.signal
        val mh = macd.histogram
        if (ml[n - 2] < ms[n - 2] && ml[n - 1] >= ms[n - 1]) addBull(2.0, "MACD bullish cross")
        if (ml[n - 2] > ms[n - 2] && ml[n - 1] <= ms[n - 1]) addBear(2.0, "MACD bearish cross")
        if (mh[n - 1] < 0.0 && mh[n - 1] > mh[n - 2] && mh[n - 2] > mh[n - 3]) {
            addBull(1.0, "MACD histogram rising (selling fading)")
        }
        if (mh[n - 1] > 0.0 && mh[n - 1] < mh[n - 2] && mh[n - 2] < mh[n - 3]) {
            addBear(1.0, "MACD histogram falling (buying fading)")
        }

        if (sLong < 0.0 && sShort > 0.0) addBull(1.5, "short-term slope turned up against down-trend")
        if (sLong > 0.0 && sShort < 0.0) addBear(1.5, "short-term slope turned down against up-trend")

        if (prices[n - 2] < e5[n - 2] && prices[n - 1] >= e5[n - 1] && prices[n - 1] < e20[n - 1]) {
            addBull(1.0, "price reclaimed EMA5")
        }
        if (prices[n - 2] > e5[n - 2] && prices[n - 1] <= e5[n - 1] && prices[n - 1] > e20[n - 1]) {
            addBear(1.0, "price lost EMA5")
        }

        val lows = pivots.filter { !it.isHigh }.takeLast(2)
        val highs = pivots.filter { it.isHigh }.takeLast(2)
        if (lows.size == 2 && lows[1].price < lows[0].price && r[lows[1].index] > r[lows[0].index]) {
            addBull(2.0, "bullish RSI divergence at last two lows")
        }
        if (highs.size == 2 && highs[1].price > highs[0].price && r[highs[1].index] < r[highs[0].index]) {
            addBear(2.0, "bearish RSI divergence at last two highs")
        }

        val bullScore = min(100.0, bull / 10.0 * 100.0)
        val bearScore = min(100.0, bear / 10.0 * 100.0)

        var timing: LegTiming? = null
        if (pivots.size >= 4) {
            val legStartIsHigh = d != 1 // matches Python: "L" if d == 1 else "H"
            val durs = mutableListOf<Double>()
            for (i in 0 until pivots.size - 1) {
                if (pivots[i].isHigh == legStartIsHigh) {
                    durs.add((pivots[i + 1].index - pivots[i].index).toDouble())
                }
            }
            if (durs.isNotEmpty()) {
                val since = n - 1 - pivots.last().index
                val q1 = TechnicalIndicators.quantile(durs, 0.25)
                val q2 = TechnicalIndicators.quantile(durs, 0.50)
                val q3 = TechnicalIndicators.quantile(durs, 0.75)
                timing = LegTiming(
                    since = since,
                    typical = q2,
                    lo = max(0, round(q1 - since).toInt()),
                    hi = max(0, round(q3 - since).toInt()),
                    overdue = since > q3,
                    legs = durs.size
                )
            }
        }

        val trend = when (d) {
            1 -> SwingTrend.UP
            -1 -> SwingTrend.DOWN
            else -> SwingTrend.FLAT
        }
        val verdict = verdict(bullScore, bearScore)

        return DailyAnalysis(
            price = prices.last(),
            rsi = lastRsi,
            rsiSeries = r,
            macdLine = ml,
            macdSignal = ms,
            macdHistSeries = mh,
            macdHist = mh.last(),
            bb = bb,
            bbUpperSeries = bbUpperSeries,
            bbLowerSeries = bbLowerSeries,
            vol = vol,
            trend = trend,
            reversalThreshold = thr,
            forecast = forecast,
            bullScore = bullScore,
            bearScore = bearScore,
            whyBull = whyBull,
            whyBear = whyBear,
            timing = timing,
            pivots = pivots,
            ema20 = e20.last(),
            ema20Series = e20,
            ema50Series = e50,
            verdict = verdict
        )
    }

    fun verdict(bullScore: Double, bearScore: Double): Verdict {
        val isBottom = bullScore >= bearScore
        val side = if (isBottom) "BOTTOM (up-turn)" else "TOP (down-turn)"
        val sc = if (isBottom) bullScore else bearScore
        val lvl = when {
            sc >= 60.0 -> "HIGH"
            sc >= 35.0 -> "MODERATE"
            else -> "LOW"
        }
        return Verdict(side = side, score = sc, level = lvl, isBottom = isBottom)
    }

    fun computeAlignment(
        dailyTrend: SwingTrend,
        intraday1h: IntradayAnalysis,
        intraday15m: IntradayAnalysis
    ): String {
        val dailyBias = when (dailyTrend) {
            SwingTrend.UP -> Bias.BULLISH
            SwingTrend.DOWN -> Bias.BEARISH
            SwingTrend.FLAT -> Bias.MIXED
        }
        val b1h = if (intraday1h.status == IntradayStatus.OK) intraday1h.bias else null
        val b15 = if (intraday15m.status == IntradayStatus.OK) intraday15m.bias else null
        val validBiases = listOfNotNull(dailyBias, b1h, b15).filter { it == Bias.BULLISH || it == Bias.BEARISH }
        return when {
            validBiases.size < 3 -> "PARTIAL - intraday data insufficient"
            validBiases.all { it == Bias.BULLISH } -> "ALIGNED BULLISH"
            validBiases.all { it == Bias.BEARISH } -> "ALIGNED BEARISH"
            else -> "MIXED - timeframes disagree"
        }
    }

    fun evaluateDataQuality(
        rows: List<DailyClose>,
        nowSlt: ZonedDateTime = ColomboTime.now()
    ): List<String> {
        val warnings = mutableListOf<String>()
        val n = rows.size
        if (n < 120) {
            warnings.add("Only $n daily bars; long-horizon statistics are unreliable.")
        }
        if (rows.isNotEmpty()) {
            val ageDays = ChronoUnit.DAYS.between(rows.last().date, nowSlt.toLocalDate())
            if (ageDays > 5) {
                warnings.add("Latest completed bar is $ageDays calendar days old.")
            }
            if (ageDays == 0L) {
                warnings.add("Latest bar is dated today; verify that it is a completed daily candle.")
            }
        }
        val startDiff = max(1, n - 30)
        if (n > startDiff) {
            val diffs = (startDiff until n).map { i -> rows[i].close - rows[i - 1].close }
            val flatRatio = diffs.count { it == 0.0 }.toDouble() / diffs.size
            if (flatRatio > 0.3) {
                warnings.add("Over 30% of recent sessions had no price change: likely thin trading, indicators are noisy.")
            }
        }
        val tailDates = rows.takeLast(120).map { it.date }
        val hasGap = tailDates.zipWithNext().any { (a, b) -> ChronoUnit.DAYS.between(a, b) > 10 }
        if (hasGap) {
            warnings.add("Gap of more than 10 days in recent history; data may be missing.")
        }
        if (!ColomboTime.isMarketOpen(nowSlt)) {
            warnings.add("Market is outside the approximate weekday session; quote freshness is not verified.")
        }
        return warnings
    }

    fun buildAiFeedJson(
        symbol: String,
        rows: List<DailyClose>,
        analysis: DailyAnalysis,
        info: CompanyInfo?,
        lookback: Int = 60,
        nowSlt: ZonedDateTime = ColomboTime.now()
    ): String {
        val p = rows.map { it.close }
        val last252 = p.takeLast(252)
        val hi = last252.maxOrNull() ?: p.last()
        val lo = last252.minOrNull() ?: p.last()
        val returns = (1 until p.size).map { i -> ln(p[i] / p[i - 1]) }
        val volPctile = TechnicalIndicators.volatilityPercentile(returns)
        val quality = evaluateDataQuality(rows, nowSlt)

        fun chg(k: Int): Double? =
            if (p.size > k && p[p.size - 1 - k] > 0.0) {
                roundTo((p.last() / p[p.size - 1 - k] - 1.0) * 100.0, 2)
            } else null

        val pivotsJson = buildJsonArray {
            analysis.pivots.takeLast(8).forEach { piv ->
                add(buildJsonObject {
                    put("date", rows[piv.index].date.toString())
                    put("price", roundTo(piv.price, 2))
                    put("type", if (piv.isHigh) "high" else "low")
                })
            }
        }

        val currentLegJson = analysis.pivots.lastOrNull()?.let { piv ->
            buildJsonObject {
                put("started_at", rows[piv.index].date.toString())
                put("from_price", roundTo(piv.price, 2))
                put("bars_old", p.size - 1 - piv.index)
                put("move_pct", roundTo((p.last() / piv.price - 1.0) * 100.0, 2))
            }
        } ?: JsonNull

        val timingJson = analysis.timing?.let { t ->
            buildJsonObject {
                put("since", t.since)
                put("typical", t.typical)
                put("lo", t.lo)
                put("hi", t.hi)
                put("overdue", t.overdue)
                put("legs", t.legs)
            }
        } ?: JsonNull

        val quoteJson = buildJsonObject {
            info?.name?.let { put("name", it) }
            if (!info?.symbol.isNullOrBlank()) put("symbol", info!!.symbol)
            info?.lastTradedPrice?.let { put("lastTradedPrice", it) }
            info?.previousClose?.let { put("previousClose", it) }
            info?.change?.let { put("change", it) }
            info?.changePercentage?.let { put("changePercentage", it) }
            info?.hiTrade?.let { put("hiTrade", it) }
            info?.lowTrade?.let { put("lowTrade", it) }
            info?.shareVolume?.let { put("shareVolume", it) }
            info?.tradeVolume?.let { put("tradeVolume", it) }
            info?.turnover?.let { put("turnover", it) }
            info?.marketCap?.let { put("marketCap", it) }
        }

        val bbWidth = analysis.bb.upper - analysis.bb.lower
        val root: JsonObject = buildJsonObject {
            put("meta", buildJsonObject {
                put("schema", "cse-feed/1")
                put("symbol", symbol)
                put("generated_utc", Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
                put("first_bar", rows.first().date.toString())
                put("last_bar", rows.last().date.toString())
                put("last_completed_session", rows.last().date.toString())
                put("exchange_timezone", "Asia/Colombo")
                put("bars", p.size)
                put("market_open_now", ColomboTime.isMarketOpen(nowSlt))
                put("quote_live_status", "UNVERIFIED: API quote timestamp is not available")
                put("bar_size", "1D")
            })
            put("quote", quoteJson)
            put("price", buildJsonObject {
                put("last", roundTo(p.last(), 2))
                put("change_pct", buildJsonObject {
                    chg(1)?.let { put("1d", it) } ?: put("1d", JsonNull)
                    chg(5)?.let { put("5d", it) } ?: put("5d", JsonNull)
                    chg(20)?.let { put("20d", it) } ?: put("20d", JsonNull)
                    chg(60)?.let { put("60d", it) } ?: put("60d", JsonNull)
                })
                put("range_252", buildJsonObject {
                    put("high", roundTo(hi, 2))
                    put("low", roundTo(lo, 2))
                    put("pct_below_high", roundTo((p.last() / hi - 1.0) * 100.0, 2))
                    put("pct_above_low", roundTo((p.last() / lo - 1.0) * 100.0, 2))
                })
            })
            put("indicators", buildJsonObject {
                put("rsi14", roundTo(analysis.rsi, 1))
                put("macd_hist", roundTo(analysis.macdHist, 4))
                put("ema20", roundTo(analysis.ema20, 2))
                put("price_vs_ema20_pct", roundTo((p.last() / analysis.ema20 - 1.0) * 100.0, 2))
                put("bollinger", buildJsonObject {
                    put("lower", roundTo(analysis.bb.lower, 2))
                    put("mid", roundTo(analysis.bb.mid, 2))
                    put("upper", roundTo(analysis.bb.upper, 2))
                    if (bbWidth > 0.0) {
                        put("position_0_1", roundTo((p.last() - analysis.bb.lower) / bbWidth, 2))
                    } else {
                        put("position_0_1", JsonNull)
                    }
                })
                put("daily_vol_pct", roundTo(analysis.vol * 100.0, 2))
                put("annualised_vol_pct", roundTo(analysis.vol * sqrt(250.0) * 100.0, 1))
                volPctile?.let { put("vol_percentile_vs_history", it) } ?: put("vol_percentile_vs_history", JsonNull)
            })
            put("structure", buildJsonObject {
                put("swing_trend", analysis.trend.name)
                put("reversal_threshold_pct", roundTo(analysis.reversalThreshold * 100.0, 1))
                put("recent_pivots", pivotsJson)
                put("current_leg", currentLegJson)
                put("timing", timingJson)
            })
            put("signals", buildJsonObject {
                put("bottom_score", round(analysis.bullScore).toInt())
                put("top_score", round(analysis.bearScore).toInt())
                put("dominant", buildJsonObject {
                    put("side", analysis.verdict.side)
                    put("score", round(analysis.verdict.score).toInt())
                    put("level", analysis.verdict.level)
                })
                put("bottom_reasons", JsonArray(analysis.whyBull.map(::JsonPrimitive)))
                put("top_reasons", JsonArray(analysis.whyBear.map(::JsonPrimitive)))
            })
            put("forecast", buildJsonObject {
                put("method", "0.5*Holt + 0.5*log-OLS(20); band = 1.64*daily_vol*sqrt(h)")
                put("steps", buildJsonArray {
                    analysis.forecast.forEach { step ->
                        add(buildJsonObject {
                            put("day", step.day)
                            put("mid", roundTo(step.mid, 2))
                            put("low", roundTo(step.low, 2))
                            put("high", roundTo(step.high, 2))
                        })
                    }
                })
            })
            put("recent_closes", buildJsonArray {
                rows.takeLast(lookback).forEach { r ->
                    add(buildJsonArray {
                        add(JsonPrimitive(r.date.toString()))
                        add(JsonPrimitive(r.close))
                    })
                }
            })
            put("data_quality", JsonArray(quality.map(::JsonPrimitive)))
            put("limitations", JsonArray(LIMITS.map(::JsonPrimitive)))
        }
        return prettyJson.encodeToString(JsonObject.serializer(), root)
    }

    fun buildAiPrompt(
        feedJson: String,
        alignment: String,
        intraday15m: IntradayAnalysis,
        intraday1h: IntradayAnalysis,
        question: String = "Assess the current setup: is the trend more likely to continue or turn, and what would change your view?"
    ): String {
        val intradaySummary = buildJsonObject {
            put("alignment", alignment)
            put("15m", intradayToJson(intraday15m))
            put("1h", intradayToJson(intraday1h))
        }
        return buildString {
            appendLine("You are a cautious market analyst. Below is a machine-generated data feed for one Colombo Stock Exchange stock, produced by pure-math indicators (no ML).")
            appendLine()
            appendLine("RULES")
            appendLine("- Use only the data in the feed. Do not invent news, fundamentals, or prices.")
            appendLine("- Turnover scores are heuristic rule counts, NOT probabilities.")
            appendLine("- Treat price.last as the last historical daily close, not a live quote.")
            appendLine("- Treat quote.lastTradedPrice as unverified freshness unless a timestamp is supplied.")
            appendLine("- Respect data_quality and limitations; say how they weaken your conclusions.")
            appendLine("- This is analysis, not financial advice.")
            appendLine()
            appendLine("TASK")
            appendLine(question)
            appendLine()
            appendLine("OUTPUT FORMAT")
            appendLine("1) Bias and confidence (low/medium/high) 2) Key price levels 3) Bull and bear scenarios, each with an invalidation level 4) Extra data you would need to be more certain")
            appendLine()
            appendLine("FEED (JSON)")
            appendLine("```json")
            appendLine(feedJson)
            appendLine("```")
            appendLine()
            appendLine("INTRADAY TIMEFRAME DATA (CSE period=1 trade ticks aggregated locally into completed 15m and 1h bars; today's session only):")
            appendLine(prettyJson.encodeToString(JsonObject.serializer(), intradaySummary))
        }
    }

    private fun intradayToJson(a: IntradayAnalysis): JsonObject = buildJsonObject {
        put("status", a.status.name)
        put("timeframe", a.timeframe)
        put("count", a.count)
        a.lastBar?.let { put("last_bar", it) }
        a.lastClose?.let { put("last_close", it) }
        a.changePct?.let { put("change_pct", it) }
        a.ema5?.let { put("ema5", it) }
        a.ema20?.let { put("ema20", it) }
        a.rsi14?.let { put("rsi14", it) }
        if (a.status == IntradayStatus.OK) {
            put("bias", a.bias.name)
            put("bull_score", a.bullScore)
            put("bear_score", a.bearScore)
            put("reasons", JsonArray(a.reasons.map(::JsonPrimitive)))
            a.quality?.let { put("quality", it) }
        }
        a.message?.let { put("message", it) }
    }
}
