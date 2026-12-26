package lk.csetracker.pro.domain.math

import lk.csetracker.pro.domain.model.BollingerBands
import lk.csetracker.pro.domain.model.DailyClose
import lk.csetracker.pro.domain.model.PivotPoint
import java.time.LocalDate
import java.util.Random
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin port of cse_predictor.py mathematical primitives with bounds safety
 * and O(n) rolling series helpers.
 */
object TechnicalIndicators {

    fun mean(x: List<Double>): Double {
        if (x.isEmpty()) return 0.0
        var sum = 0.0
        for (v in x) sum += v
        return sum / x.size
    }

    /** Standard deviation; sample=true uses ddof=1, otherwise population ddof=0. */
    fun std(x: List<Double>, sample: Boolean = true): Double {
        if (x.isEmpty()) return 0.0
        val m = mean(x)
        var acc = 0.0
        for (v in x) {
            val diff = v - m
            acc += diff * diff
        }
        val denom = if (sample && x.size > 1) x.size - 1 else x.size
        return sqrt(acc / max(1, denom))
    }

    fun ema(x: List<Double>, n: Int): List<Double> {
        if (x.isEmpty()) return emptyList()
        require(n > 0) { "EMA period must be > 0" }
        val alpha = 2.0 / (n + 1.0)
        val out = ArrayList<Double>(x.size)
        out.add(x[0])
        for (i in 1 until x.size) {
            out.add(alpha * x[i] + (1.0 - alpha) * out[i - 1])
        }
        return out
    }

    /** Wilder RSI. Flat periods return 50.0; gain-only periods return 100.0; loss-only return 0.0. */
    fun rsi(x: List<Double>, n: Int = 14): List<Double> {
        val out = MutableList(x.size) { 50.0 }
        if (x.size <= n || n <= 0) return out
        val gains = DoubleArray(x.size - 1)
        val losses = DoubleArray(x.size - 1)
        for (i in 1 until x.size) {
            val delta = x[i] - x[i - 1]
            gains[i - 1] = max(delta, 0.0)
            losses[i - 1] = max(-delta, 0.0)
        }
        var ag = 0.0
        var al = 0.0
        for (i in 0 until n) {
            ag += gains[i]
            al += losses[i]
        }
        ag /= n
        al /= n

        fun value(g: Double, loss: Double): Double = when {
            g == 0.0 && loss == 0.0 -> 50.0
            loss == 0.0 -> 100.0
            g == 0.0 -> 0.0
            else -> 100.0 - 100.0 / (1.0 + (g / loss))
        }

        out[n] = value(ag, al)
        for (i in (n + 1) until x.size) {
            ag = (ag * (n - 1) + gains[i - 1]) / n
            al = (al * (n - 1) + losses[i - 1]) / n
            out[i] = value(ag, al)
        }
        return out
    }

    data class MacdResult(
        val line: List<Double>,
        val signal: List<Double>,
        val histogram: List<Double>
    )

    fun macd(x: List<Double>): MacdResult {
        if (x.isEmpty()) return MacdResult(emptyList(), emptyList(), emptyList())
        val e12 = ema(x, 12)
        val e26 = ema(x, 26)
        val line = List(x.size) { i -> e12[i] - e26[i] }
        val signal = ema(line, 9)
        val hist = List(x.size) { i -> line[i] - signal[i] }
        return MacdResult(line, signal, hist)
    }

    /** Conventional Bollinger Bands using population standard deviation (ddof=0). */
    fun bollinger(x: List<Double>, n: Int = 20, k: Double = 2.0): BollingerBands {
        if (x.isEmpty()) return BollingerBands(0.0, 0.0, 0.0)
        val window = if (x.size > n) x.subList(x.size - n, x.size) else x
        val m = mean(window)
        val s = std(window, sample = false)
        return BollingerBands(m - k * s, m, m + k * s)
    }

    /**
     * O(n) rolling Bollinger Bands (ddof=0) for charting, fixing the O(n*window) Python loop.
     */
    fun rollingBollinger(x: List<Double>, n: Int = 20, k: Double = 2.0): Pair<List<Double?>, List<Double?>> {
        val upper = MutableList<Double?>(x.size) { null }
        val lower = MutableList<Double?>(x.size) { null }
        if (x.size < n || n <= 0) return upper to lower
        var sum = 0.0
        var sumSq = 0.0
        for (i in x.indices) {
            val v = x[i]
            sum += v
            sumSq += v * v
            if (i >= n) {
                val old = x[i - n]
                sum -= old
                sumSq -= old * old
            }
            if (i >= n - 1) {
                val m = sum / n
                val variance = max(0.0, (sumSq / n) - (m * m))
                val s = sqrt(variance)
                upper[i] = m + k * s
                lower[i] = m - k * s
            }
        }
        return upper to lower
    }

    data class OlsResult(val slope: Double, val intercept: Double, val residualStd: Double)

    /** Ordinary least squares of y vs 0..n-1 plus sample residual std. */
    fun ols(y: List<Double>): OlsResult {
        val n = y.size
        if (n < 2) return OlsResult(0.0, y.firstOrNull() ?: 0.0, 0.0)
        val xm = (n - 1) / 2.0
        val ym = mean(y)
        var sxx = 0.0
        var sxy = 0.0
        for (i in 0 until n) {
            val dx = i - xm
            sxx += dx * dx
            sxy += dx * (y[i] - ym)
        }
        if (sxx == 0.0) return OlsResult(0.0, ym, 0.0)
        val b = sxy / sxx
        val a = ym - b * xm
        val residuals = List(n) { i -> y[i] - (a + b * i) }
        return OlsResult(b, a, std(residuals, sample = true))
    }

    /** Holt double exponential smoothing returning (level, trend). */
    fun holt(x: List<Double>, alpha: Double = 0.3, beta: Double = 0.1): Pair<Double, Double> {
        if (x.isEmpty()) return 0.0 to 0.0
        if (x.size == 1) return x[0] to 0.0
        var lvl = x[0]
        var tr = x[1] - x[0]
        for (i in 1 until x.size) {
            val v = x[i]
            val prev = lvl
            lvl = alpha * v + (1.0 - alpha) * (lvl + tr)
            tr = beta * (lvl - prev) + (1.0 - beta) * tr
        }
        return lvl to tr
    }

    /** Confirmed swing pivots with reversal >= thr (fraction). Returns (pivots, direction: 1, -1, or 0). */
    fun zigzag(x: List<Double>, thr: Double): Pair<List<PivotPoint>, Int> {
        if (x.isEmpty()) return emptyList<PivotPoint>() to 0
        val piv = mutableListOf<PivotPoint>()
        var d = 0
        var hi = x[0]
        var lo = x[0]
        var hiIdx = 0
        var loIdx = 0
        for (i in x.indices) {
            val v = x[i]
            if (v > hi) {
                hi = v
                hiIdx = i
            }
            if (v < lo) {
                lo = v
                loIdx = i
            }
            if (d >= 0 && v <= hi * (1.0 - thr) && (d == 1 || hiIdx > loIdx)) {
                piv.add(PivotPoint(hiIdx, hi, isHigh = true))
                d = -1
                lo = v
                loIdx = i
            } else if (d <= 0 && v >= lo * (1.0 + thr) && (d == -1 || loIdx > hiIdx)) {
                piv.add(PivotPoint(loIdx, lo, isHigh = false))
                d = 1
                hi = v
                hiIdx = i
            }
        }
        return piv to d
    }

    fun quantile(values: List<Double>, q: Double): Double {
        if (values.isEmpty()) return 0.0
        val s = values.sorted()
        val k = (s.size - 1) * q.coerceIn(0.0, 1.0)
        val f = k.toInt()
        return s[f] + (s[min(f + 1, s.size - 1)] - s[f]) * (k - f)
    }

    /**
     * O(n) rolling 30-day sample volatility percentile vs history.
     * Fixes the O(n * 30) recomputation in Python's AIFeed._vol_percentile.
     */
    fun volatilityPercentile(returns: List<Double>, window: Int = 30): Double? {
        if (returns.size < 90 || window <= 1) return null
        val vols = ArrayList<Double>(returns.size - window + 1)
        for (end in window..returns.size) {
            val slice = returns.subList(end - window, end)
            vols.add(std(slice, sample = true))
        }
        if (vols.isEmpty()) return null
        val current = vols.last()
        val countLe = vols.count { it <= current }
        return ((100.0 * countLe / vols.size) * 10.0).toLong() / 10.0
    }

    /** Deterministic offline synthetic daily closes matching demo_history(500, seed=7). */
    fun demoHistory(n: Int = 500, seed: Long = 7L, endDate: LocalDate = LocalDate.now()): List<DailyClose> {
        val rng = Random(seed)
        var p = 100.0
        val start = endDate.minusDays(n.toLong())
        return List(n) { i ->
            val drift = 0.0015 * sin(i / 14.0)
            val shock = rng.nextGaussian() * 0.012
            p *= exp(drift + shock)
            val rounded = kotlin.math.round(p * 100.0) / 100.0
            DailyClose(date = start.plusDays(i.toLong()), close = rounded)
        }
    }
}
