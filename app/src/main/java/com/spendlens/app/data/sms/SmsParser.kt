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
 * Four things that bite in production, each handled explicitly and covered by a
 * test in SmsParserTest:
 *
 *  1. Abbreviated direction. Bank of Baroda and others write "Dr." and "Cr."
 *     rather than "debited"/"credited". Cues are matched on word boundaries so
 *     two-letter abbreviations are usable without "dr" also firing inside
 *     "address".
 *  2. Balance leakage. "Rs.500 debited ... Avl Bal Rs.42,318" must record 500.
 *     Balance figures are found with a regex that spans cue *and* number, over
 *     the original text, so no index bookkeeping can drift.
 *  3. Transfer direction. "Rs 500 Dr. from a/c X and Cr. to Y" is a debit while
 *     "Rs 500 credited to your a/c" is a credit: whichever verb appears FIRST
 *     wins, which resolves both shapes.
 *  4. "Credit card" is not a credit. Card phrases are masked before direction
 *     detection, and the mask preserves string length so offsets stay aligned
 *     with the original text.
 */
object SmsParser {

    // --- Amounts ---------------------------------------------------------------
    private val CURRENCY_PREFIX = Regex(
        "(?:rs|inr)\\.?\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)|\u20B9\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Matches a balance/limit cue together with the figure that belongs to it, so a
     * figure is classified by whether it falls inside one of these spans. Ordered
     * longest-first: `available credit limit` must win over bare `limit`.
     */
    private val BALANCE_AMOUNT = Regex(
        "\\b(?:" +
            "avl\\.?\\s*bal(?:ance)?|avlbal|avbl\\.?\\s*bal(?:ance)?|" +
            "available\\s+bal(?:ance)?|available\\s+credit\\s+limit|available\\s+limit|" +
            "credit\\s+limit|avl\\.?\\s*limit|a\\/?c\\s*bal(?:ance)?|" +
            "clos(?:ing)?\\s*bal(?:ance)?|clear(?:ed)?\\s*bal(?:ance)?|total\\s+bal(?:ance)?|" +
            "current\\s+outstanding|outstanding|min(?:imum)?\\s+due|total\\s+due|" +
            "bal(?:ance)?|limit" +
            ")\\s*(?:is|:|-)?\\s*(?:rs|inr|\u20B9)?\\s*\\.?\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE,
    )

    // Word-boundary matched so "dr"/"cr" are safe: "address" contains the letters
    // "dr" but not as a whole word.
    private val DEBIT_RE = Regex(
        "\\b(?:debited|debit|dr|withdrawn|withdrawal|wdl|spent|paid|purchase|purchased|" +
            "deducted|charged|sent|transferred|trf|used\\s+at|used\\s+for|payment\\s+of|txn\\s+of)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val CREDIT_RE = Regex(
        "\\b(?:credited|credit|cr|received|deposited|refund(?:ed)?|reversed|reversal)\\b",
        RegexOption.IGNORE_CASE,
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
        "\\b(?:a\\/c|ac|acct|account)\\b\\.?\\s*(?:no\\.?|number)?\\s*[:.#]?\\s*(?:x+|\\*+)?(\\d{3,6})",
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
            "\\b(?:to|towards)\\s+([A-Za-z][A-Za-z0-9&.'\\-_ ]{2,40}?)(?=\\s+on\\b|\\s+ref\\b|\\s+upi\\b|\\s+info\\b|\\s*[.;,]|$)",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "\\bfrom\\s+([A-Za-z][A-Za-z&.'\\- ]{2,40}?)(?=\\s+on\\b|\\s+ref\\b|\\s+info\\b|\\s*[.;,]|$)",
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
        "a/c bal", "avl bal", "call", "info",
    )

    private val TRAILING_REF = Regex("\\s+(ref|txn|upi|rrn|utr|info)\\b.*$", RegexOption.IGNORE_CASE)
    private val MULTISPACE = Regex("\\s+")

    fun parse(sender: String, body: String, receivedAt: Long): ParseResult {
        val bank = BankRegistry.lookup(sender)
            ?: return ParseResult.Skipped(SkipReason.NOT_A_BANK_SENDER)

        val raw = body.trim()
        val masked = maskCardPhrases(raw.lowercase())

        if (FAILURE_CUES.any { masked.contains(it) }) {
            return ParseResult.Skipped(SkipReason.FAILED_OR_DECLINED)
        }
        if (PROMO_CUES.any { masked.contains(it) }) {
            return ParseResult.Skipped(SkipReason.OTP_OR_PROMO)
        }

        // --- 1. Every money figure, and which spans are balances -----------------
        val figures = buildList {
            CURRENCY_PREFIX.findAll(raw).forEach { m ->
                val text = m.groupValues[1].ifBlank { m.groupValues[2] }
                if (text.isNotBlank()) toPaise(text)?.let { add(Figure(m.range.first, it)) }
            }
        }
        if (figures.isEmpty()) return ParseResult.Skipped(SkipReason.NO_AMOUNT)

        // Balance spans are found on `raw`, covering cue and number together, so
        // there is no offset arithmetic that could drift.
        val balanceSpans = BALANCE_AMOUNT.findAll(raw).map { it.range }.toList()
        fun isBalance(f: Figure) = balanceSpans.any { f.index in it }

        val txnFigures = figures.filterNot { isBalance(it) }
        val balancePaise = figures.firstOrNull { isBalance(it) }?.paise

        if (txnFigures.isEmpty()) return ParseResult.Skipped(SkipReason.BALANCE_ONLY)

        // --- 2. Direction: whichever verb appears first --------------------------
        val debitAt = DEBIT_RE.find(masked)?.range?.first
        val creditAt = CREDIT_RE.find(masked)?.range?.first
        val direction = when {
            debitAt != null && creditAt != null ->
                if (debitAt <= creditAt) Direction.DEBIT else Direction.CREDIT
            debitAt != null -> Direction.DEBIT
            creditAt != null -> Direction.CREDIT
            else -> return ParseResult.Skipped(SkipReason.NO_DIRECTION)
        }

        // --- 3. Amount: the non-balance figure nearest the direction verb --------
        val anchor = (if (direction == Direction.DEBIT) debitAt else creditAt) ?: 0
        val amountPaise = txnFigures.minByOrNull { kotlin.math.abs(it.index - anchor) }?.paise ?: 0L
        if (amountPaise <= 0L) return ParseResult.Skipped(SkipReason.NO_AMOUNT)

        // --- 4. Account identity (drives multi-account segregation) --------------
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

    /**
     * Blanks out card phrases so "credit card" cannot read as a credit, padding each
     * replacement back to the original width. Equal length matters: direction
     * offsets are taken from this string and compared against figure offsets taken
     * from the original, so the two must stay in step.
     */
    private fun maskCardPhrases(lower: String): String {
        var out = lower
        listOf(
            "credit card" to "ccard",
            "creditcard" to "ccard",
            "credit limit" to "climit",
            "debit card" to "dcard",
            "debitcard" to "dcard",
        ).forEach { (phrase, token) ->
            if (out.contains(phrase)) {
                out = out.replace(phrase, token.padEnd(phrase.length))
            }
        }
        return out
    }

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
