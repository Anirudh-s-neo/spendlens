@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.spendlens.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.spendlens.app.data.db.AccountEntity
import com.spendlens.app.data.repo.SpendRepository
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.Direction
import com.spendlens.app.ui.components.Pill
import com.spendlens.app.ui.components.icon
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.Money

/**
 * Manual entry, mainly for cash: the one kind of spending no bank will text about.
 */
@Composable
fun AddTxnSheet(
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onSave: (Long, Direction, Category, String?, String, Long, String?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var amount by remember { mutableStateOf("") }
    var merchant by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf(Direction.DEBIT) }
    var category by remember { mutableStateOf(Category.CASH) }
    var accountId by remember { mutableStateOf(accounts.firstOrNull()?.id ?: SpendRepository.CASH_ACCOUNT_ID) }

    val amountPaise = Money.parseToPaise(amount)
    val canSave = amountPaise != null && amountPaise > 0

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Ink.Surface,
        contentColor = Ink.Primary,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text("Add a transaction", style = MaterialTheme.typography.headlineSmall, color = Ink.Primary)
            Spacer(Modifier.height(6.dp))
            Text(
                "For cash and anything your bank did not text you about.",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Muted,
            )

            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = amount,
                onValueChange = { input -> amount = input.filter { it.isDigit() || it == '.' } },
                label = { Text("Amount") },
                prefix = { Text("₹", color = Ink.Muted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors(),
            )

            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Money out", direction == Direction.DEBIT) {
                    direction = Direction.DEBIT
                    if (category == Category.INCOME) category = Category.CASH
                }
                Pill("Money in", direction == Direction.CREDIT) {
                    direction = Direction.CREDIT
                    category = Category.INCOME
                }
            }

            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it },
                label = { Text("Paid to (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors(),
            )

            Spacer(Modifier.height(18.dp))
            Text("CATEGORY", style = MaterialTheme.typography.labelSmall, color = Ink.Muted)
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Category.assignable.forEach { c ->
                    Pill(c.label, category == c, leading = c.icon()) { category = c }
                }
            }

            if (accounts.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("ACCOUNT", style = MaterialTheme.typography.labelSmall, color = Ink.Muted)
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    accounts.forEach { account ->
                        Pill(SpendRepository.accountLabel(account), accountId == account.id) {
                            accountId = account.id
                        }
                    }
                    Pill("Cash", accountId == SpendRepository.CASH_ACCOUNT_ID) { accountId = SpendRepository.CASH_ACCOUNT_ID }
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors(),
            )

            Spacer(Modifier.height(22.dp))
            Button(
                onClick = {
                    onSave(
                        amountPaise ?: 0L,
                        direction,
                        category,
                        merchant.takeIf { it.isNotBlank() },
                        accountId,
                        System.currentTimeMillis(),
                        note.takeIf { it.isNotBlank() },
                    )
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Ink.Accent,
                    contentColor = Ink.OnAccent,
                    disabledContainerColor = Ink.SurfaceRaised,
                    disabledContentColor = Ink.Faint,
                ),
            ) {
                Text("Save transaction")
            }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Ink.Accent,
    unfocusedBorderColor = Ink.Hairline,
    focusedTextColor = Ink.Primary,
    unfocusedTextColor = Ink.Primary,
    cursorColor = Ink.Accent,
    focusedLabelColor = Ink.Accent,
    unfocusedLabelColor = Ink.Muted,
)
