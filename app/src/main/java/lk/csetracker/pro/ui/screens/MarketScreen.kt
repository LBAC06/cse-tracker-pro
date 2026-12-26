package lk.csetracker.pro.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lk.csetracker.pro.domain.model.ScreenerRow
import lk.csetracker.pro.domain.model.ScreenerSignal
import lk.csetracker.pro.domain.model.ScreenerSort
import lk.csetracker.pro.ui.components.AccentCard
import lk.csetracker.pro.ui.components.EmptyStateCard
import lk.csetracker.pro.ui.components.SectionHeader
import lk.csetracker.pro.ui.components.TagBadge
import lk.csetracker.pro.ui.components.cseTextFieldColors
import lk.csetracker.pro.ui.format.Formatters
import lk.csetracker.pro.ui.state.MainUiState
import lk.csetracker.pro.ui.theme.CseColors

@Composable
fun MarketScreen(
    state: MainUiState,
    onQueryChange: (String) -> Unit,
    onTrustedOnlyChange: (Boolean) -> Unit,
    onIdeasOnlyChange: (Boolean) -> Unit,
    onSortChange: (ScreenerSort) -> Unit,
    onAnalyzeSymbol: (String) -> Unit,
    onFetchLive: () -> Unit
) {
    val filter = state.marketFilter
    var sortMenuExpanded by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mode switch: Screener vs Ideas
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !filter.ideasOnly,
                    onClick = { onIdeasOnlyChange(false) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    label = { Text("Screener") }
                )
                SegmentedButton(
                    selected = filter.ideasOnly,
                    onClick = { onIdeasOnlyChange(true) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    label = { Text("Trusted Ideas") }
                )
            }
        }

        // Search & Sort row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = filter.query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search ticker or name…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = CseColors.Muted) },
                    trailingIcon = {
                        if (filter.query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = CseColors.Muted)
                            }
                        }
                    },
                    singleLine = true,
                    colors = cseTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                Box {
                    OutlinedButton(
                        onClick = { sortMenuExpanded = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                    ) {
                        Icon(Icons.Outlined.FilterList, contentDescription = "Sort", tint = CseColors.Accent)
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        containerColor = CseColors.CardElevated
                    ) {
                        ScreenerSort.entries.forEach { sortOption ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = sortOption.label,
                                        color = if (filter.sort == sortOption) CseColors.Accent else CseColors.Text,
                                        fontWeight = if (filter.sort == sortOption) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    onSortChange(sortOption)
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }

        // Filter chips
        if (!filter.ideasOnly) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = filter.trustedOnly,
                        onClick = { onTrustedOnlyChange(!filter.trustedOnly) },
                        label = { Text("Blue-chips only") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CseColors.Accent.copy(alpha = 0.2f),
                            selectedLabelColor = CseColors.Accent
                        )
                    )
                    Text(
                        text = "Sort: ${filter.sort.label} · ${state.screenerRows.size} shown",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            item {
                Text(
                    text = "Trusted dips (≤ ${Formatters.signedPct(state.settings.dipThresholdPct)}) and surges (≥ ${Formatters.signedPct(state.settings.surgeThresholdPct)}) with turnover ≥ LKR ${Formatters.compactTurnover(state.settings.minTurnover)}.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (state.quotes.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.ShowChart,
                    title = "No CSE quote snapshot yet",
                    message = state.fetchError ?: "Tap Fetch live to pull the latest Colombo Stock Exchange trade summary.",
                    action = {
                        Button(onClick = onFetchLive, enabled = !state.isFetching) {
                            Text(if (state.isFetching) "Fetching…" else "Fetch live")
                        }
                    }
                )
            }
            return@LazyColumn
        }

        if (state.screenerRows.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Search,
                    title = if (filter.ideasOnly) "No trusted dips or surges" else "No matching tickers",
                    message = if (filter.ideasOnly) "None of your trusted blue-chips crossed the dip/surge thresholds right now."
                    else "Try clearing your search or toggling off Blue-chips only."
                )
            }
            return@LazyColumn
        }

        item {
            SectionHeader(title = if (filter.ideasOnly) "Trusted Blue-Chip Ideas" else "Daily Market Movers (tap for Predict)")
        }

        items(state.screenerRows, key = { it.quote.symbol }) { row ->
            ScreenerRowCard(row = row, onClick = { onAnalyzeSymbol(row.quote.symbol) })
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun ScreenerRowCard(
    row: ScreenerRow,
    onClick: () -> Unit
) {
    val q = row.quote
    val (accent, badgeLabel, badgeColor) = when (row.signal) {
        ScreenerSignal.BUY_WATCH -> Triple(CseColors.Up, "BUY WATCH", CseColors.Up)
        ScreenerSignal.SELL_WATCH -> Triple(CseColors.Down, "SELL WATCH", CseColors.Down)
        ScreenerSignal.BLOCKED -> Triple(CseColors.Warn, "BLOCKED", CseColors.Warn)
        ScreenerSignal.HOLD -> Triple(CseColors.Line, if (row.isTrusted) "BLUE CHIP" else "HOLD", CseColors.Muted)
    }

    AccentCard(
        accentColor = accent,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(q.symbol, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = CseColors.Text)
                    if (row.isTrusted && row.signal != ScreenerSignal.HOLD) {
                        Text(" ★", color = CseColors.Warn, fontSize = 12.sp)
                    }
                }
                if (q.name.isNotBlank()) {
                    Text(q.name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("LKR ${Formatters.f2(q.price)}", fontWeight = FontWeight.Bold, color = CseColors.Text)
                TagBadge(text = badgeLabel, color = badgeColor)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Daily: ${Formatters.signedPct(q.percentageChange)}",
                color = if (q.percentageChange >= 0) CseColors.Up else CseColors.Down,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp
            )
            Text(
                text = "Turn. ${Formatters.compactTurnover(q.turnover)} · Vol ${Formatters.fmtLong(q.shareVolume)}",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
