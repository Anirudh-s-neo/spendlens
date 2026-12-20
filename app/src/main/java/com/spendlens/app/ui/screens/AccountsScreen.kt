@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.spendlens.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendlens.app.data.db.AccountEntity
import com.spendlens.app.data.repo.SpendRepository
import com.spendlens.app.domain.AccountKind
import com.spendlens.app.domain.Analytics
import com.spendlens.app.ui.SpendUiState
import com.spendlens.app.ui.components.EmptyState
import com.spendlens.app.ui.components.SectionCard
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.DateUtil
import com.spendlens.app.util.Money

@Composable
fun AccountsScreen(
    state: SpendUiState,
    onRename: (String, String?) -> Unit,
    onToggleHidden: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var renaming by remember { mutableStateOf<AccountEntity?>(null) }

    if (state.accounts.isEmpty()) {
        EmptyState(
            title = "No accounts found yet",
            body = "Accounts appear here automatically once SpendLens recognises them in your messages. Nothing to set up by hand.",
            icon = Icons.Filled.AccountBalanceWallet,
            modifier = modifier,
        )
        return
    }

    // Spend per account over the full history, not the current filter, so this
    // screen answers "what is on each account" rather than "what did I filter to".
    val lifetime = remember(state.transactions) { Analytics.byAccount(state.transactions) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(state.accounts, key = { it.id }) { account ->
            val slice = lifetime.firstOrNull { it.accountId == account.id }
            SectionCard(modifier = Modifier.alpha(if (account.isHidden) 0.45f else 1f)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        kindIcon(account.kind),
                        contentDescription = null,
                        tint = Ink.Secondary,
                        modifier = Modifier.height(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            SpendRepository.accountLabel(account),
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink.Primary,
                        )
                        Text(
                            buildString {
                                append(account.bankName)
                                append(" · ")
                                append(kindLabel(account.kind))
                                if (account.lastSeenAt > 0) {
                                    append(" · last seen ")
                                    append(DateUtil.dayLabel(account.lastSeenAt))
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Ink.Muted,
                        )
                    }
                    IconButton(onClick = { onToggleHidden(account.id, !account.isHidden) }) {
                        Icon(
                            Icons.Filled.VisibilityOff,
                            contentDescription = if (account.isHidden) "Unhide" else "Hide",
                            tint = if (account.isHidden) Ink.Accent else Ink.Faint,
                            modifier = Modifier.height(18.dp),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth()) {
                    AccountStat("Spent", Money.format(slice?.spentPaise ?: 0), Modifier.weight(1f))
                    AccountStat("Received", Money.format(slice?.receivedPaise ?: 0), Modifier.weight(1f))
                    AccountStat(
                        if (account.kind == AccountKind.CARD) "Outstanding" else "Balance",
                        account.lastBalancePaise?.let { Money.format(it) } ?: "—",
                        Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${slice?.count ?: 0} transactions",
                        style = MaterialTheme.typography.labelSmall,
                        color = Ink.Faint,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { renaming = account }) {
                        Text("Rename", color = Ink.Accent, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        item {
            Text(
                "Hidden accounts stay out of totals and charts but their transactions are kept.",
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Faint,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    renaming?.let { account ->
        var text by remember(account.id) { mutableStateOf(account.customName ?: "") }
        AlertDialog(
            onDismissRequest = { renaming = null },
            containerColor = Ink.SurfaceRaised,
            title = { Text("Rename account", color = Ink.Primary) },
            text = {
                Column {
                    Text(
                        "Leave it empty to go back to ${account.bankName}${account.last4?.let { " ••$it" } ?: ""}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink.Muted,
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        placeholder = { Text("Salary account", color = Ink.Faint) },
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
                TextButton(onClick = {
                    onRename(account.id, text.takeIf { it.isNotBlank() })
                    renaming = null
                }) {
                    Text("Save", color = Ink.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text("Cancel", color = Ink.Secondary) }
            },
        )
    }
}

@Composable
private fun AccountStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Ink.Muted)
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = Ink.Primary,
        )
    }
}

private fun kindIcon(kind: AccountKind): ImageVector = when (kind) {
    AccountKind.CARD -> Icons.Filled.CreditCard
    AccountKind.WALLET -> Icons.Filled.AccountBalanceWallet
    AccountKind.SAVINGS -> Icons.Filled.Savings
}

private fun kindLabel(kind: AccountKind): String = when (kind) {
    AccountKind.CARD -> "Card"
    AccountKind.WALLET -> "Wallet / UPI"
    AccountKind.SAVINGS -> "Bank account"
}
