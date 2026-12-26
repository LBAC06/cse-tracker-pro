package lk.csetracker.pro.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lk.csetracker.pro.domain.model.AlertOp
import lk.csetracker.pro.domain.model.FeeMode
import lk.csetracker.pro.domain.model.PriceAlert
import lk.csetracker.pro.domain.model.WatchItem
import lk.csetracker.pro.domain.portfolio.PortfolioCalculator
import lk.csetracker.pro.ui.components.AccentCard
import lk.csetracker.pro.ui.components.EmptyStateCard
import lk.csetracker.pro.ui.components.SectionHeader
import lk.csetracker.pro.ui.components.SymbolAutocompleteField
import lk.csetracker.pro.ui.components.TagBadge
import lk.csetracker.pro.ui.components.cseTextFieldColors
import lk.csetracker.pro.ui.format.Formatters
import lk.csetracker.pro.ui.state.MainUiState
import lk.csetracker.pro.ui.theme.CseColors

@Composable
fun AlertsScreen(
    state: MainUiState,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onTestNotification: () -> Unit,
    onAddWatch: (symbol: String, cost: String, feeMode: FeeMode, targetPct: String, stopPct: String, targetPrice: String, stopPrice: String) -> Unit,
    onToggleWatch: (WatchItem) -> Unit,
    onDeleteWatch: (Long) -> Unit,
    onAddPriceAlert: (symbol: String, op: AlertOp, value: String, once: Boolean) -> Unit,
    onTogglePriceAlert: (PriceAlert) -> Unit,
    onDeletePriceAlert: (Long) -> Unit,
    onClearAlertLogs: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Notification readiness banner
        item {
            AccentCard(accentColor = if (hasNotificationPermission) CseColors.Up else CseColors.Warn) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasNotificationPermission) "Notifications enabled" else "Notification permission needed",
                            fontWeight = FontWeight.Bold,
                            color = CseColors.Text
                        )
                        Text(
                            text = if (hasNotificationPermission) "Price & watch triggers post native Android alerts."
                            else "Allow notifications on Android 13+ to receive alert pop-ups.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (hasNotificationPermission) {
                        OutlinedButton(onClick = onTestNotification, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text("Test", fontSize = 12.sp)
                        }
                    } else {
                        Button(onClick = onRequestNotificationPermission, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text("Allow", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Sub-tabs: Watchlist | Price Alerts | Log
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf(
                    "Watch (${state.watches.size})",
                    "Prices (${state.priceAlerts.count { it.active }})",
                    "Log (${state.alertLogs.size})"
                ).forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = tab == idx,
                        onClick = { tab = idx },
                        shape = SegmentedButtonDefaults.itemShape(idx, 3),
                        label = { Text(label, maxLines = 1, fontSize = 12.sp) }
                    )
                }
            }
        }

        when (tab) {
            0 -> {
                item {
                    WatchFormCard(
                        suggestions = state.symbolSuggestions,
                        onAddWatch = onAddWatch
                    )
                }
                item { SectionHeader(title = "Watchlist") }
                if (state.watches.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.NotificationsActive,
                            title = "Nothing watched yet",
                            message = "Add a stock above, or tap Quick watch on any open position in Portfolio."
                        )
                    }
                } else {
                    items(state.watches, key = { it.id }) { w ->
                        WatchItemCard(
                            item = w,
                            state = state,
                            onToggle = { onToggleWatch(w) },
                            onDelete = { onDeleteWatch(w.id) }
                        )
                    }
                }
            }

            1 -> {
                item {
                    PriceAlertFormCard(
                        suggestions = state.symbolSuggestions,
                        onAddPriceAlert = onAddPriceAlert
                    )
                }
                item { SectionHeader(title = "Price Alerts") }
                if (state.priceAlerts.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.NotificationsActive,
                            title = "No price alerts",
                            message = "Create an above/below LKR trigger to get notified when a stock hits your level."
                        )
                    }
                } else {
                    items(state.priceAlerts, key = { it.id }) { alert ->
                        PriceAlertCard(
                            alert = alert,
                            state = state,
                            onToggle = { onTogglePriceAlert(alert) },
                            onDelete = { onDeletePriceAlert(alert.id) }
                        )
                    }
                }
            }

            2 -> {
                item {
                    SectionHeader(
                        title = "Triggered Alert History",
                        trailing = {
                            if (state.alertLogs.isNotEmpty()) {
                                TextButton(onClick = onClearAlertLogs) {
                                    Text("Clear", color = CseColors.Down, fontSize = 12.sp)
                                }
                            }
                        }
                    )
                }
                if (state.alertLogs.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.NotificationsOff,
                            title = "No alerts fired yet",
                            message = "Triggered watch conditions and price alerts are logged here persistently."
                        )
                    }
                } else {
                    items(state.alertLogs, key = { it.id }) { log ->
                        AccentCard(accentColor = CseColors.Warn) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(log.symbol, fontWeight = FontWeight.Bold, color = CseColors.Text)
                                Text(log.timeSlt, style = MaterialTheme.typography.labelSmall)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(log.text, style = MaterialTheme.typography.bodySmall, color = CseColors.Text)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun WatchFormCard(
    suggestions: List<String>,
    onAddWatch: (String, String, FeeMode, String, String, String, String) -> Unit
) {
    var symbol by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var feeMode by remember { mutableStateOf(FeeMode.WITH_FEES) }
    var targetPct by remember { mutableStateOf("5") }
    var stopPct by remember { mutableStateOf("4") }
    var targetPrice by remember { mutableStateOf("") }
    var stopPrice by remember { mutableStateOf("") }

    Surface(color = CseColors.Card, shape = MaterialTheme.shapes.medium) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Watch a stock", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SymbolAutocompleteField(
                    value = symbol,
                    onValueChange = { symbol = it },
                    suggestions = suggestions,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = cost,
                    onValueChange = { cost = it },
                    label = { Text("Avg cost (opt.)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = cseTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = feeMode == FeeMode.WITH_FEES,
                    onClick = { feeMode = FeeMode.WITH_FEES },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    label = { Text("With fees (net)") }
                )
                SegmentedButton(
                    selected = feeMode == FeeMode.WITHOUT_FEES,
                    onClick = { feeMode = FeeMode.WITHOUT_FEES },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    label = { Text("Gross") }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = targetPct,
                    onValueChange = { targetPct = it },
                    label = { Text("Target %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = cseTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = stopPct,
                    onValueChange = { stopPct = it },
                    label = { Text("Stop %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = cseTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = targetPrice,
                    onValueChange = { targetPrice = it },
                    label = { Text("Target LKR (opt.)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = cseTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = stopPrice,
                    onValueChange = { stopPrice = it },
                    label = { Text("Stop LKR (opt.)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = cseTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }
            Button(
                onClick = {
                    onAddWatch(symbol, cost, feeMode, targetPct, stopPct, targetPrice, stopPrice)
                    symbol = ""
                    cost = ""
                    targetPrice = ""
                    stopPrice = ""
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Add to watchlist") }
        }
    }
}

@Composable
private fun WatchItemCard(
    item: WatchItem,
    state: MainUiState,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val feeLeg = state.settings.feeLegFraction
    val pos = state.positions[item.symbol]
    val cost = item.manualCost?.takeIf { it > 0 } ?: pos?.avgCost ?: 0.0
    val live = state.quoteMap[item.symbol]?.price ?: 0.0
    val grossPct = if (cost > 0 && live > 0) (live - cost) / cost * 100.0 else null
    val netPct = if (cost > 0 && live > 0) PortfolioCalculator.netPct(live, cost, feeLeg) else null
    val lab = if (item.feeMode == FeeMode.WITH_FEES) "net" else "gross"

    val rules = buildList {
        item.targetPct?.let { add("$lab ≥ +$it%") }
        item.stopPct?.let { add("$lab ≤ -${kotlin.math.abs(it)}%") }
        item.targetPrice?.let { add("price ≥ ${Formatters.f2(it)}") }
        item.stopPrice?.let { add("price ≤ ${Formatters.f2(it)}") }
    }

    AccentCard(
        accentColor = if (item.enabled) CseColors.Accent else CseColors.Line,
        alpha = if (item.enabled) 1f else 0.6f
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(item.symbol, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = CseColors.Text)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onToggle) {
                    Text(if (item.enabled) "On" else "Paused", color = if (item.enabled) CseColors.Up else CseColors.Muted)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete watch", tint = CseColors.Down)
                }
            }
        }
        Text(
            text = "Cost ${if (cost > 0) Formatters.f2(cost) else "—"} (${if (item.manualCost != null) "manual" else "trades"}) · Now ${if (live > 0) Formatters.f2(live) else "—"}",
            style = MaterialTheme.typography.bodySmall
        )
        if (cost > 0 && live > 0 && netPct != null && grossPct != null) {
            Text(
                text = "Gross ${Formatters.signedPct(grossPct)} · Net ${Formatters.signedPct(netPct)} · BE ${Formatters.f2(PortfolioCalculator.breakEvenPrice(cost, feeLeg))}",
                color = if (netPct >= 0) CseColors.Up else CseColors.Down,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Text(text = "Alert when: ${rules.joinToString(" · ")}", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun PriceAlertFormCard(
    suggestions: List<String>,
    onAddPriceAlert: (String, AlertOp, String, Boolean) -> Unit
) {
    var symbol by remember { mutableStateOf("") }
    var op by remember { mutableStateOf(AlertOp.ABOVE) }
    var value by remember { mutableStateOf("") }
    var once by remember { mutableStateOf(true) }

    Surface(color = CseColors.Card, shape = MaterialTheme.shapes.medium) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Create price alert", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SymbolAutocompleteField(
                    value = symbol,
                    onValueChange = { symbol = it },
                    suggestions = suggestions,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Price (LKR)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = cseTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = op == AlertOp.ABOVE,
                    onClick = { op = AlertOp.ABOVE },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    label = { Text("Rises ≥") }
                )
                SegmentedButton(
                    selected = op == AlertOp.BELOW,
                    onClick = { op = AlertOp.BELOW },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    label = { Text("Falls ≤") }
                )
            }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = once,
                    onClick = { once = true },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    label = { Text("Notify once") }
                )
                SegmentedButton(
                    selected = !once,
                    onClick = { once = false },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    label = { Text("Every cross") }
                )
            }
            Button(
                onClick = {
                    onAddPriceAlert(symbol, op, value, once)
                    value = ""
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Create alert") }
        }
    }
}

@Composable
private fun PriceAlertCard(
    alert: PriceAlert,
    state: MainUiState,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val live = state.quoteMap[alert.symbol]?.price ?: 0.0
    val distPct = if (live > 0) (alert.value - live) / live * 100.0 else null
    val isAbove = alert.op == AlertOp.ABOVE
    val accent = when {
        alert.active -> if (isAbove) CseColors.Up else CseColors.Down
        alert.triggeredSlt.isNotEmpty() -> CseColors.Warn
        else -> CseColors.Line
    }
    AccentCard(accentColor = accent, alpha = if (alert.active) 1f else 0.65f) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${alert.symbol} ${if (isAbove) "▲ ≥" else "▼ ≤"} ${Formatters.f2(alert.value)}",
                    fontWeight = FontWeight.Bold,
                    color = CseColors.Text
                )
                Spacer(Modifier.padding(horizontal = 4.dp))
                TagBadge(
                    text = if (alert.active) "ARMED" else if (alert.triggeredSlt.isNotEmpty()) "FIRED" else "PAUSED",
                    color = accent
                )
            }
            Row {
                TextButton(onClick = onToggle) {
                    Text(if (alert.active) "Pause" else "Re-arm", fontSize = 12.sp)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete alert", tint = CseColors.Down)
                }
            }
        }
        val distText = distPct?.let { " · ${Formatters.signedPct(it)} away" } ?: ""
        Text(
            text = (if (live > 0) "Now ${Formatters.f2(live)}$distText" else "No live quote") +
                " · ${if (alert.once) "once" else "repeat"}",
            style = MaterialTheme.typography.bodySmall
        )
        if (alert.triggeredSlt.isNotEmpty()) {
            Text(text = "Triggered ${alert.triggeredSlt}", style = MaterialTheme.typography.labelSmall, color = CseColors.Warn)
        }
    }
}
