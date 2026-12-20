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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendlens.app.data.repo.SpendRepository
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.Recurrence
import com.spendlens.app.ui.SpendUiState
import com.spendlens.app.ui.components.CategoryBars
import com.spendlens.app.ui.components.CategoryChip
import com.spendlens.app.ui.components.EmptyState
import com.spendlens.app.ui.components.MonthlyStackedBars
import com.spendlens.app.ui.components.SectionCard
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.DateUtil
import com.spendlens.app.util.Money

@Composable
fun InsightsScreen(
    state: SpendUiState,
    onCategoryClick: (Category) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.transactions.isEmpty()) {
        EmptyState(
            title = "No insights yet",
            body = "Import your messages first and the trends will fill in here.",
            icon = Icons.Filled.Insights,
            modifier = modifier,
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionCard(title = "Monthly trend") {
                MonthlyStackedBars(
                    buckets = state.monthly,
                    stackOrder = state.stackOrder,
                )
            }
        }

        item {
            SectionCard(title = "Every category") {
                CategoryBars(
                    slices = state.categories,
                    maxRows = 16,
                    onRowClick = onCategoryClick,
                )
            }
        }

        if (state.merchants.isNotEmpty()) {
            item {
                SectionCard(title = "Top merchants") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        state.merchants.forEach { m ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        m.merchant,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Ink.Primary,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${m.count} ${if (m.count == 1) "payment" else "payments"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Ink.Muted,
                                    )
                                }
                                Text(
                                    Money.format(m.totalPaise),
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = Ink.Primary,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.recurring.isNotEmpty()) {
            item {
                val monthlyCommitment = state.recurring
                    .filter { it.cadence == Recurrence.MONTHLY }
                    .sumOf { it.typicalPaise }
                SectionCard(title = "Recurring payments") {
                    Column {
                        if (monthlyCommitment > 0) {
                            Text(
                                Money.format(monthlyCommitment) + " a month committed",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink.Primary,
                            )
                            Text(
                                "Across ${state.recurring.count { it.cadence == Recurrence.MONTHLY }} monthly payments",
                                style = MaterialTheme.typography.labelSmall,
                                color = Ink.Muted,
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            state.recurring.forEach { series ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CategoryChip(series.category, size = 34)
                                    Spacer(Modifier.height(0.dp))
                                    Column(
                                        Modifier
                                            .weight(1f)
                                            .padding(start = 12.dp),
                                    ) {
                                        Text(
                                            series.merchant,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = Ink.Primary,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            buildString {
                                                append(cadenceLabel(series.cadence))
                                                append(" · next ~")
                                                append(DateUtil.dayLabel(series.nextExpectedAt))
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Ink.Muted,
                                        )
                                    }
                                    Text(
                                        Money.format(series.typicalPaise),
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = Ink.Primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.accounts.size > 1) {
            item {
                val byAccount = com.spendlens.app.domain.Analytics.byAccount(state.filtered)
                SectionCard(title = "By account") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        byAccount.forEach { slice ->
                            val account = state.accounts.firstOrNull { it.id == slice.accountId }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        account?.let { SpendRepository.accountLabel(it) } ?: "Unknown",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Ink.Primary,
                                    )
                                    Text(
                                        "${slice.count} transactions",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Ink.Muted,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        Money.format(slice.spentPaise),
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = Ink.Primary,
                                    )
                                    if (slice.receivedPaise > 0) {
                                        Text(
                                            "+" + Money.compact(slice.receivedPaise),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = Ink.Income,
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
}

private fun cadenceLabel(cadence: Recurrence): String = when (cadence) {
    Recurrence.WEEKLY -> "Weekly"
    Recurrence.MONTHLY -> "Monthly"
    Recurrence.QUARTERLY -> "Quarterly"
    Recurrence.YEARLY -> "Yearly"
}
