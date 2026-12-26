package lk.csetracker.pro

import com.google.common.truth.Truth.assertThat
import lk.csetracker.pro.domain.analysis.MarketAnalyzer
import lk.csetracker.pro.domain.math.TechnicalIndicators
import lk.csetracker.pro.domain.model.SwingTrend
import org.junit.Test
import kotlin.math.sin

class TechnicalIndicatorsParityTest {

    /**
     * Golden parity test against cse_predictor-72j6ds.py `analyze(prices, horizon=5)`
     * where prices = [100.0 + 4.0 * sin(i / 5.0) + 0.15 * i for i in range(100)].
     */
    @Test
    fun analyzeDaily_matchesPythonPredictorExactly() {
        val prices = List(100) { i -> 100.0 + 4.0 * sin(i / 5.0) + 0.15 * i }
        val a = MarketAnalyzer.analyzeDaily(prices, horizon = 5)

        assertThat(a.rsi).isWithin(1e-9).of(83.1455045971325)
        assertThat(a.macdLine.last()).isWithin(1e-9).of(1.7110814780541972)
        assertThat(a.macdSignal.last()).isWithin(1e-9).of(0.955695199775586)
        assertThat(a.macdHist).isWithin(1e-9).of(0.7553862782786112)
        assertThat(a.bb.lower).isWithin(1e-9).of(105.90934400197462)
        assertThat(a.bb.mid).isWithin(1e-9).of(111.94372911080563)
        assertThat(a.bb.upper).isWithin(1e-9).of(117.97811421963665)
        assertThat(a.vol).isWithin(1e-9).of(0.005148261332739552)
        assertThat(a.reversalThreshold).isWithin(1e-9).of(0.03453558691781791)
        assertThat(a.trend).isEqualTo(SwingTrend.UP)
        assertThat(a.bullScore).isWithin(1e-9).of(0.0)
        assertThat(a.bearScore).isWithin(1e-9).of(55.0)
        assertThat(a.ema20).isWithin(1e-9).of(113.32113757386867)
        assertThat(a.ema50Series.last()).isWithin(1e-9).of(111.00944645325956)
        assertThat(a.forecast[0].mid).isWithin(1e-9).of(117.06974189981023)
        assertThat(a.forecast[0].low).isWithin(1e-9).of(116.0725664116792)
        assertThat(a.forecast[0].high).isWithin(1e-9).of(118.06691738794125)
        assertThat(a.forecast[4].mid).isWithin(1e-9).of(118.98559783482465)
        assertThat(a.forecast[4].low).isWithin(1e-9).of(116.75584565786716)
        assertThat(a.forecast[4].high).isWithin(1e-9).of(121.21535001178214)
        assertThat(a.pivots).hasSize(6)
        assertThat(a.whyBull).isEmpty()
        assertThat(a.whyBear).containsExactly(
            "RSI overbought (83)",
            "price at/above upper Bollinger band",
            "bearish RSI divergence at last two highs"
        ).inOrder()
    }

    @Test
    fun rsiEdgeCases_flatGainOnlyLossOnly() {
        val flat = List(25) { 50.0 }
        assertThat(TechnicalIndicators.rsi(flat).last()).isWithin(1e-9).of(50.0)

        val gainOnly = List(25) { 10.0 + it }
        assertThat(TechnicalIndicators.rsi(gainOnly).last()).isWithin(1e-9).of(100.0)

        val lossOnly = List(25) { 100.0 - it }
        assertThat(TechnicalIndicators.rsi(lossOnly).last()).isWithin(1e-9).of(0.0)
    }

    @Test
    fun rollingBollinger_matchesPointBollingerAtTail() {
        val prices = List(60) { 100.0 + 3.0 * sin(it / 4.0) + 0.1 * it }
        val point = TechnicalIndicators.bollinger(prices, n = 20, k = 2.0)
        val (upper, lower) = TechnicalIndicators.rollingBollinger(prices, n = 20, k = 2.0)
        assertThat(upper.last()!!).isWithin(1e-6).of(point.upper)
        assertThat(lower.last()!!).isWithin(1e-6).of(point.lower)
        assertThat(upper[18]).isNull()
        assertThat(upper[19]).isNotNull()
    }

    @Test
    fun emptyAndShortInputs_doNotCrash() {
        assertThat(TechnicalIndicators.mean(emptyList())).isEqualTo(0.0)
        assertThat(TechnicalIndicators.std(emptyList())).isEqualTo(0.0)
        assertThat(TechnicalIndicators.ema(emptyList(), 10)).isEmpty()
        assertThat(TechnicalIndicators.ols(listOf(42.0)).slope).isEqualTo(0.0)
        assertThat(TechnicalIndicators.holt(listOf(10.0))).isEqualTo(10.0 to 0.0)
        assertThat(TechnicalIndicators.zigzag(emptyList(), 0.05).first).isEmpty()
        assertThat(TechnicalIndicators.quantile(emptyList(), 0.5)).isEqualTo(0.0)
    }
}
