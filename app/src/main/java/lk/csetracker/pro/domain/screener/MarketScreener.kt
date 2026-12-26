package lk.csetracker.pro.domain.screener

import lk.csetracker.pro.domain.model.AppSettings
import lk.csetracker.pro.domain.model.MarketQuote
import lk.csetracker.pro.domain.model.ScreenerRow
import lk.csetracker.pro.domain.model.ScreenerSignal
import lk.csetracker.pro.domain.model.ScreenerSort
import kotlin.math.abs

object MarketScreener {

    fun filterAndSort(
        quotes: List<MarketQuote>,
        blockedSymbols: Set<String>,
        settings: AppSettings,
        trustedOnly: Boolean,
        ideasOnly: Boolean,
        query: String,
        sort: ScreenerSort
    ): List<ScreenerRow> {
        val q = query.trim().uppercase()
        val filtered = quotes.mapNotNull { quote ->
            if (quote.price <= 0.0) return@mapNotNull null
            val sym = quote.symbol.uppercase()
            val isTrusted = sym in settings.trustedSymbols
            val isBlocked = sym in blockedSymbols

            if (q.isNotEmpty() && !sym.contains(q) && !quote.name.uppercase().contains(q)) {
                return@mapNotNull null
            }

            if (ideasOnly) {
                if (!isTrusted || isBlocked || quote.turnover < settings.minTurnover) return@mapNotNull null
                val signal = when {
                    quote.percentageChange <= settings.dipThresholdPct -> ScreenerSignal.BUY_WATCH
                    quote.percentageChange >= settings.surgeThresholdPct -> ScreenerSignal.SELL_WATCH
                    else -> return@mapNotNull null
                }
                return@mapNotNull ScreenerRow(quote, signal, isTrusted = true, isBlocked = false)
            }

            if (trustedOnly && !isTrusted) return@mapNotNull null
            if (!trustedOnly && quote.turnover < settings.minTurnover) return@mapNotNull null

            val signal = when {
                isBlocked -> ScreenerSignal.BLOCKED
                quote.percentageChange <= settings.dipThresholdPct && quote.turnover >= settings.minTurnover ->
                    ScreenerSignal.BUY_WATCH
                quote.percentageChange >= settings.surgeThresholdPct && quote.turnover >= settings.minTurnover ->
                    ScreenerSignal.SELL_WATCH
                else -> ScreenerSignal.HOLD
            }
            ScreenerRow(quote, signal, isTrusted, isBlocked)
        }

        return when (sort) {
            ScreenerSort.ABS_CHANGE -> filtered.sortedByDescending { abs(it.quote.percentageChange) }
            ScreenerSort.GAINERS -> filtered.sortedByDescending { it.quote.percentageChange }
            ScreenerSort.LOSERS -> filtered.sortedBy { it.quote.percentageChange }
            ScreenerSort.TURNOVER -> filtered.sortedByDescending { it.quote.turnover }
            ScreenerSort.VOLUME -> filtered.sortedByDescending { it.quote.shareVolume }
            ScreenerSort.PRICE -> filtered.sortedByDescending { it.quote.price }
            ScreenerSort.SYMBOL -> filtered.sortedBy { it.quote.symbol }
        }
    }
}
