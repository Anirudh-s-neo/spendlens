@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.spendlens.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.item
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.spendlens.app.domain.Category
import com.spendlens.app.ui.BudgetProgress
import com.spendlens.app.ui.SpendUiState
import com.spendlens.app.ui.components.BudgetMeter
import com.spendlens.app.ui.components.CategoryChip
import com.spendlens.app.ui.components.Pill
import com.spendlens.app.ui.components.SectionCard
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.Money

@Composable
fun BudgetsScreen(
    state: SpendUiState,
    onSetBudget: (Category, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<Category?>(null) }

    val budgeted = state.budgets.map { it.category }.toSet()
    val unbudgeted = Category.spendable.filter { it !in budgeted }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (state.budgets.isNotEmpty()) {
            val totalLimit = state.budgets.sumOf { it.limitPaise }
            val totalSpent = state.budgets.sumOf { it.spentPaise }
            item {
                SectionCard(title = "This month") {
                    Text(
                        Money.format(totalSpent),
                        style = MaterialTheme.typography.displayMedium,
                        color = Ink.Primary,
                    )
                    Text(
                        "of ${Money.format(totalLimit)} budgeted",
                        style = MaterialTheme.typography.labelSmall,
                        color = Ink.Muted,
                    )
                    Spacer(Modifier.height(14.dp))
                    BudgetMeter(totalSpent, totalLimit)
                }
            }
        }

        if (state.budgets.isEmpty()) {
            item {
                SectionCard {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            androidx.compose.material3.Icon(
                                Icons.Filled.Savings,
                                contentDescription = null,
                                tint = Ink.Secondary,
                                modifier = Modifier.height(28.dp),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "No budgets set",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink.Primary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Pick a category below to cap it. You get a notification at 80% and again when it runs out.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Ink.Muted,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        items(state.budgets, key = { it.category.name }) { budget ->
            BudgetCard(budget) { editing = budget.category }
        }

        item {
            SectionCard(title = "Add a budget") {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    unbudgeted.forEach { category ->
                        Pill(category.label, selected = false, leading = category.icon()) {
                            editing = category
                        }
                    }
                }
            }
        }
    }

    editing?.let { category ->
        val existing = state.budgets.firstOrNull { it.category == category }
        BudgetDialog(
            category = category,
            initialRupees = existing?.limitPaise?.let { (it / 100).toString() } ?: "",
            onDismiss = { editing = null },
            onSave = { paise ->
                onSetBudget(category, paise)
                editing = null
            },
        )
    }
}

@Composable
private fun BudgetCard(budget: BudgetProgress, onEdit: () -> Unit) {
    SectionCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CategoryChip(budget.category)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    budget.category.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Ink.Primary,
                )
                Text(
                    if (budget.isOver) {
                        "Over by ${Money.format(budget.spentPaise - budget.limitPaise)}"
                    } else {
                        "${Money.format(budget.remainingPaise)} left"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        budget.isOver -> Ink.Critical
                        budget.ratio >= 0.8f -> Ink.Warning
                        else -> Ink.Muted
                    },
                )
            }
            TextButton(onClick = onEdit) {
                Text("Edit", color = Ink.Accent, style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(12.dp))
        BudgetMeter(budget.spentPaise, budget.limitPaise)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            Text(
                Money.format(budget.spentPaise),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = Ink.Secondary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                Money.format(budget.limitPaise),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Ink.Faint,
            )
        }
    }
}

@Composable
private fun BudgetDialog(
    category: Category,
    initialRupees: String,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit,
) {
    var text by remember { mutableStateOf(initialRupees) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ink.SurfaceRaised,
        title = { Text("${category.label} budget", color = Ink.Primary) },
        text = {
            Column {
                Text(
                    "Monthly cap in rupees. Set it to 0 to remove the budget.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Muted,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { input -> text = input.filter { it.isDigit() } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    prefix = { Text("₹", color = Ink.Muted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Ink.Accent,
                        unfocusedBorderColor = Ink.Hairline,
                        focusedTextColor = Ink.Primary,
                        unfocusedTextColor = Ink.Primary,
                        cursorColor = Ink.Accent,
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(Money.parseToPaise(text) ?: 0L) }) {
                Text("Save", color = Ink.Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Ink.Secondary) }
        },
    )
}
