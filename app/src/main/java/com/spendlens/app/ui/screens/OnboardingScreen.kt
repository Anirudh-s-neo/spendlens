@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.spendlens.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.LockPerson
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendlens.app.data.repo.ImportProgress
import com.spendlens.app.data.sms.BankRegistry
import com.spendlens.app.ui.components.Pill
import com.spendlens.app.ui.theme.Ink

private val LOOKBACK_CHOICES = listOf(1, 2, 3, 6, 12, 0)

@Composable
fun OnboardingScreen(
    hasPermission: Boolean,
    permissionPermanentlyDenied: Boolean,
    progress: ImportProgress,
    savedApiKey: String,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onApiKey: (String) -> Unit,
    onImport: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var months by remember { mutableIntStateOf(2) }
    var keyDraft by remember(savedApiKey) { mutableStateOf(savedApiKey) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.AccentWash),
                contentAlignment = Alignment.Center,
            ) {
                Text("₹", style = MaterialTheme.typography.headlineSmall, color = Ink.Accent)
            }
            Spacer(Modifier.width(14.dp))
            Text(
                "SpendLens",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Ink.Primary,
            )
        }

        Spacer(Modifier.height(28.dp))
        Text(
            "Your spending,\nalready written down.",
            style = MaterialTheme.typography.displayMedium,
            color = Ink.Primary,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Your bank already texts you every time money moves. SpendLens reads those alerts, sorts them into categories and turns them into a spend history — without you typing anything.",
            style = MaterialTheme.typography.bodyLarge,
            color = Ink.Secondary,
        )

        Spacer(Modifier.height(32.dp))
        Feature(
            icon = Icons.Filled.Sms,
            title = "Reads your existing alerts",
            body = "${BankRegistry.banks.size} banks, credit cards and UPI apps recognised, with separate accounts detected automatically from the message.",
        )
        Feature(
            icon = Icons.Filled.Category,
            title = "Sorts itself out",
            body = "Merchants are matched to categories on sight. Correct one and it remembers that merchant forever.",
        )
        Feature(
            icon = Icons.Filled.LockPerson,
            title = "Your money stays yours",
            body = "No account, no sync, no analytics. Your messages, amounts, balances and " +
                "account numbers never leave this phone. The optional categoriser below sends " +
                "a shop name and nothing else.",
        )

        Spacer(Modifier.height(32.dp))

        if (!hasPermission) {
            Text(
                "To begin, SpendLens needs permission to read SMS.",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Secondary,
            )
            Spacer(Modifier.height(16.dp))
            if (permissionPermanentlyDenied) {
                Text(
                    "Android has stopped showing the permission prompt. Enable SMS access from app settings to continue.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Warning,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ink.Accent,
                        contentColor = Ink.OnAccent,
                    ),
                ) {
                    Text("Open app settings")
                }
            } else {
                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ink.Accent,
                        contentColor = Ink.OnAccent,
                    ),
                ) {
                    Text("Allow SMS access")
                }
            }
        } else {
            Text(
                "HOW FAR BACK?",
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LOOKBACK_CHOICES.forEach { choice ->
                    Pill(
                        when (choice) {
                            0 -> "Everything"
                            1 -> "1 month"
                            else -> "$choice months"
                        },
                        months == choice,
                    ) { months = choice }
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "SMART CATEGORISATION (OPTIONAL)",
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Paste a key from typesafe.ai and SpendLens can work out categories for shops " +
                    "its built-in list does not know. Only the shop name is ever sent — never " +
                    "amounts, account numbers or your messages. Skip this and everything else " +
                    "still works.",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Muted,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = keyDraft,
                onValueChange = {
                    keyDraft = it
                    onApiKey(it)
                },
                label = { Text("TypeSafe API key") },
                placeholder = { Text("optional", color = Ink.Faint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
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

            Spacer(Modifier.height(24.dp))

            if (progress.running) {
                Text(
                    if (progress.total > 0) {
                        "Reading ${progress.scanned} of ${progress.total} messages · ${progress.imported} transactions found"
                    } else {
                        "Starting…"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Secondary,
                )
                Spacer(Modifier.height(10.dp))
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
                    onClick = { onImport(months) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ink.Accent,
                        contentColor = Ink.OnAccent,
                    ),
                ) {
                    Text("Build my spend history")
                }
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Ink.SurfaceRaised),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Ink.Accent, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = Ink.Primary,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Muted,
            )
        }
    }
}
