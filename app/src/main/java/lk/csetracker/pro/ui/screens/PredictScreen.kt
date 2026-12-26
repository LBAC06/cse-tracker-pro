package lk.csetracker.pro.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lk.csetracker.pro.domain.model.Bias
import lk.csetracker.pro.domain.model.IntradayAnalysis
import lk.csetracker.pro.domain.model.IntradayStatus
import lk.csetracker.pro.domain.model.SwingTrend
import lk.csetracker.pro.domain.time.ColomboTime
import lk.csetracker.pro.ui.components.AccentCard
import lk.csetracker.pro.ui.components.EmptyStateCard
import lk.csetracker.pro.ui.components.InfoPill
import lk.csetracker.pro.ui.components.MacdHistogramChart
import lk.csetracker.pro.ui.components.PriceForecastChart
import lk.csetracker.pro.ui.components.RsiChart
import lk.csetracker.pro.ui.components.SectionHeader
import lk.csetracker.pro.ui.components.SymbolAutocompleteField
import lk.csetracker.pro.ui.components.TagBadge
import lk.csetracker.pro.ui.format.Formatters
import lk.csetracker.pro.ui.state.MainUiState
import lk.csetracker.pro.ui.theme.CseColors
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PredictScreen(
    state: MainUiState,
    onSymbolChange: (String) -> Unit,
    onRunAnalysis: (forceRefresh: Boolean) -> Unit,
    onRunDemo: () -> Unit,
    onImportCsv: () -> Unit,
    onCopyPrompt: () -> Unit,
    onSharePrompt: () -> Unit,
    onExportFeedJson: () -> Unit,
    onExportFeedPrompt: () -> Unit
) {
    val ps = state.predictState
    val result = ps.result

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Control panel
        item {
            Surface(color = CseColors.Card, shape = MaterialTheme.shapes.medium) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SymbolAutocompleteField(
                            value = ps.selectedSymbol,
                            onValueChange = onSymbolChange,
                            suggestions = state.symbolSuggestions,
                            label = "Stock symbol",
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onRunAnalysis(false) },
                            enabled = !ps.isLoading,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Text(if (ps.isLoading) "…" else "Analyze")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRunDemo,
                            enabled = !ps.isLoading,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Demo", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onImportCsv,
                            enabled = !ps.isLoading,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" CSV", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { onRunAnalysis(true) },
                            enabled = !ps.isLoading,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Reload", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (ps.isLoading) {
            item {
                AccentCard(accentColor = CseColors.Accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = CseColors.Accent)
                        Text(
                            text = "Running native Kotlin indicators, intraday aggregation & volatility forecast…",
                            style = MaterialTheme.typography.bodySmall,
                            color = CseColors.Text
                        )
                    }
                }
            }
        }

        ps.error?.let { err ->
            item {
                AccentCard(accentColor = CseColors.Down) {
                    Text("Analysis error", fontWeight = FontWeight.Bold, color = CseColors.Down)
                    Spacer(Modifier.height(2.dp))
                    Text(err, style = MaterialTheme.typography.bodySmall, color = CseColors.Text)
                }
            }
        }

        if (result == null && !ps.isLoading) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.AutoGraph,
                    title = "Multi-timeframe technical predictor",
                    message = "Pick any CSE ticker and tap Analyze, import a date,close CSV, or tap Demo to explore offline synthetic data. Zero Python runtime required.",
                    action = {
                        Button(onClick = onRunDemo) { Text("Try offline demo") }
                    }
                )
            }
            return@LazyColumn
        }

        if (result != null) {
            val d = result.daily
            val isBottom = d.verdict.isBottom
            val reasons = if (isBottom) d.whyBull else d.whyBear
            val verdictColor = if (isBottom) CseColors.Up else CseColors.Down

            // Live Quote & Source Card
            item {
                val timeStr = ColomboTime.formatQuoteTime(result.quoteTimeRaw, state.quoteStatus, state.updatedDisplay)
                AccentCard(accentColor = CseColors.Accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${result.symbol} · ${result.sourceLabel}", fontWeight = FontWeight.Bold, color = CseColors.Text)
                        Text(
                            text = result.liveQuote?.let { "LKR ${Formatters.f2(it)}" } ?: "Close ${Formatters.f2(d.price)}",
                            fontWeight = FontWeight.Bold,
                            color = CseColors.Accent
                        )
                    }
                    Text(
                        text = "Last completed bar: ${result.lastBarDate} (${result.closes.size} daily bars) · $timeStr",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Alignment card
            item {
                val alignColor = when {
                    result.alignment.contains("BULLISH") -> CseColors.Up
                    result.alignment.contains("BEARISH") -> CseColors.Down
                    else -> CseColors.Warn
                }
                SectionHeader(title = "Timeframe Alignment")
                AccentCard(accentColor = alignColor) {
                    Text(result.alignment, fontWeight = FontWeight.Bold, color = alignColor)
                    Text(
                        text = "Daily = broader swing · 1h = intraday confirmation · 15m = shorter-term move. Context only, not trade advice.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            item {
                SectionHeader(title = "Intraday Timeframes")
                IntradayCard("15-minute", result.intraday15m)
            }
            item {
                IntradayCard("1-hour", result.intraday1h)
            }

            // Daily Verdict card
            item {
                SectionHeader(title = "Daily Technical Summary")
                AccentCard(accentColor = verdictColor) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Close LKR ${Formatters.f2(d.price)}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        TagBadge(
                            text = "${d.verdict.level} · ${d.verdict.side} ${d.verdict.score.roundToInt()}/100",
                            color = verdictColor
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val trendColor = when (d.trend) {
                            SwingTrend.UP -> CseColors.Up
                            SwingTrend.DOWN -> CseColors.Down
                            SwingTrend.FLAT -> CseColors.Muted
                        }
                        InfoPill("Trend ${d.trend.name}", trendColor)
                        InfoPill("RSI ${Formatters.f2(d.rsi)}")
                        InfoPill("Vol ${Formatters.f2(d.vol * 100.0)}%/d")
                        InfoPill("Bottom ${d.bullScore.roundToInt()}", CseColors.Up)
                        InfoPill("Top ${d.bearScore.roundToInt()}", CseColors.Down)
                        InfoPill("BB ${Formatters.f2(d.bb.lower)} / ${Formatters.f2(d.bb.mid)} / ${Formatters.f2(d.bb.upper)}")
                    }
                }
            }

            // Native Compose Canvas Charts
            item {
                PriceForecastChart(closes = result.closes, analysis = d)
            }
            item {
                RsiChart(rsiSeries = d.rsiSeries, forecastLength = d.forecast.size)
            }
            item {
                MacdHistogramChart(macdHist = d.macdHistSeries, forecastLength = d.forecast.size)
            }

            // Reasons & Timing
            item {
                SectionHeader(title = "Why (${if (isBottom) "Bottom / Up-turn" else "Top / Down-turn"} signals)")
                AccentCard(accentColor = verdictColor) {
                    if (reasons.isEmpty()) {
                        Text("No strong heuristic rules triggered on this side.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        reasons.forEach { reason ->
                            Text("• $reason", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    d.timing?.let { t ->
                        Spacer(Modifier.height(6.dp))
                        val note = if (t.overdue) "overdue vs history" else "expected in ~${t.lo}–${t.hi} more sessions"
                        Text(
                            text = "Swing timing: leg is ${t.since} sessions old; typical ${t.typical.roundToInt()} (${t.legs} past legs) → $note",
                            style = MaterialTheme.typography.bodySmall,
                            color = CseColors.Warn
                        )
                    }
                }
            }

            // Forecast steps
            item {
                SectionHeader(title = "5-Session Forecast (0.5×Holt + 0.5×log-OLS)")
                AccentCard(accentColor = CseColors.Up) {
                    d.forecast.forEach { step ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("+${step.day}d", color = CseColors.Muted, fontWeight = FontWeight.Medium)
                            Text("LKR ${Formatters.f2(step.mid)}", color = CseColors.Text, fontWeight = FontWeight.Bold)
                            Text(
                                "[${Formatters.f2(max(0.0, step.low))} – ${Formatters.f2(step.high)}]",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Volatility bands are modelled heuristically, not calibrated probabilities. Not financial advice.",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            // Data Quality warnings
            if (result.dataQuality.isNotEmpty()) {
                item {
                    SectionHeader(title = "Data Quality Notes")
                    AccentCard(accentColor = CseColors.Warn) {
                        result.dataQuality.forEach { w ->
                            Text("• $w", style = MaterialTheme.typography.bodySmall, color = CseColors.Text)
                        }
                    }
                }
            }

            // AI Feed actions
            item {
                SectionHeader(title = "AI Feed & Export")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onCopyPrompt, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Copy prompt", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onSharePrompt, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Share", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onExportFeedJson, modifier = Modifier.weight(1f)) {
                        Text("Save JSON feed", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onExportFeedPrompt, modifier = Modifier.weight(1f)) {
                        Text("Save MD prompt", fontSize = 12.sp)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun IntradayCard(label: String, analysis: IntradayAnalysis) {
    if (analysis.status != IntradayStatus.OK) {
        AccentCard(accentColor = CseColors.Warn) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, fontWeight = FontWeight.Bold, color = CseColors.Text)
                TagBadge(text = analysis.status.name, color = CseColors.Warn)
            }
            Text(
                text = analysis.message ?: "Insufficient CSE intraday tick data.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        return
    }
    val biasColor = when (analysis.bias) {
        Bias.BULLISH -> CseColors.Up
        Bias.BEARISH -> CseColors.Down
        Bias.MIXED -> CseColors.Muted
    }
    AccentCard(accentColor = biasColor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontWeight = FontWeight.Bold, color = CseColors.Text)
            TagBadge(text = analysis.bias.name, color = biasColor)
        }
        Text(
            text = "${analysis.count} completed bars · Close ${analysis.lastClose?.let { Formatters.f2(it) } ?: "—"} · ${analysis.changePct?.let { Formatters.signedPct(it) } ?: "—"}",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "EMA5 ${analysis.ema5?.let { Formatters.f2(it) } ?: "—"} · EMA20 ${analysis.ema20?.let { Formatters.f2(it) } ?: "—"} · RSI14 ${analysis.rsi14?.let { Formatters.f2(it) } ?: "short sample"}",
            style = MaterialTheme.typography.bodySmall
        )
        analysis.reasons.forEach { r ->
            Text("• $r", style = MaterialTheme.typography.labelSmall, color = CseColors.Text)
        }
    }
}
