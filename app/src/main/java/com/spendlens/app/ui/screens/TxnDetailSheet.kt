@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.spendlens.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.Direction
import com.spendlens.app.ui.components.CategoryChip
import com.spendlens.app.ui.components.Divider
import com.spendlens.app.ui.components.Pill
import com.spendlens.app.ui.components.icon
import com.spendlens.app.ui.components.ToggleRow
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.DateUtil
import com.spendlens.app.util.Money

@Composable
fun TxnDetailSheet(
    txn: TxnEntity,
    accountLabel: String,
    onDismiss: () -> Unit,
    onRecategorise: (Category, Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selected by remember(txn.id) { mutableStateOf(txn.category) }
    var applyToMerchant by remember(txn.id) { mutableStateOf(!txn.merchantKey.isNullOrBlank()) }
    var showRaw by remember(txn.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Ink.Surface,
        contentColor = Ink.Primary,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryChip(selected, size = 46)
                Spacer(Modifier.height(0.dp))
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(
                        txn.merchant ?: txn.category.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink.Primary,
                    )
                    Text(
                        DateUtil.fullLabel(txn.occurredAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = Ink.Muted,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                (if (txn.direction == Direction.CREDIT) "+" else "−") + Money.formatExact(txn.amountPaise),
                style = MaterialTheme.typography.displayMedium,
                color = if (txn.direction == Direction.CREDIT) Ink.Income else Ink.Primary,
            )

            Spacer(Modifier.height(20.dp))
            DetailRow("Account", accountLabel)
            txn.balancePaise?.let { DetailRow("Balance after", Money.formatExact(it)) }
            txn.refNo?.let { DetailRow("Reference", it) }
            txn.sender?.let { DetailRow("From", it) }
            if (txn.recurrenceGroup != null) DetailRow("Pattern", "Recurring payment")
            if (txn.isManual) DetailRow("Source", "Added by hand")
            txn.note?.let { DetailRow("Note", it) }

            Spacer(Modifier.height(20.dp))
            Divider()
            Spacer(Modifier.height(20.dp))

            Text(
                "CATEGORY",
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Category.assignable.forEach { category ->
                    Pill(category.label, selected == category, leading = category.icon()) {
                        selected = category
                    }
                }
            }

            if (!txn.merchantKey.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Remember for ${txn.merchant}",
                    subtitle = "Apply this category to past and future payments here",
                    checked = applyToMerchant,
                    onChange = { applyToMerchant = it },
                )
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onRecategorise(selected, applyToMerchant) },
                enabled = selected != txn.category,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Ink.Accent,
                    contentColor = Ink.OnAccent,
                    disabledContainerColor = Ink.SurfaceRaised,
                    disabledContentColor = Ink.Faint,
                ),
            ) {
                Text(if (selected == txn.category) "Category unchanged" else "Save category")
            }

            if (txn.rawBody != null) {
                Spacer(Modifier.height(18.dp))
                TextButton(onClick = { showRaw = !showRaw }) {
                    Text(
                        if (showRaw) "Hide original message" else "Show original message",
                        color = Ink.Secondary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (showRaw) {
                    Text(
                        txn.rawBody,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink.Muted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onDelete) {
                Text("Delete transaction", color = Ink.Critical, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = Ink.Muted,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = Ink.Secondary,
        )
    }
}
