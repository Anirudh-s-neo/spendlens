package com.spendlens.app.data.sms

import com.spendlens.app.domain.AccountKind
import com.spendlens.app.domain.Categorizer
import com.spendlens.app.domain.Direction
import com.spendlens.app.domain.ParseResult
import com.spendlens.app.domain.ParsedTxn
import com.spendlens.app.domain.SkipReason
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Turns one bank SMS into a [ParsedTxn], or explains why it could not.
 *
 * Three things naive parsers get wrong, handled explicitly below:
 *  1. Balance leakage - "Rs.500 debited ... Avl Bal Rs.42,318" must record 500,
 *     not 42,318. Balance figures are located first and excluded.
 *  2. Transfer direction - "Rs 500 debited from a/c X and credited to Y" is a
 *     debit, while "Rs 500 credited to your a/c" is a credit. Whichever verb
 *     appears FIRST wins, which resolves both shapes correctly.
 *  3. The word "credit" inside "credit card" is not a direction. Card phrases are
 *     masked before direction detection.
 */
object SmsParser {

    // --- Amounts ---------------------------------------------------------------
    private val CURRENCY_PREFIX = Regex(
        "(?:rs|inr)\\.?\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)|\u20B9\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE,
    )

    /** Keywords after which a money figure is a balance or limit, not the transaction. */
    private val BALANCE_CUES = listOf(
        "avl bal", "avlbal", "available bal", "avbl bal", "avb bal", "a/c bal",
        "ac bal", "account balance", "clear bal", "closing bal", "bal:", "bal is",
        "balance is", "balance:", "total bal", "avl limit", "available limit",
        "climit", "limit is", "outstanding", "min due", "total due",
    )

    private val DEBIT_CUES = listOf(
        "debited", "debit", "spent", "withdrawn", "withdrawal", "paid to", "paid at",
        "payment of", "purchase", "txn of", "sent to", "transferred to", "trf to",
        "deducted", "charged", "used at", "used for",
    )

    private val CREDIT_CUES = listOf(
        "credited", "received", "deposited", "refund", "reversed", "reversal",
        "has been credited",
    )

    private val FAILURE_CUES = listOf(
        "failed", "declined", "unsuccessful", "not processed", "could not be processed",
        "rejected", "timed out", "has been cancelled", "insufficient",
    )

    private val PROMO_CUES = listOf(
        "otp", "one time password", "one-time password", "verification code",
        "do not share", "never share", "dont share",
        "offer", "discount", "sale is live", "lucky", "winner",
        "apply now", "click here", "bit.ly", "tinyurl", "t&c apply", "tnc apply",
        "pre-approved", "preapproved", "eligible for a", "avail a loan",
        "interest rate", "upgrade your", "limited period",
        "download the app", "refer and earn", "congratulations",
    )

    // --- Identifiers ------------------------------------------------------------
    private val ACCOUNT_RE = Regex(
        "(?:a/c|ac|acct|account)\\.?\\s*(?:no\\.?|number)?\\s*[:.#]?\\s*(?:x+|\\*+)?(\\d{3,6})",
        RegexOption.IGNORE_CASE,
    )
    private val CARD_RE = Regex(
        "(?:card|ccard|dcard)\\s*(?:no\\.?|ending(?:\\s+in)?|xx)?\\s*[:.#]?\\s*(?:x+|\\*+)?(\\d{3,6})",
        RegexOption.IGNORE_CASE,
    )
    private val REF_RE = Regex(
        "(?:ref|rrn|utr|txn|transaction)\\s*(?:no\\.?|id|ref)?\\s*[:.#]?\\s*([A-Za-z0-9]{6,22})",
        RegexOption.IGNORE_CASE,
    )

    // --- Merchant ----------------------------------------------------------------
    private val VPA_RE = Regex("([A-Za-z0-9][A-Za-z0-9._-]{2,30})@[A-Za-z]{2,12}")
    private val MERCHANT_PATTERNS = listOf(
        Regex(
            "\\bat\\s+([A-Za-z0-9][A-Za-z0-9&.'\\-_ ]{2,40}?)(?=\\s+on\\b|\\s+dated\\b|\\s+ref\\b|\\s*[.;,]|$)",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "\\b(?:to|towards)\\s+([A-Za-z][A-Za-z0-9&.'\\-_ ]{2,40}?)(?=\\s+on\\b|\\s+ref\\b|\\s+upi\\b|\\s*[.;,]|$)",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "\\binfo\\s*[:\\-]\\s*([A-Za-z0-9][A-Za-z0-9&.'\\-_ /]{2,40})",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "\\bupi/(?:p2a|p2m)?/?\\d*/([A-Za-z][A-Za-z0-9 ._-]{2,30})",
            RegexOption.IGNORE_CASE,
        ),
    )

    private val NOISE_MERCHANTS = setOf(
        "your account", "your a/c", "a/c", "account", "you", "self", "beneficiary",
        "upi", "imps", "neft", "rtgs", "bank", "the bank", "payee", "your card",
    )

    private val TRAILING_REF = Regex("\\s+(ref|txn|upi|rrn|utr)\\b.*$", RegexOption.IGNORE_CASE)
    private val MULTISPACE = Regex("\\s+")

    fun parse(sender: String, body: String, receivedAt: Long): ParseResult {
        val bank = BankRegistry.lookup(sender)
            ?: return ParseResult.Skipped(SkipReason.NOT_A_BANK_SENDER)

        val raw = body.trim()
        val lower = raw.lowercase()

        // "credit card" must not read as a credit; mask card phrases first.
        val masked = lower
            .replace("credit card", "ccard")
            .replace("creditcard", "ccard")
            .replace("debit card", "dcard")
            .replace("debitcard", "dcard")
            .replace("credit limit", "climit")

        if (FAILURE_CUES.any { masked.contains(it) }) {
            return ParseResult.Skipped(SkipReason.FAILED_OR_DECLINED)
        }
        if (PROMO_CUES.any { masked.contains(it) }) {
            return ParseResult.Skipped(SkipReason.OTP_OR_PROMO)
        }

        // --- 1. Locate every money figure, tagging which ones are balances --------
        val figures = buildList {
            CURRENCY_PREFIX.findAll(raw).forEach { m ->
                val text = m.groupValues[1].ifBlank { m.groupValues[2] }
                if (text.isNotBlank()) {
                    toPaise(text)?.let { add(Figure(m.range.first, it)) }
                }
            }
        }
        if (figures.isEmpty()) return ParseResult.Skipped(SkipReason.NO_AMOUNT)

        val balanceCueSpans = BALANCE_CUES.mapNotNull { cue ->
            val i = masked.indexOf(cue)
            if (i >= 0) i + cue.length else null
        }
        // A figure is a balance when a balance cue ends just before it.
        fun isBalance(f: Figure) = balanceCueSpans.any { end -> f.index >= end - 1 && f.index - end <= 12 }

        val txnFigures = figures.filterNot { isBalance(it) }
        val balancePaise = figures.firstOrNull { isBalance(it) }?.paise

        if (txnFigures.isEmpty()) return ParseResult.Skipped(SkipReason.BALANCE_ONLY)

        // --- 2. Direction: whichever verb appears first ---------------------------
        val debitAt = DEBIT_CUES.mapNotNull { c -> masked.indexOf(c).takeIf { it >= 0 } }.minOrNull()
        val creditAt = CREDIT_CUES.mapNotNull { c -> masked.indexOf(c).takeIf { it >= 0 } }.minOrNull()
        val direction = when {
            debitAt != null && creditAt != null ->
                if (debitAt <= creditAt) Direction.DEBIT else Direction.CREDIT
            debitAt != null -> Direction.DEBIT
            creditAt != null -> Direction.CREDIT
            else -> return ParseResult.Skipped(SkipReason.NO_DIRECTION)
        }

        // --- 3. Amount: the non-balance figure nearest the direction verb ---------
        val anchor = (if (direction == Direction.DEBIT) debitAt else creditAt) ?: 0
        val amountPaise = txnFigures.minByOrNull { kotlin.math.abs(it.index - anchor) }?.paise ?: 0L
        if (amountPaise <= 0L) return ParseResult.Skipped(SkipReason.NO_AMOUNT)

        // --- 4. Account identity (drives multi-account segregation) ---------------
        val cardLast4 = CARD_RE.find(masked)?.groupValues?.get(1)
        val acLast4 = ACCOUNT_RE.find(masked)?.groupValues?.get(1)
        val looksLikeCard = masked.contains("ccard") || cardLast4 != null
        val kind = when {
            bank.defaultKind == AccountKind.CARD -> AccountKind.CARD
            bank.defaultKind == AccountKind.WALLET -> AccountKind.WALLET
            looksLikeCard && acLast4 == null -> AccountKind.CARD
            else -> bank.defaultKind
        }
        val last4 = (if (kind == AccountKind.CARD) cardLast4 ?: acLast4 else acLast4 ?: cardLast4)
            ?.takeLast(4)

        val merchant = extractMerchant(raw)
        val refNo = REF_RE.find(raw)?.groupValues?.get(1)

        val category = Categorizer.categorise(
            merchant = merchant,
            body = masked,
            direction = direction,
            kind = kind,
        )

        return ParseResult.Ok(
            ParsedTxn(
                amountPaise = amountPaise,
                direction = direction,
                merchant = merchant,
                bankKey = bank.key,
                bankName = bank.displayName,
                accountLast4 = last4,
                accountKind = kind,
                balancePaise = balancePaise,
                refNo = refNo,
                occurredAt = receivedAt,
                category = category,
                rawBody = raw,
                sender = sender,
            ),
        )
    }

    private data class Figure(val index: Int, val paise: Long)

    private fun toPaise(text: String): Long? = try {
        BigDecimal(text.replace(",", ""))
            .multiply(BigDecimal(100))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    } catch (_: Exception) {
        null
    }

    private fun extractMerchant(raw: String): String? {
        VPA_RE.find(raw)?.let { m -> clean(m.groupValues[1])?.let { return it } }
        for (pattern in MERCHANT_PATTERNS) {
            clean(pattern.find(raw)?.groupValues?.get(1))?.let { return it }
        }
        return null
    }

    private fun clean(input: String?): String? {
        if (input.isNullOrBlank()) return null
        var s = input.trim().trim('.', ',', ';', ':', '-', '_', '/')
            .replace(MULTISPACE, " ")
        if (s.length < 3 || s.length > 40) return null
        if (s.all { it.isDigit() }) return null
        if (s.lowercase() in NOISE_MERCHANTS) return null
        s = s.replace(TRAILING_REF, "").trim()
        if (s.length < 3) return null
        // Bank SMS is usually shouted; title-case it for the UI.
        return if (s.none { it.isLowerCase() }) {
            s.split(" ").joinToString(" ") { w ->
                if (w.length <= 1) w else w.lowercase().replaceFirstChar { it.uppercase() }
            }
        } else {
            s
        }
    }
}
