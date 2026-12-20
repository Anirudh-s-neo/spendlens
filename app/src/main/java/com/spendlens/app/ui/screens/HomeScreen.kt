package com.spendlens.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.TxnFilter
import com.spendlens.app.ui.SpendUiState
import com.spendlens.app.ui.components.CategoryBars
import com.spendlens.app.ui.components.DailyTrendBars
import com.spendlens.app.ui.components.EmptyState
import com.spendlens.app.ui.components.SectionCard
import com.spendlens.app.ui.components.StatTile
import com.spendlens.app.ui.components.TxnRow
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.Money

@Composable
fun HomeScreen(
    state: SpendUiState,
    filter: TxnFilter,
    onSeeAll: () -> Unit,
    onTxnClick: (TxnEntity) -> Unit,
    onCategoryClick: (Category) -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.transactions.isEmpty() && !state.loading) {
        EmptyState(
            title = "Nothing imported yet",
            body = "SpendLens reads transaction alerts already sitting in your SMS inbox and turns them into a spend history. Nothing is uploaded anywhere.",
            action = {
                TextButton(onClick = onImport) {
                    Text("Scan my messages", color = Ink.Accent)
                }
            },
            modifier = modifier,
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionCard {
                Text(
                    filter.preset.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Muted,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    Money.format(state.totals.spentPaise),
                    style = MaterialTheme.typography.displayLarge,
                    color = Ink.Primary,
                )
                Spacer(Modifier.height(6.dp))

                val delta = state.deltaPercent
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (delta != null) {
                        // Spending more is not automatically bad, so the arrow states
                        // direction and the colour stays neutral-to-cautionary.
                        androidx.compose.material3.Icon(
                            if (delta >= 0) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                            contentDescription = null,
                            tint = if (delta >= 0) Ink.Serious else Ink.Income,
                            modifier = Modifier.height(14.dp),
                        )
                        Text(
                            "${kotlin.math.abs(delta)}% vs previous period",
                            style = MaterialTheme.typography.labelSmall,
                            color = Ink.Secondary,
                        )
                    } else {
                        Text(
                            "${state.totals.txnCount} transactions",
                            style = MaterialTheme.typography.labelSmall,
                            color = Ink.Secondary,
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth()) {
                    StatTile(
                        label = "Received",
                        value = Money.format(state.totals.receivedPaise),
                        modifier = Modifier.weight(1f),
                    )
                    // Pace figures are meaningless with nothing spent yet, and three
                    // tiles reading zero made the screen look broken rather than empty.
                    if (state.totals.spentPaise > 0) {
                        StatTile(
                            label = "Per day",
                            value = Money.format(state.dailyBurnPaise),
                            modifier = Modifier.weight(1f),
                        )
                        StatTile(
                            label = "On pace for",
                            value = Money.compact(state.projectedPaise),
                            modifier = Modifier.weight(1f),
                            caption = if (state.projectedPaise > state.totals.spentPaise) {
                                "if pace holds"
                            } else {
                                null
                            },
                        )
                    } else {
                        StatTile(
                            label = "Transactions",
                            value = state.totals.txnCount.toString(),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        if (state.daily.isNotEmpty()) {
            item {
                SectionCard(title = "Daily spend") {
                    DailyTrendBars(state.daily)
                }
            }
        }

        if (state.categories.isNotEmpty()) {
            item {
                SectionCard(title = "Where it went") {
                    CategoryBars(
                        slices = state.categories,
                        maxRows = 6,
                        onRowClick = onCategoryClick,
                    )
                }
            }
        }

        if (state.filtered.isNotEmpty()) {
            item {
                SectionCard(
                    title = "Recent",
                    action = {
                        TextButton(onClick = onSeeAll) {
                            Text("See all", color = Ink.Accent, style = MaterialTheme.typography.labelLarge)
                        }
                    },
                ) {
                    Column {
                        state.filtered.take(6).forEach { txn ->
                            TxnRow(
                                txn = txn,
                                accountLabel = state.accounts
                                    .firstOrNull { it.id == txn.accountId }
                                    ?.let { com.spendlens.app.data.repo.SpendRepository.accountLabel(it) }
                                    ?: "Unknown",
                                showDate = true,
                                onClick = { onTxnClick(txn) },
                            )
                        }
                    }
                }
            }
        }

        if (state.budgets.isNotEmpty()) {
            item {
                val over = state.budgets.filter { it.isOver }
                val near = state.budgets.filter { !it.isOver && it.ratio >= 0.8f }
                if (over.isNotEmpty() || near.isNotEmpty()) {
                    SectionCard(title = "Budget watch") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            (over + near).take(3).forEach { b ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        b.category.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Ink.Primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        if (b.isOver) {
                                            "over by ${Money.format(b.spentPaise - b.limitPaise)}"
                                        } else {
                                            "${(b.ratio * 100).toInt()}% used"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = if (b.isOver) Ink.Critical else Ink.Warning,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
