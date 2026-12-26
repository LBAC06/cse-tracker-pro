package lk.csetracker.pro.domain.model

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZonedDateTime

enum class TradeSide { BUY, SELL }

enum class FeeMode { WITH_FEES, WITHOUT_FEES }

enum class AlertOp { ABOVE, BELOW }

enum class SwingTrend { UP, DOWN, FLAT }

enum class Bias { BULLISH, BEARISH, MIXED }

enum class IntradayStatus { OK, INSUFFICIENT, UNAVAILABLE, ERROR }

enum class ScreenerSignal { BUY_WATCH, SELL_WATCH, BLOCKED, HOLD }

enum class ScreenerSort(val label: String) {
    ABS_CHANGE("Biggest movers"),
    GAINERS("Top gainers"),
    LOSERS("Top losers"),
    TURNOVER("Turnover"),
    VOLUME("Volume"),
    PRICE("Price"),
    SYMBOL("Symbol A–Z")
}

data class DailyClose(
    val date: LocalDate,
    val close: Double
)

data class IntradayTick(
    val dateTime: ZonedDateTime,
    val price: Double,
    val volume: Double
)

data class OhlcvBar(
    val timeIso: String,
    val start: ZonedDateTime,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val trades: Int
)

data class IntradayAnalysis(
    val status: IntradayStatus,
    val timeframe: String,
    val count: Int,
    val lastBar: String? = null,
    val lastClose: Double? = null,
    val changePct: Double? = null,
    val ema5: Double? = null,
    val ema20: Double? = null,
    val rsi14: Double? = null,
    val bias: Bias = Bias.MIXED,
    val bullScore: Int = 0,
    val bearScore: Int = 0,
    val reasons: List<String> = emptyList(),
    val bars: List<OhlcvBar> = emptyList(),
    val quality: String? = null,
    val message: String? = null
)

data class PivotPoint(
    val index: Int,
    val price: Double,
    val isHigh: Boolean
)

data class ForecastStep(
    val day: Int,
    val mid: Double,
    val low: Double,
    val high: Double
)

data class BollingerBands(
    val lower: Double,
    val mid: Double,
    val upper: Double
)

data class LegTiming(
    val since: Int,
    val typical: Double,
    val lo: Int,
    val hi: Int,
    val overdue: Boolean,
    val legs: Int
)

data class Verdict(
    val side: String,
    val score: Double,
    val level: String,
    val isBottom: Boolean
)

data class DailyAnalysis(
    val price: Double,
    val rsi: Double,
    val rsiSeries: List<Double>,
    val macdLine: List<Double>,
    val macdSignal: List<Double>,
    val macdHistSeries: List<Double>,
    val macdHist: Double,
    val bb: BollingerBands,
    val bbUpperSeries: List<Double?>,
    val bbLowerSeries: List<Double?>,
    val vol: Double,
    val trend: SwingTrend,
    val reversalThreshold: Double,
    val forecast: List<ForecastStep>,
    val bullScore: Double,
    val bearScore: Double,
    val whyBull: List<String>,
    val whyBear: List<String>,
    val timing: LegTiming?,
    val pivots: List<PivotPoint>,
    val ema20: Double,
    val ema20Series: List<Double>,
    val ema50Series: List<Double>,
    val verdict: Verdict
)

data class MarketQuote(
    val symbol: String,
    val name: String = "",
    val price: Double,
    val percentageChange: Double = 0.0,
    val change: Double = 0.0,
    val previousClose: Double? = null,
    val high: Double? = null,
    val low: Double? = null,
    val turnover: Double = 0.0,
    val shareVolume: Long = 0L,
    val tradeVolume: Long = 0L,
    val lastTradedTimeRaw: String? = null
)

data class CompanyInfo(
    val stockId: String? = null,
    val symbol: String = "",
    val name: String? = null,
    val lastTradedPrice: Double? = null,
    val previousClose: Double? = null,
    val change: Double? = null,
    val changePercentage: Double? = null,
    val hiTrade: Double? = null,
    val lowTrade: Double? = null,
    val shareVolume: Long? = null,
    val tradeVolume: Long? = null,
    val turnover: Double? = null,
    val marketCap: Double? = null,
    val lastTradedTimeRaw: String? = null
)

data class PredictionResult(
    val symbol: String,
    val lastBarDate: LocalDate,
    val closes: List<DailyClose>,
    val liveQuote: Double?,
    val quoteTimeRaw: String?,
    val daily: DailyAnalysis,
    val intraday15m: IntradayAnalysis,
    val intraday1h: IntradayAnalysis,
    val alignment: String,
    val dataQuality: List<String>,
    val aiFeedJson: String,
    val aiPrompt: String,
    val sourceLabel: String = "CSE Live",
    val fetchedAtEpochMs: Long = System.currentTimeMillis()
)

data class TradeRecord(
    val id: Long = 0L,
    val symbol: String,
    val side: TradeSide,
    val price: Double,
    val qty: Int,
    val dateTimeSlt: String,
    val note: String = ""
)

data class Position(
    val symbol: String,
    val qty: Int,
    val avgCost: Double,
    val realizedGross: Double,
    val realizedFees: Double,
    val oversoldQty: Int = 0
)

data class PositionHolding(
    val position: Position,
    val quote: MarketQuote?,
    val livePrice: Double?,
    val marketValue: Double?,
    val costBasis: Double,
    val avgCostWithBuyFee: Double,
    val breakEvenPrice: Double,
    val buyFee: Double,
    val sellFee: Double?,
    val totalFee: Double?,
    val grossPnl: Double?,
    val netPnl: Double?,
    val netPnlPct: Double?,
    val targetPrice: Double?,
    val targetEstimate: TargetEstimate?
)

data class TargetEstimate(
    val targetPrice: Double,
    val targetVsAvgPct: Double,
    val moveFromNowPct: Double?,
    val sellValue: Double,
    val buyFee: Double,
    val sellFee: Double,
    val totalFee: Double,
    val netProfit: Double,
    val netReturnPct: Double
)

data class PortfolioSummary(
    val holdings: List<PositionHolding>,
    val totalMarketValue: Double,
    val pricedCostBasis: Double,
    val unpricedCostBasis: Double,
    val pricedInvestedPlusBuyFee: Double,
    val grossUnrealizedPnl: Double,
    val grossUnrealizedPct: Double,
    val totalBuyFeesPriced: Double,
    val totalSellFeesPriced: Double,
    val totalFeesPriced: Double,
    val netUnrealizedPnl: Double,
    val netUnrealizedPct: Double,
    val realizedGross: Double,
    val realizedFees: Double,
    val realizedNet: Double,
    val totalTargetCount: Int,
    val totalTargetFees: Double,
    val totalTargetProfit: Double,
    val totalTargetReturnPct: Double,
    val feeLegFraction: Double
)

data class WatchItem(
    val id: Long = 0L,
    val symbol: String,
    val manualCost: Double?,
    val feeMode: FeeMode,
    val targetPct: Double?,
    val stopPct: Double?,
    val targetPrice: Double?,
    val stopPrice: Double?,
    val enabled: Boolean = true,
    val stateTarget: Boolean = false,
    val stateStop: Boolean = false,
    val stateUp: Boolean = false,
    val stateDown: Boolean = false
)

data class PriceAlert(
    val id: Long = 0L,
    val symbol: String,
    val op: AlertOp,
    val value: Double,
    val once: Boolean = true,
    val active: Boolean = true,
    val fired: Boolean = false,
    val createdSlt: String = "",
    val triggeredSlt: String = ""
)

data class AlertLogEntry(
    val id: Long = 0L,
    val timeSlt: String,
    val symbol: String,
    val kind: String,
    val text: String
)

data class BlockedStock(
    val symbol: String,
    val reason: String
)

data class GuardrailRule(
    val id: Long = 0L,
    val text: String
)

data class ScreenerRow(
    val quote: MarketQuote,
    val signal: ScreenerSignal,
    val isTrusted: Boolean,
    val isBlocked: Boolean
)

data class CsvParseResult(
    val rows: List<DailyClose>,
    val skippedRows: Int
)

@Serializable
data class AppSettings(
    val pollSec: Int = 15,
    val feeLegPct: Double = 1.12,
    val notifyEnabled: Boolean = true,
    val autoPollForeground: Boolean = true,
    val bgSyncEnabled: Boolean = false,
    val bgSyncIntervalMin: Int = 15,
    val minTurnover: Double = 500_000.0,
    val dipThresholdPct: Double = -2.0,
    val surgeThresholdPct: Double = 2.5,
    val trustedSymbols: Set<String> = DEFAULT_TRUSTED
) {
    val feeLegFraction: Double
        get() = (feeLegPct.coerceIn(0.0, 5.0)) / 100.0

    companion object {
        val DEFAULT_TRUSTED: Set<String> = setOf(
            "JKH.N0000", "COMB.N0000", "SAMP.N0000", "HNB.N0000", "DIAL.N0000",
            "LOLC.N0000", "MEL.N0000", "HAYL.N0000", "CTC.N0000", "CARS.N0000",
            "DIST.N0000", "RICH.N0000", "SUN.N0000", "CCS.N0000", "LIOC.N0000"
        )

        val DEFAULT_BLOCKED: List<BlockedStock> = listOf(
            BlockedStock(
                symbol = "PARQ.N0000",
                reason = "Example: thin liquidity / avoid low-turnover traps"
            )
        )

        val DEFAULT_RULES: List<String> = listOf(
            "Don't buy stocks on the 'Don't Ever Try To' list even if % drop looks tempting.",
            "Account for ~1.12% per-leg CSE/brokerage fees (~2.24% round-trip) before scalping small moves."
        )
    }
}

sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val message: String, val cause: Throwable? = null) : AppResult<Nothing>
}
