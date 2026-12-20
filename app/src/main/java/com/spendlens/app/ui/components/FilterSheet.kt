@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.spendlens.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.spendlens.app.data.db.AccountEntity
import com.spendlens.app.data.repo.SpendRepository
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.DatePreset
import com.spendlens.app.domain.DirectionFilter
import com.spendlens.app.domain.SortOrder
import com.spendlens.app.domain.TxnFilter
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.Money

/**
 * The whole filter surface in one sheet.
 *
 * Edits are applied to a local draft and committed on "Apply", so dragging the
 * amount fields does not re-run the whole ledger query on every keystroke.
 */
@Composable
fun FilterSheet(
    filter: TxnFilter,
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onApply: (TxnFilter) -> Unit,
    onReset: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember { mutableStateOf(filter) }
    var minText by remember { mutableStateOf(filter.minPaise?.let { (it / 100).toString() } ?: "") }
    var maxText by remember { mutableStateOf(filter.maxPaise?.let { (it / 100).toString() } ?: "") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Ink.Surface,
        contentColor = Ink.Primary,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                "Filters",
                style = MaterialTheme.typography.headlineSmall,
                color = Ink.Primary,
            )
            Spacer(Modifier.height(20.dp))

            FilterGroup("Period") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DatePreset.entries.filter { it != DatePreset.CUSTOM }.forEach { preset ->
                        Pill(preset.label, draft.preset == preset) {
                            draft = draft.copy(preset = preset)
                        }
                    }
                }
            }

            FilterGroup("Show") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DirectionFilter.entries.forEach { d ->
                        Pill(d.label, draft.direction == d) { draft = draft.copy(direction = d) }
                    }
                }
            }

            if (accounts.isNotEmpty()) {
                FilterGroup("Accounts") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        accounts.forEach { account ->
                            val selected = account.id in draft.accountIds
                            Pill(SpendRepository.accountLabel(account), selected) {
                                draft = draft.copy(
                                    accountIds = if (selected) draft.accountIds - account.id
                                    else draft.accountIds + account.id,
                                )
                            }
                        }
                    }
                    if (draft.accountIds.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Nothing selected means every account.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Ink.Faint,
                        )
                    }
                }
            }

            FilterGroup("Categories") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Category.entries.forEach { category ->
                        val selected = category in draft.categories
                        Pill(category.label, selected, leading = category.icon()) {
                            draft = draft.copy(
                                categories = if (selected) draft.categories - category
                                else draft.categories + category,
                            )
                        }
                    }
                }
            }

            FilterGroup("Amount range") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AmountField("Min ₹", minText, Modifier.weight(1f)) { minText = it }
                    AmountField("Max ₹", maxText, Modifier.weight(1f)) { maxText = it }
                }
            }

            FilterGroup("Sort by") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SortOrder.entries.forEach { order ->
                        Pill(order.label, draft.sort == order) { draft = draft.copy(sort = order) }
                    }
                }
            }

            ToggleRow(
                title = "Recurring only",
                subtitle = "Subscriptions and repeating payments",
                checked = draft.recurringOnly,
            ) { draft = draft.copy(recurringOnly = it) }

            ToggleRow(
                title = "Include self-transfers",
                subtitle = "Money moved between your own accounts is normally left out of totals",
                checked = draft.includeTransfers,
            ) { draft = draft.copy(includeTransfers = it) }

            Spacer(Modifier.height(24.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        minText = ""
                        maxText = ""
                        draft = TxnFilter(preset = draft.preset)
                        onReset()
                    },
                ) {
                    Text("Reset", color = Ink.Secondary)
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        onApply(
                            draft.copy(
                                minPaise = Money.parseToPaise(minText),
                                maxPaise = Money.parseToPaise(maxText),
                            ),
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ink.Accent,
                        contentColor = Ink.OnAccent,
                    ),
                ) {
                    Text("Apply")
                }
            }
        }
    }
}

@Composable
private fun FilterGroup(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = Ink.Muted,
        )
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun AmountField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input -> onChange(input.filter { it.isDigit() || it == '.' }) },
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Ink.Accent,
            unfocusedBorderColor = Ink.Hairline,
            focusedTextColor = Ink.Primary,
            unfocusedTextColor = Ink.Primary,
            cursorColor = Ink.Accent,
            focusedLabelColor = Ink.Accent,
            unfocusedLabelColor = Ink.Muted,
        ),
    )
}

@Composable
fun ToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Ink.Primary)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Ink.Muted)
            }
        }
        Spacer(Modifier.height(0.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Ink.OnAccent,
                checkedTrackColor = Ink.Accent,
                uncheckedThumbColor = Ink.Secondary,
                uncheckedTrackColor = Ink.SurfaceRaised,
                uncheckedBorderColor = Ink.Hairline,
            ),
        )
    }
}
