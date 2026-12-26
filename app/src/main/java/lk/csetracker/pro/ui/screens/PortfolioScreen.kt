package lk.csetracker.pro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lk.csetracker.pro.domain.model.PositionHolding
import lk.csetracker.pro.domain.time.ColomboTime
import lk.csetracker.pro.ui.components.AccentCard
import lk.csetracker.pro.ui.components.AllocationBar
import lk.csetracker.pro.ui.components.EmptyStateCard
import lk.csetracker.pro.ui.components.MetricTile
import lk.csetracker.pro.ui.components.SectionHeader
import lk.csetracker.pro.ui.components.SubtleDivider
import lk.csetracker.pro.ui.components.TagBadge
import lk.csetracker.pro.ui.components.cseTextFieldColors
import lk.csetracker.pro.ui.format.Formatters
import lk.csetracker.pro.ui.state.MainUiState
import lk.csetracker.pro.ui.theme.CseColors

@Composable
fun PortfolioScreen(
    state: MainUiState,
    onSetTarget: (symbol: String, rawPrice: String) -> Unit,
    onQuickWatch: (symbol: String) -> Unit,
    onAnalyzeSymbol: (symbol: String) -> Unit,
    onShareSummary: () -> Unit,
    onGoToTrades: () -> Unit
) {
    val p = state.portfolio
    val feePctLabel = Formatters.feePctClean(state.settings.feeLegPct)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (p.holdings.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.AccountBalanceWallet,
                    title = "No open positions",
                    message = "Log a BUY trade in the Trades tab and your live valuation, break-even prices, per-leg fees, and target sell plan appear here.",
                    action = {
                        Button(onClick = onGoToTrades) {
                            Text("Add first trade")
                        }
                    }
                )
            }
            if (p.realizedGross != 0.0 || p.realizedFees != 0.0) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = "Realized P/L (net)",
                            value = Formatters.signedMoney(p.realizedNet),
                            valueColor = if (p.realizedNet >= 0) CseColors.Up else CseColors.Down,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "Realized fees paid",
                            value = "LKR ${Formatters.fmt2(p.realizedFees)}",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            return@LazyColumn
        }

        // KPI Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "Market value",
                        value = "LKR ${Formatters.fmt2(p.totalMarketValue)}",
                        subtitle = "${p.holdings.size} open position${if (p.holdings.size > 1) "s" else ""}",
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Invested + buy fees",
                        value = if (p.pricedInvestedPlusBuyFee > 0) "LKR ${Formatters.fmt2(p.pricedInvestedPlusBuyFee)}" else "Unavailable",
                        subtitle = if (p.unpricedCostBasis > 0) "Unpriced: ${Formatters.fmt2(p.unpricedCostBasis)}" else null,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "Gross P/L (before fees)",
                        value = if (p.pricedCostBasis > 0) Formatters.signedMoney(p.grossUnrealizedPnl) else "Unavailable",
                        valueColor = if (p.grossUnrealizedPnl >= 0) CseColors.Up else CseColors.Down,
                        subtitle = if (p.pricedCostBasis > 0) Formatters.signedPct(p.grossUnrealizedPct) else null,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Net P/L (after fees)",
                        value = if (p.pricedInvestedPlusBuyFee > 0) Formatters.signedMoney(p.netUnrealizedPnl) else "Unavailable",
                        valueColor = if (p.netUnrealizedPnl >= 0) CseColors.Up else CseColors.Down,
                        subtitle = if (p.pricedInvestedPlusBuyFee > 0) Formatters.signedPct(p.netUnrealizedPct) else null,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "Total fees (buy + sell)",
                        value = if (p.pricedCostBasis > 0) "LKR ${Formatters.fmt2(p.totalFeesPriced)}" else "Unavailable",
                        subtitle = "Buy ${Formatters.fmt0(p.totalBuyFeesPriced)} · Sell ${Formatters.fmt0(p.totalSellFeesPriced)}",
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Realized P/L (net)",
                        value = Formatters.signedMoney(p.realizedNet),
                        valueColor = if (p.realizedNet >= 0) CseColors.Up else CseColors.Down,
                        subtitle = "Fees: ${Formatters.fmt2(p.realizedFees)}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Fee note & allocation bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val pricedWeights = p.holdings.mapNotNull { it.marketValue?.takeIf { mv -> mv > 0.0 } }
                if (pricedWeights.isNotEmpty()) {
                    AllocationBar(weights = pricedWeights)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Fee $feePctLabel% per leg (charged on both buy & sell).",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onShareSummary, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Outlined.Share,
                            contentDescription = "Share portfolio summary",
                            tint = CseColors.Accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Target plan summary banner if any targets are set
        if (p.totalTargetCount > 0) {
            item {
                AccentCard(accentColor = if (p.totalTargetProfit >= 0) CseColors.Up else CseColors.Down) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Target Sell Plan (${p.totalTargetCount} stock${if (p.totalTargetCount > 1) "s" else ""})",
                                style = MaterialTheme.typography.labelMedium,
                                color = CseColors.Accent
                            )
                            Text(
                                text = "Est. total fees: LKR ${Formatters.fmt2(p.totalTargetFees)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "LKR ${Formatters.signedMoney(p.totalTargetProfit)}",
                                color = if (p.totalTargetProfit >= 0) CseColors.Up else CseColors.Down,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = Formatters.signedPct(p.totalTargetReturnPct),
                                color = if (p.totalTargetProfit >= 0) CseColors.Up else CseColors.Down,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(title = "Holdings & Target Sell Plan")
        }

        itemsIndexed(p.holdings, key = { _, item -> item.position.symbol }) { idx, holding ->
            HoldingCard(
                holding = holding,
                dotColor = CseColors.AllocationPalette[idx % CseColors.AllocationPalette.size],
                quoteStatus = state.quoteStatus,
                updatedDisplay = state.updatedDisplay,
                onSetTarget = onSetTarget,
                onQuickWatch = onQuickWatch,
                onAnalyzeSymbol = onAnalyzeSymbol
            )
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun HoldingCard(
    holding: PositionHolding,
    dotColor: androidx.compose.ui.graphics.Color,
    quoteStatus: String,
    updatedDisplay: String?,
    onSetTarget: (String, String) -> Unit,
    onQuickWatch: (String) -> Unit,
    onAnalyzeSymbol: (String) -> Unit
) {
    val pos = holding.position
    var targetDraft by remember(pos.symbol) {
        mutableStateOf(holding.targetPrice?.let { Formatters.f2(it) } ?: "")
    }
    LaunchedEffect(holding.targetPrice) {
        val current = holding.targetPrice?.let { Formatters.f2(it) } ?: ""
        if (targetDraft.isEmpty() && current.isNotEmpty()) {
            targetDraft = current
        }
    }

    val accent = when {
        holding.netPnl == null -> CseColors.Line
        holding.netPnl >= 0 -> CseColors.Up
        else -> CseColors.Down
    }

    AccentCard(accentColor = accent) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(Modifier.width(6.dp))
                Text(pos.symbol, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = CseColors.Text)
                Spacer(Modifier.width(8.dp))
                TagBadge(
                    text = if (holding.livePrice != null) "LIVE" else "NO PRICE",
                    color = if (holding.livePrice != null) CseColors.Up else CseColors.Warn
                )
            }
            Text(
                text = holding.livePrice?.let { "LKR ${Formatters.f2(it)}" } ?: "—",
                fontWeight = FontWeight.Bold,
                color = CseColors.Text
            )
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = "Qty ${pos.qty} · Avg ${Formatters.f2(pos.avgCost)} · Avg+fee ${Formatters.f2(holding.avgCostWithBuyFee)} · Break-even ${Formatters.f2(holding.breakEvenPrice)}",
            style = MaterialTheme.typography.bodySmall
        )
        if (pos.oversoldQty > 0) {
            Text(
                text = "Note: ${pos.oversoldQty} oversold shares recorded in trade history.",
                color = CseColors.Warn,
                fontSize = 11.sp
            )
        }

        Spacer(Modifier.height(3.dp))
        if (holding.livePrice != null && holding.netPnl != null && holding.totalFee != null && holding.grossPnl != null) {
            val timeNote = ColomboTime.formatQuoteTime(holding.quote?.lastTradedTimeRaw, quoteStatus, updatedDisplay)
            Text(
                text = "Value ${Formatters.fmt2(holding.marketValue ?: 0.0)} · Fees ${Formatters.fmt2(holding.totalFee)} (B ${Formatters.fmt0(holding.buyFee)} + S ${Formatters.fmt0(holding.sellFee ?: 0.0)})",
                style = MaterialTheme.typography.bodySmall
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Net: ${Formatters.signedMoney(holding.netPnl)} (${Formatters.signedPct(holding.netPnlPct ?: 0.0)})",
                    color = if (holding.netPnl >= 0) CseColors.Up else CseColors.Down,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Text(
                    text = "Gross: ${Formatters.signedMoney(holding.grossPnl)}",
                    color = CseColors.Muted,
                    fontSize = 12.sp
                )
            }
            Text(text = timeNote, style = MaterialTheme.typography.labelSmall, color = CseColors.Muted)
        } else {
            Text(
                text = "Buy fee ${Formatters.fmt2(holding.buyFee)} · Live P/L unavailable until a CSE quote is received.",
                style = MaterialTheme.typography.bodySmall,
                color = CseColors.Warn
            )
        }

        Spacer(Modifier.height(8.dp))
        SubtleDivider()
        Spacer(Modifier.height(8.dp))

        // Explicit-save target sell price (prevents losing focus on mobile keyboard!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = targetDraft,
                onValueChange = { targetDraft = it },
                label = { Text("Target sell price (LKR)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = cseTextFieldColors(),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { onSetTarget(pos.symbol, targetDraft) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CseColors.Line, contentColor = CseColors.Text)
            ) {
                Text("Save")
            }
        }

        holding.targetEstimate?.let { est ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Target vs avg ${Formatters.signedPct(est.targetVsAvgPct)}" +
                    (est.moveFromNowPct?.let { " · Move from now ${Formatters.signedPct(it)}" } ?: ""),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Est. net profit: ${Formatters.signedMoney(est.netProfit)} (${Formatters.signedPct(est.netReturnPct)}) · Fees ${Formatters.fmt2(est.totalFee)}",
                color = if (est.netProfit >= 0) CseColors.Up else CseColors.Down,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onQuickWatch(pos.symbol) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("Quick watch", fontSize = 12.sp)
            }
            TextButton(
                onClick = { onAnalyzeSymbol(pos.symbol) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("Predict →", color = CseColors.Accent, fontSize = 12.sp)
            }
        }
    }
}
