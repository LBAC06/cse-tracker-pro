package lk.csetracker.pro.domain.portfolio

import lk.csetracker.pro.domain.model.AlertLogEntry
import lk.csetracker.pro.domain.model.AlertOp
import lk.csetracker.pro.domain.model.FeeMode
import lk.csetracker.pro.domain.model.MarketQuote
import lk.csetracker.pro.domain.model.PortfolioSummary
import lk.csetracker.pro.domain.model.Position
import lk.csetracker.pro.domain.model.PositionHolding
import lk.csetracker.pro.domain.model.PriceAlert
import lk.csetracker.pro.domain.model.TargetEstimate
import lk.csetracker.pro.domain.model.TradeRecord
import lk.csetracker.pro.domain.model.TradeSide
import lk.csetracker.pro.domain.model.WatchItem
import lk.csetracker.pro.domain.time.ColomboTime
import kotlin.math.abs
import kotlin.math.min

/**
 * Single source of truth for CSE per-leg fee math, weighted-average positions,
 * realized P/L, target sell planning, and edge-triggered alert evaluation.
 * Fixes the split Python/JS logic discrepancy in cse_v2.py.
 */
object PortfolioCalculator {

    /** Net return % on total money spent: sell*(1-f) vs cost*(1+f). */
    fun netPct(price: Double, cost: Double, feeLeg: Double): Double {
        val spent = cost * (1.0 + feeLeg)
        return if (spent > 0.0) (price * (1.0 - feeLeg) - spent) / spent * 100.0 else 0.0
    }

    /** Break-even sell price such that sell*(1-f) == avg*(1+f). */
    fun breakEvenPrice(avgCost: Double, feeLeg: Double): Double {
        val denom = 1.0 - feeLeg
        return if (denom > 0.0) avgCost * (1.0 + feeLeg) / denom else avgCost
    }

    /** Chronological weighted-average position accounting with realized P/L & fees. */
    fun computePositions(trades: List<TradeRecord>, feeLeg: Double): Map<String, Position> {
        val sorted = trades.sortedWith(compareBy<TradeRecord> { it.dateTimeSlt }.thenBy { it.id })
        val acc = linkedMapOf<String, MutablePos>()

        for (t in sorted) {
            val sym = t.symbol.trim().uppercase()
            val c = acc.getOrPut(sym) { MutablePos() }
            if (t.side == TradeSide.BUY) {
                val totalCost = c.qty * c.avg + t.qty * t.price
                c.qty += t.qty
                c.avg = if (c.qty > 0) totalCost / c.qty else 0.0
            } else {
                val sellQty = min(t.qty, c.qty)
                if (t.qty > c.qty) {
                    c.oversoldQty += (t.qty - c.qty)
                }
                c.realizedGross += sellQty * (t.price - c.avg)
                c.realizedFees += (sellQty * t.price + sellQty * c.avg) * feeLeg
                c.qty -= sellQty
                if (c.qty == 0) c.avg = 0.0
            }
        }
        return acc.mapValues { (sym, p) ->
            Position(
                symbol = sym,
                qty = p.qty,
                avgCost = p.avg,
                realizedGross = p.realizedGross,
                realizedFees = p.realizedFees,
                oversoldQty = p.oversoldQty
            )
        }
    }

    private class MutablePos {
        var qty: Int = 0
        var avg: Double = 0.0
        var realizedGross: Double = 0.0
        var realizedFees: Double = 0.0
        var oversoldQty: Int = 0
    }

    fun computeTargetEstimate(
        qty: Int,
        avgCost: Double,
        livePrice: Double?,
        targetPrice: Double,
        feeLeg: Double
    ): TargetEstimate? {
        if (qty <= 0 || avgCost <= 0.0 || targetPrice <= 0.0) return null
        val costBasis = avgCost * qty
        val sellValue = targetPrice * qty
        val buyFee = costBasis * feeLeg
        val sellFee = sellValue * feeLeg
        val totalFee = buyFee + sellFee
        val netProfit = sellValue - costBasis - totalFee
        val spent = costBasis + buyFee
        val returnPct = if (spent > 0.0) netProfit / spent * 100.0 else 0.0
        val moveFromNow = if (livePrice != null && livePrice > 0.0) (targetPrice / livePrice - 1.0) * 100.0 else null
        return TargetEstimate(
            targetPrice = targetPrice,
            targetVsAvgPct = (targetPrice / avgCost - 1.0) * 100.0,
            moveFromNowPct = moveFromNow,
            sellValue = sellValue,
            buyFee = buyFee,
            sellFee = sellFee,
            totalFee = totalFee,
            netProfit = netProfit,
            netReturnPct = returnPct
        )
    }

    fun computeSummary(
        trades: List<TradeRecord>,
        quotes: Map<String, MarketQuote>,
        targets: Map<String, Double>,
        feeLeg: Double
    ): PortfolioSummary {
        val positions = computePositions(trades, feeLeg)
        var realizedGross = 0.0
        var realizedFees = 0.0
        val holdings = mutableListOf<PositionHolding>()

        for (pos in positions.values) {
            realizedGross += pos.realizedGross
            realizedFees += pos.realizedFees
            if (pos.qty <= 0) continue

            val quote = quotes[pos.symbol]?.takeIf { it.price > 0.0 }
            val live = quote?.price
            val costBasis = pos.avgCost * pos.qty
            val buyFee = costBasis * feeLeg
            val marketValue = live?.let { it * pos.qty }
            val sellFee = marketValue?.let { it * feeLeg }
            val totalFee = sellFee?.let { buyFee + it }
            val grossPnl = marketValue?.let { it - costBasis }
            val netPnl = if (marketValue != null && totalFee != null) marketValue - costBasis - totalFee else null
            val netPnlPct = live?.let { netPct(it, pos.avgCost, feeLeg) }
            val targetPrice = targets[pos.symbol]?.takeIf { it > 0.0 }
            val targetEstimate = targetPrice?.let {
                computeTargetEstimate(pos.qty, pos.avgCost, live, it, feeLeg)
            }

            holdings.add(
                PositionHolding(
                    position = pos,
                    quote = quote,
                    livePrice = live,
                    marketValue = marketValue,
                    costBasis = costBasis,
                    avgCostWithBuyFee = pos.avgCost * (1.0 + feeLeg),
                    breakEvenPrice = breakEvenPrice(pos.avgCost, feeLeg),
                    buyFee = buyFee,
                    sellFee = sellFee,
                    totalFee = totalFee,
                    grossPnl = grossPnl,
                    netPnl = netPnl,
                    netPnlPct = netPnlPct,
                    targetPrice = targetPrice,
                    targetEstimate = targetEstimate
                )
            )
        }

        holdings.sortByDescending { it.marketValue ?: it.costBasis }

        val priced = holdings.filter { it.livePrice != null }
        val unpriced = holdings.filter { it.livePrice == null }
        val totalMv = priced.sumOf { it.marketValue ?: 0.0 }
        val pricedCost = priced.sumOf { it.costBasis }
        val unpricedCost = unpriced.sumOf { it.costBasis }
        val totalBuyFee = priced.sumOf { it.buyFee }
        val totalSellFee = priced.sumOf { it.sellFee ?: 0.0 }
        val totalFee = totalBuyFee + totalSellFee
        val spent = pricedCost + totalBuyFee
        val grossUn = priced.sumOf { it.grossPnl ?: 0.0 }
        val netUn = grossUn - totalFee

        val targeted = holdings.mapNotNull { it.targetEstimate }
        val tFees = targeted.sumOf { it.totalFee }
        val tProfit = targeted.sumOf { it.netProfit }
        val tSpent = holdings.filter { it.targetEstimate != null }.sumOf { it.costBasis + it.buyFee }

        return PortfolioSummary(
            holdings = holdings,
            totalMarketValue = totalMv,
            pricedCostBasis = pricedCost,
            unpricedCostBasis = unpricedCost,
            pricedInvestedPlusBuyFee = spent,
            grossUnrealizedPnl = grossUn,
            grossUnrealizedPct = if (pricedCost > 0.0) grossUn / pricedCost * 100.0 else 0.0,
            totalBuyFeesPriced = totalBuyFee,
            totalSellFeesPriced = totalSellFee,
            totalFeesPriced = totalFee,
            netUnrealizedPnl = netUn,
            netUnrealizedPct = if (spent > 0.0) netUn / spent * 100.0 else 0.0,
            realizedGross = realizedGross,
            realizedFees = realizedFees,
            realizedNet = realizedGross - realizedFees,
            totalTargetCount = targeted.size,
            totalTargetFees = tFees,
            totalTargetProfit = tProfit,
            totalTargetReturnPct = if (tSpent > 0.0) tProfit / tSpent * 100.0 else 0.0,
            feeLegFraction = feeLeg
        )
    }

    data class AlertEvaluationResult(
        val updatedWatches: List<WatchItem>,
        val updatedPriceAlerts: List<PriceAlert>,
        val newLogs: List<AlertLogEntry>
    )

    /**
     * Pure edge-triggered alert evaluator. Only returns watches/alerts that actually changed,
     * eliminating cse_v2.py's bug of writing the entire JSON store every 15s poll.
     */
    fun evaluateAlerts(
        watches: List<WatchItem>,
        priceAlerts: List<PriceAlert>,
        positions: Map<String, Position>,
        quotes: Map<String, MarketQuote>,
        feeLeg: Double,
        timestampSlt: String = ColomboTime.nowStamp()
    ): AlertEvaluationResult {
        val changedWatches = mutableListOf<WatchItem>()
        val changedAlerts = mutableListOf<PriceAlert>()
        val newLogs = mutableListOf<AlertLogEntry>()

        for (w in watches) {
            if (!w.enabled) continue
            val price = quotes[w.symbol]?.price ?: continue
            if (price <= 0.0) continue

            val cost = w.manualCost?.takeIf { it > 0.0 } ?: positions[w.symbol]?.avgCost ?: 0.0
            var nextTarget = w.stateTarget
            var nextStop = w.stateStop
            var nextUp = w.stateUp
            var nextDown = w.stateDown

            if (cost > 0.0) {
                val withFee = w.feeMode == FeeMode.WITH_FEES
                val pct = if (withFee) netPct(price, cost, feeLeg) else (price - cost) / cost * 100.0
                val lab = if (withFee) "net" else "gross"
                w.targetPct?.let { target ->
                    val ok = pct >= target
                    if (ok && !w.stateTarget) {
                        newLogs.add(
                            AlertLogEntry(
                                timeSlt = timestampSlt,
                                symbol = w.symbol,
                                kind = "target",
                                text = "${w.symbol} TARGET hit: ${"%+.2f".format(pct)}% $lab (price ${"%.2f".format(price)}, avg ${"%.2f".format(cost)})"
                            )
                        )
                    }
                    nextTarget = ok
                }
                w.stopPct?.let { stop ->
                    val ok = pct <= -abs(stop)
                    if (ok && !w.stateStop) {
                        newLogs.add(
                            AlertLogEntry(
                                timeSlt = timestampSlt,
                                symbol = w.symbol,
                                kind = "stop",
                                text = "${w.symbol} STOP hit: ${"%+.2f".format(pct)}% $lab (price ${"%.2f".format(price)}, avg ${"%.2f".format(cost)})"
                            )
                        )
                    }
                    nextStop = ok
                }
            }
            w.targetPrice?.let { tp ->
                val ok = price >= tp
                if (ok && !w.stateUp) {
                    newLogs.add(
                        AlertLogEntry(
                            timeSlt = timestampSlt,
                            symbol = w.symbol,
                            kind = "up",
                            text = "${w.symbol} reached ${"%.2f".format(price)} (target price ${"%.2f".format(tp)})"
                        )
                    )
                }
                nextUp = ok
            }
            w.stopPrice?.let { sp ->
                val ok = price <= sp
                if (ok && !w.stateDown) {
                    newLogs.add(
                        AlertLogEntry(
                            timeSlt = timestampSlt,
                            symbol = w.symbol,
                            kind = "down",
                            text = "${w.symbol} fell to ${"%.2f".format(price)} (stop price ${"%.2f".format(sp)})"
                        )
                    )
                }
                nextDown = ok
            }

            if (nextTarget != w.stateTarget || nextStop != w.stateStop || nextUp != w.stateUp || nextDown != w.stateDown) {
                changedWatches.add(
                    w.copy(
                        stateTarget = nextTarget,
                        stateStop = nextStop,
                        stateUp = nextUp,
                        stateDown = nextDown
                    )
                )
            }
        }

        for (a in priceAlerts) {
            if (!a.active) continue
            val price = quotes[a.symbol]?.price ?: continue
            if (price <= 0.0) continue

            val isAbove = a.op == AlertOp.ABOVE
            val hit = if (isAbove) price >= a.value else price <= a.value
            var nextActive = a.active
            var nextTriggered = a.triggeredSlt
            if (hit && !a.fired) {
                val verb = if (isAbove) "rose to" else "fell to"
                val opWord = if (isAbove) "above" else "below"
                newLogs.add(
                    AlertLogEntry(
                        timeSlt = timestampSlt,
                        symbol = a.symbol,
                        kind = "price",
                        text = "${a.symbol} $verb ${"%.2f".format(price)} (your alert: $opWord ${"%.2f".format(a.value)})"
                    )
                )
                nextTriggered = timestampSlt
                if (a.once) nextActive = false
            }
            if (hit != a.fired || nextActive != a.active || nextTriggered != a.triggeredSlt) {
                changedAlerts.add(
                    a.copy(
                        active = nextActive,
                        fired = hit,
                        triggeredSlt = nextTriggered
                    )
                )
            }
        }

        return AlertEvaluationResult(changedWatches, changedAlerts, newLogs)
    }
}
