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
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lk.csetracker.pro.domain.model.TradeSide
import lk.csetracker.pro.domain.time.ColomboTime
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
fun TradesScreen(
    state: MainUiState,
    onAddTrade: (symbol: String, side: TradeSide, price: String, qty: String, dateTimeSlt: String, note: String) -> Unit,
    onDeleteTrade: (Long) -> Unit,
    onBatchDeleteTrades: (List<Long>) -> Unit,
    onExportTradesCsv: () -> Unit
) {
    var symbol by remember { mutableStateOf("JKH.N0000") }
    var side by remember { mutableStateOf(TradeSide.BUY) }
    var price by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("100") }
    var dateTimeSlt by remember { mutableStateOf(ColomboTime.nowStamp()) }
    var note by remember { mutableStateOf("") }

    var searchQuery by remember { mutableStateOf("") }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Long>() }
    var confirmDeleteId by remember { mutableStateOf<Long?>(null) }
    var confirmBatchDelete by remember { mutableStateOf(false) }

    val filteredTrades = remember(state.trades, searchQuery) {
        val q = searchQuery.trim().uppercase()
        if (q.isEmpty()) state.trades
        else state.trades.filter {
            it.symbol.contains(q) || it.side.name.contains(q) || it.note.uppercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Surface(
                color = CseColors.Card,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Log Trade (SLT)", style = MaterialTheme.typography.titleSmall)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = side == TradeSide.BUY,
                            onClick = { side = TradeSide.BUY },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            label = { Text("BUY") }
                        )
                        SegmentedButton(
                            selected = side == TradeSide.SELL,
                            onClick = { side = TradeSide.SELL },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            label = { Text("SELL") }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SymbolAutocompleteField(
                            value = symbol,
                            onValueChange = { symbol = it },
                            suggestions = state.symbolSuggestions,
                            modifier = Modifier.weight(1.2f)
                        )
                        OutlinedTextField(
                            value = price,
                            onValueChange = { price = it },
                            label = { Text("Price (LKR)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = cseTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = qty,
                            onValueChange = { qty = it },
                            label = { Text("Qty") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = cseTextFieldColors(),
                            modifier = Modifier.weight(0.7f)
                        )
                        OutlinedTextField(
                            value = dateTimeSlt,
                            onValueChange = { dateTimeSlt = it },
                            label = { Text("Date/time (SLT)") },
                            singleLine = true,
                            colors = cseTextFieldColors(),
                            modifier = Modifier.weight(1.3f)
                        )
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note (optional)") },
                        singleLine = true,
                        colors = cseTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onAddTrade(symbol, side, price, qty, dateTimeSlt, note)
                            price = ""
                            note = ""
                            dateTimeSlt = ColomboTime.nowStamp()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save ${side.name} trade")
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "History (${filteredTrades.size})",
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectionMode && selectedIds.isNotEmpty()) {
                            TextButton(onClick = { confirmBatchDelete = true }) {
                                Text("Delete (${selectedIds.size})", color = CseColors.Down, fontSize = 12.sp)
                            }
                        }
                        if (state.trades.isNotEmpty()) {
                            TextButton(onClick = {
                                selectionMode = !selectionMode
                                selectedIds.clear()
                            }) {
                                Text(if (selectionMode) "Done" else "Select", color = CseColors.Accent, fontSize = 12.sp)
                            }
                            IconButton(onClick = onExportTradesCsv) {
                                Icon(Icons.Outlined.FileDownload, contentDescription = "Export CSV", tint = CseColors.Accent)
                            }
                        }
                    }
                }
            )
        }

        if (state.trades.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter history by symbol or note…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = CseColors.Muted) },
                    singleLine = true,
                    colors = cseTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (filteredTrades.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.ReceiptLong,
                    title = "No trades logged yet",
                    message = "Use the form above to record your CSE BUY and SELL executions in Asia/Colombo time."
                )
            }
        } else {
            items(filteredTrades, key = { it.id }) { trade ->
                val isBuy = trade.side == TradeSide.BUY
                val sideColor = if (isBuy) CseColors.Up else CseColors.Down
                AccentCard(accentColor = sideColor) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selectionMode) {
                                val checked = trade.id in selectedIds
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (it) selectedIds.add(trade.id) else selectedIds.remove(trade.id)
                                    }
                                )
                            }
                            TagBadge(text = trade.side.name, color = sideColor)
                            Text(
                                text = "  ${trade.symbol}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = CseColors.Text
                            )
                        }
                        if (!selectionMode) {
                            IconButton(onClick = { confirmDeleteId = trade.id }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete trade", tint = CseColors.Down)
                            }
                        }
                    }
                    Text(
                        text = "${trade.qty} @ LKR ${Formatters.f2(trade.price)} · Total ${Formatters.fmt2(trade.qty * trade.price)} · ${trade.dateTimeSlt}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (trade.note.isNotBlank()) {
                        Text(text = trade.note, style = MaterialTheme.typography.labelSmall, color = CseColors.Text.copy(alpha = 0.8f))
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    confirmDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            title = { Text("Delete trade?") },
            text = { Text("This removes the trade and recalculates your positions and realized P/L.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteTrade(id)
                    confirmDeleteId = null
                }) { Text("Delete", color = CseColors.Down) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteId = null }) { Text("Cancel") }
            }
        )
    }

    if (confirmBatchDelete) {
        AlertDialog(
            onDismissRequest = { confirmBatchDelete = false },
            title = { Text("Delete ${selectedIds.size} trades?") },
            text = { Text("Selected trades will be permanently removed from your local database.") },
            confirmButton = {
                TextButton(onClick = {
                    onBatchDeleteTrades(selectedIds.toList())
                    selectedIds.clear()
                    selectionMode = false
                    confirmBatchDelete = false
                }) { Text("Delete all", color = CseColors.Down) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchDelete = false }) { Text("Cancel") }
            }
        )
    }
}
