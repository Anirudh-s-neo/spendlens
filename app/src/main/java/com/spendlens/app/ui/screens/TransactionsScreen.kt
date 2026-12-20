package com.spendlens.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.data.repo.SpendRepository
import com.spendlens.app.domain.Direction
import com.spendlens.app.ui.SpendUiState
import com.spendlens.app.ui.components.DayHeader
import com.spendlens.app.ui.components.Divider
import com.spendlens.app.ui.components.EmptyState
import com.spendlens.app.ui.components.TxnRow
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.DateUtil
import com.spendlens.app.util.Money

@Composable
fun TransactionsScreen(
    state: SpendUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onTxnClick: (TxnEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val labels = remember(state.accounts) {
        state.accounts.associate { it.id to SpendRepository.accountLabel(it) }
    }

    // Group by day so the list reads as a diary rather than an undifferentiated feed.
    val grouped = remember(state.filtered) {
        state.filtered.groupBy { DateUtil.startOfDay(it.occurredAt) }
            .toSortedMap(compareByDescending { it })
    }

    Column(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = {
                Text("Search merchant, category or message", style = MaterialTheme.typography.bodyMedium)
            },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, tint = Ink.Muted)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear", tint = Ink.Muted)
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Ink.Accent,
                unfocusedBorderColor = Ink.Hairline,
                focusedTextColor = Ink.Primary,
                unfocusedTextColor = Ink.Primary,
                cursorColor = Ink.Accent,
                focusedPlaceholderColor = Ink.Faint,
                unfocusedPlaceholderColor = Ink.Faint,
            ),
        )

        if (state.filtered.isEmpty()) {
            EmptyState(
                title = "Nothing matches",
                body = "Try widening the period or clearing a filter.",
                icon = Icons.Filled.Search,
            )
            return
        }

        // Running summary for the current filter, so the number on screen always
        // corresponds to the rows beneath it.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${state.filtered.size} transactions",
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
                modifier = Modifier.weight(1f),
            )
            Text(
                Money.format(state.totals.spentPaise) + " out",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Ink.Secondary,
            )
            if (state.totals.receivedPaise > 0) {
                Text(
                    " · " + Money.format(state.totals.receivedPaise) + " in",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = Ink.Income,
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        ) {
            grouped.forEach { (day, rows) ->
                item(key = "header-$day") {
                    DayHeader(
                        dayMillis = day,
                        totalPaise = rows.filter { it.direction == Direction.DEBIT }
                            .sumOf { it.amountPaise },
                    )
                }
                items(rows, key = { it.id }) { txn ->
                    TxnRow(
                        txn = txn,
                        accountLabel = labels[txn.accountId] ?: "Unknown",
                        onClick = { onTxnClick(txn) },
                    )
                }
                item(key = "div-$day") {
                    Spacer(Modifier.height(4.dp))
                    Divider()
                }
            }
        }
    }
}
