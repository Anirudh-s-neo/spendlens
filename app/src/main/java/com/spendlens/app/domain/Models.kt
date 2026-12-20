package com.spendlens.app.domain

enum class Direction { DEBIT, CREDIT }

enum class AccountKind { SAVINGS, CARD, WALLET }

enum class Recurrence { WEEKLY, MONTHLY, QUARTERLY, YEARLY }

/** One parsed money movement, before it is persisted. */
data class ParsedTxn(
    val amountPaise: Long,
    val direction: Direction,
    val merchant: String?,
    val bankKey: String,
    val bankName: String,
    val accountLast4: String?,
    val accountKind: AccountKind,
    val balancePaise: Long?,
    val refNo: String?,
    val occurredAt: Long,
    val category: Category,
    val rawBody: String,
    val sender: String,
)

/** Why a message was skipped - surfaced in Settings so parsing is auditable. */
enum class SkipReason {
    NOT_A_BANK_SENDER,
    OTP_OR_PROMO,
    NO_AMOUNT,
    NO_DIRECTION,
    BALANCE_ONLY,
    FAILED_OR_DECLINED,
    DUPLICATE,
}

sealed interface ParseResult {
    data class Ok(val txn: ParsedTxn) : ParseResult
    data class Skipped(val reason: SkipReason) : ParseResult
}
