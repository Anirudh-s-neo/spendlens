@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.spendlens.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.item
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.spendlens.app.data.repo.ImportProgress
import com.spendlens.app.data.repo.Settings
import com.spendlens.app.data.sms.BankRegistry
import com.spendlens.app.ui.SpendUiState
import com.spendlens.app.ui.components.Pill
import com.spendlens.app.ui.components.SectionCard
import com.spendlens.app.ui.components.ToggleRow
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.DateUtil

private val LOOKBACKS = listOf(1, 2, 3, 6, 12, 0)

@Composable
fun SettingsScreen(
    state: SpendUiState,
    settings: Settings,
    progress: ImportProgress,
    onImport: (Int) -> Unit,
    onLiveCapture: (Boolean) -> Unit,
    onBudgetAlerts: (Boolean) -> Unit,
    onWipe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmWipe by remember { mutableStateOf(false) }
    var lookback by remember(settings.lookbackMonths) { mutableStateOf(settings.lookbackMonths) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionCard(title = "Import history") {
                Text(
                    "How far back should SpendLens read your inbox?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Secondary,
                )
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LOOKBACKS.forEach { months ->
                        Pill(lookbackLabel(months), lookback == months) { lookback = months }
                    }
                }
                Spacer(Modifier.height(16.dp))

                if (progress.running) {
                    Text(
                        if (progress.total > 0) {
                            "Scanning ${progress.scanned} of ${progress.total} messages · ${progress.imported} found"
                        } else {
                            "Starting scan…"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Ink.Secondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (progress.total > 0) {
                                (progress.scanned.toFloat() / progress.total).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        color = Ink.Accent,
                        trackColor = Ink.Hairline,
                    )
                } else {
                    Button(
                        onClick = { onImport(lookback) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Ink.Accent,
                            contentColor = Ink.OnAccent,
                        ),
                    ) {
                        Text(if (state.transactions.isEmpty()) "Scan messages" else "Re-scan messages")
                    }
                    if (settings.lastImportAt > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Last scan ${DateUtil.fullLabel(settings.lastImportAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Ink.Faint,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Re-scanning never duplicates anything — messages already imported are recognised and skipped.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Ink.Faint,
                    )
                }
            }
        }

        item {
            SectionCard(title = "Capture") {
                ToggleRow(
                    title = "Read new messages automatically",
                    subtitle = "New transaction alerts are added as they arrive",
                    checked = settings.liveCaptureEnabled,
                    onChange = onLiveCapture,
                )
                ToggleRow(
                    title = "Budget alerts",
                    subtitle = "Notify at 80% and when a category budget runs out",
                    checked = settings.budgetAlertsEnabled,
                    onChange = onBudgetAlerts,
                )
            }
        }

        item {
            SectionCard(title = "Privacy") {
                Text(
                    "Everything stays on this phone.",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink.Primary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "SpendLens ships without the internet permission, so the app cannot open a network connection even if it tried. " +
                        "There is no account, no sync and no analytics. Messages are read, parsed and the result is written to a local database; " +
                        "the message text itself never leaves your device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Secondary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Backups are disabled too, so your ledger is not copied into Google Drive.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Faint,
                )
            }
        }

        item {
            SectionCard(title = "Coverage") {
                Text(
                    "${BankRegistry.banks.size} banks, cards and UPI apps recognised",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink.Primary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "If a transaction is missing, it usually means that bank words its alerts unusually. " +
                        "You can still add it by hand from the + button.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Muted,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "${state.transactions.size} transactions · ${state.accounts.size} accounts",
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Faint,
                )
            }
        }

        item {
            SectionCard(title = "Danger zone") {
                Text(
                    "Clearing wipes the local ledger. Your SMS inbox is untouched, so you can rebuild everything with another scan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Muted,
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { confirmWipe = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ink.SurfaceRaised,
                        contentColor = Ink.Critical,
                    ),
                ) {
                    Text("Clear all data")
                }
            }
        }
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            containerColor = Ink.SurfaceRaised,
            title = { Text("Clear all data?", color = Ink.Primary) },
            text = {
                Text(
                    "This deletes every imported transaction and account from this phone. " +
                        "Budgets and category corrections are kept, and you can re-scan at any time.",
                    color = Ink.Secondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onWipe()
                    confirmWipe = false
                }) {
                    Text("Clear", color = Ink.Critical)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }) {
                    Text("Cancel", color = Ink.Secondary)
                }
            },
        )
    }
}

private fun lookbackLabel(months: Int): String = when (months) {
    0 -> "Everything"
    1 -> "1 month"
    else -> "$months months"
}
