package com.spendlens.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.spendlens.app.domain.AccountKind
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.Direction

/**
 * One money movement.
 *
 * [sourceKey] is the de-duplication handle: `sms:<sender>|<timestamp>|<body hash>`
 * for parsed messages and `manual:<uuid>` for hand-entered ones. Keying on the
 * message itself means a re-import never double-counts and a message caught live
 * is not stored again by a later inbox scan, while two genuinely distinct payments
 * of the same amount in the same minute are both kept.
 */
@Entity(
    tableName = "txn",
    indices = [
        Index(value = ["sourceKey"], unique = true),
        Index(value = ["occurredAt"]),
        Index(value = ["accountId"]),
        Index(value = ["category"]),
        Index(value = ["merchantKey"]),
    ],
)
data class TxnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceKey: String,
    val amountPaise: Long,
    val direction: Direction,
    val category: Category,
    val merchant: String?,
    /** Lowercased, punctuation-stripped merchant used for grouping and rules. */
    val merchantKey: String?,
    val accountId: String,
    val occurredAt: Long,
    val balancePaise: Long?,
    val refNo: String?,
    val note: String? = null,
    val isManual: Boolean = false,
    /**
     * Confidence Jev returned for this row's category, or null if never asked.
     * Storing it stops the same transaction being re-sent on every sync, and
     * distinguishes "classified confidently" from "asked, still unsure".
     */
    val aiConfidence: Double? = null,
    /** Set by the recurring detector; null when the txn is a one-off. */
    val recurrenceGroup: String? = null,
    val rawBody: String? = null,
    val sender: String? = null,
)

/**
 * A bank account or card, discovered from the messages themselves rather than
 * configured by hand. [id] is `bankKey:last4:kind`, so an HDFC savings account and
 * an HDFC credit card are two distinct accounts.
 */
@Entity(tableName = "account")
data class AccountEntity(
    @PrimaryKey val id: String,
    val bankKey: String,
    val bankName: String,
    val last4: String?,
    val kind: AccountKind,
    /** User-overridable label; falls back to bank + last4 when null. */
    val customName: String? = null,
    val isHidden: Boolean = false,
    val lastBalancePaise: Long? = null,
    val lastSeenAt: Long = 0,
)

@Entity(tableName = "budget")
data class BudgetEntity(
    @PrimaryKey val category: Category,
    val limitPaise: Long,
)

/** A user correction: "everything from this merchant is actually <category>". */
@Entity(tableName = "merchant_rule")
data class MerchantRuleEntity(
    @PrimaryKey val merchantKey: String,
    val category: Category,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Counts of why messages were skipped, so parsing coverage is auditable. */
@Entity(tableName = "import_log")
data class ImportLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ranAt: Long,
    val scanned: Int,
    val imported: Int,
    val skippedNotBank: Int,
    val skippedPromo: Int,
    val skippedNoAmount: Int,
    val skippedOther: Int,
)
