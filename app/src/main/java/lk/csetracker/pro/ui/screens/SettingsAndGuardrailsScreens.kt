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
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lk.csetracker.pro.domain.model.AppSettings
import lk.csetracker.pro.ui.components.AccentCard
import lk.csetracker.pro.ui.components.EmptyStateCard
import lk.csetracker.pro.ui.components.SectionHeader
import lk.csetracker.pro.ui.components.SymbolAutocompleteField
import lk.csetracker.pro.ui.components.cseTextFieldColors
import lk.csetracker.pro.ui.state.MainUiState
import lk.csetracker.pro.ui.theme.CseColors

@Composable
fun GuardrailsScreen(
    state: MainUiState,
    onAddBlocked: (symbol: String, reason: String) -> Unit,
    onRemoveBlocked: (symbol: String) -> Unit,
    onAddRule: (text: String) -> Unit,
    onRemoveRule: (id: Long) -> Unit
) {
    var ticker by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var newRule by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Surface(color = CseColors.Card, shape = MaterialTheme.shapes.medium) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add to 'Don't Ever Buy' list", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SymbolAutocompleteField(
                            value = ticker,
                            onValueChange = { ticker = it },
                            suggestions = state.symbolSuggestions,
                            label = "Ticker",
                            modifier = Modifier.weight(0.9f)
                        )
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text("Reason") },
                            singleLine = true,
                            colors = cseTextFieldColors(),
                            modifier = Modifier.weight(1.2f)
                        )
                    }
                    Button(
                        onClick = {
                            onAddBlocked(ticker, reason)
                            ticker = ""
                            reason = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Block ticker") }
                }
            }
        }

        item { SectionHeader(title = "Blocked / Avoid List (${state.blockedStocks.size})") }
        if (state.blockedStocks.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Shield,
                    title = "No blocked tickers",
                    message = "Add thin-liquidity or trap stocks here to flag them in the Market screener."
                )
            }
        } else {
            items(state.blockedStocks, key = { it.symbol }) { item ->
                AccentCard(accentColor = CseColors.Warn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.symbol, fontWeight = FontWeight.Bold, color = CseColors.Text)
                            Text(item.reason, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { onRemoveBlocked(item.symbol) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remove", tint = CseColors.Down)
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(title = "Personal Guardrail Rules")
            Surface(color = CseColors.Card, shape = MaterialTheme.shapes.medium) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newRule,
                        onValueChange = { newRule = it },
                        placeholder = { Text("Add a personal trading rule…") },
                        singleLine = true,
                        colors = cseTextFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onAddRule(newRule)
                            newRule = ""
                        }
                    ) { Text("Add") }
                }
            }
        }

        items(state.rules, key = { it.id }) { rule ->
            AccentCard(accentColor = CseColors.Accent) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(rule.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onRemoveRule(rule.id) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Remove rule", tint = CseColors.Down)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSaveSettings: (AppSettings) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClearCache: () -> Unit,
    onOpenGuardrails: () -> Unit
) {
    var pollSec by remember(settings.pollSec) { mutableStateOf(settings.pollSec.toString()) }
    var feeLegPct by remember(settings.feeLegPct) { mutableStateOf(settings.feeLegPct.toString()) }
    var notify by remember(settings.notifyEnabled) { mutableStateOf(settings.notifyEnabled) }
    var autoPollFg by remember(settings.autoPollForeground) { mutableStateOf(settings.autoPollForeground) }
    var bgSync by remember(settings.bgSyncEnabled) { mutableStateOf(settings.bgSyncEnabled) }
    var bgInterval by remember(settings.bgSyncIntervalMin) { mutableStateOf(settings.bgSyncIntervalMin.toString()) }
    var minTurnover by remember(settings.minTurnover) { mutableStateOf(settings.minTurnover.toLong().toString()) }
    var dipPct by remember(settings.dipThresholdPct) { mutableStateOf(settings.dipThresholdPct.toString()) }
    var surgePct by remember(settings.surgeThresholdPct) { mutableStateOf(settings.surgeThresholdPct.toString()) }
    var trustedCsv by remember(settings.trustedSymbols) { mutableStateOf(settings.trustedSymbols.sorted().joinToString(", ")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            SectionHeader(title = "Fees & Polling")
            Surface(color = CseColors.Card, shape = MaterialTheme.shapes.medium) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = pollSec,
                            onValueChange = { pollSec = it },
                            label = { Text("Poll sec (≥15)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = cseTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = feeLegPct,
                            onValueChange = { feeLegPct = it },
                            label = { Text("Fee % per leg") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = cseTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = "CSE brokerage fee is applied separately on BUY and SELL legs (default 1.12% each).",
                        style = MaterialTheme.typography.labelSmall
                    )
                    SwitchRow("Push notifications", notify) { notify = it }
                    SwitchRow("Foreground auto-poll (market hrs)", autoPollFg) { autoPollFg = it }
                    SwitchRow("Background WorkManager sync", bgSync) { bgSync = it }
                    if (bgSync) {
                        OutlinedTextField(
                            value = bgInterval,
                            onValueChange = { bgInterval = it },
                            label = { Text("Background interval (15–120 min)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = cseTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(title = "Screener Thresholds & Blue-Chips")
            Surface(color = CseColors.Card, shape = MaterialTheme.shapes.medium) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minTurnover,
                        onValueChange = { minTurnover = it },
                        label = { Text("Min turnover (LKR)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = cseTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dipPct,
                            onValueChange = { dipPct = it },
                            label = { Text("Dip trigger %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = cseTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = surgePct,
                            onValueChange = { surgePct = it },
                            label = { Text("Surge trigger %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = cseTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = trustedCsv,
                        onValueChange = { trustedCsv = it.uppercase() },
                        label = { Text("Trusted blue-chips (comma-separated)") },
                        minLines = 2,
                        colors = cseTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onSaveSettings(
                                settings.copy(
                                    pollSec = pollSec.toIntOrNull() ?: settings.pollSec,
                                    feeLegPct = feeLegPct.toDoubleOrNull() ?: settings.feeLegPct,
                                    notifyEnabled = notify,
                                    autoPollForeground = autoPollFg,
                                    bgSyncEnabled = bgSync,
                                    bgSyncIntervalMin = bgInterval.toIntOrNull() ?: settings.bgSyncIntervalMin,
                                    minTurnover = minTurnover.toDoubleOrNull() ?: settings.minTurnover,
                                    dipThresholdPct = dipPct.toDoubleOrNull() ?: settings.dipThresholdPct,
                                    surgeThresholdPct = surgePct.toDoubleOrNull() ?: settings.surgeThresholdPct,
                                    trustedSymbols = trustedCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save settings") }
                }
            }
        }

        item {
            SectionHeader(title = "Guardrails & Data Management")
            Surface(color = CseColors.Card, shape = MaterialTheme.shapes.medium) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenGuardrails, modifier = Modifier.fillMaxWidth()) {
                        Text("Manage 'Don't Ever Buy' & Guardrails")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onExportBackup, modifier = Modifier.weight(1f)) {
                            Text("Export JSON", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f)) {
                            Text("Import JSON", fontSize = 12.sp)
                        }
                    }
                    Text(
                        text = "Imports both Android backups and desktop cse_tracker_data.json files via Android Storage Access Framework.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    OutlinedButton(
                        onClick = onClearCache,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CseColors.Warn)
                    ) {
                        Text("Clear cached predictor history")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
