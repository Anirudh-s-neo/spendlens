package com.spendlens.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.domain.Direction
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.util.DateUtil
import com.spendlens.app.util.Money

@Composable
fun TxnRow(
    txn: TxnEntity,
    accountLabel: String,
    modifier: Modifier = Modifier,
    showDate: Boolean = false,
    onClick: () -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryChip(txn.category)
        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    // Falling back to the category name made every unnamed row read
                    // "Income / Income - BoB", which says nothing twice.
                    txn.merchant
                        ?: if (txn.direction == Direction.CREDIT) "Money received" else "Payment",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Ink.Primary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (txn.recurrenceGroup != null) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Filled.Autorenew,
                        contentDescription = "Recurring",
                        tint = Ink.Muted,
                        modifier = Modifier.size(13.dp),
                    )
                }
                if (txn.isManual) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Filled.EditNote,
                        contentDescription = "Added by hand",
                        tint = Ink.Muted,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                buildString {
                    append(txn.category.label)
                    append(" · ")
                    append(accountLabel)
                    if (showDate) {
                        append(" · ")
                        append(DateUtil.dayLabel(txn.occurredAt))
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            val isCredit = txn.direction == Direction.CREDIT
            Text(
                (if (isCredit) "+" else "") + Money.formatExact(txn.amountPaise),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = if (isCredit) Ink.Income else Ink.Spend,
            )
            if (txn.balancePaise != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "bal " + Money.compact(txn.balancePaise),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = Ink.Faint,
                )
            }
        }
    }
}

/** Day grouping header used by the transaction list. */
@Composable
fun DayHeader(dayMillis: Long, totalPaise: Long, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            DateUtil.dayHeader(dayMillis).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = Ink.Muted,
        )
        Text(
            Money.format(totalPaise),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = Ink.Faint,
        )
    }
}
