package com.spendlens.app.data.repo

import android.content.Context
import com.spendlens.app.data.db.AccountEntity
import com.spendlens.app.data.db.AppDatabase
import com.spendlens.app.data.db.BudgetEntity
import com.spendlens.app.data.db.ImportLogEntity
import com.spendlens.app.data.db.MerchantRuleEntity
import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.data.ai.AiEnricher
import com.spendlens.app.data.ai.AiProgress
import com.spendlens.app.data.ai.AiSummary
import com.spendlens.app.data.ai.JevClient
import com.spendlens.app.data.sms.BankRegistry
import com.spendlens.app.data.sms.SmsParser
import com.spendlens.app.data.sms.SmsReader
import com.spendlens.app.domain.AccountKind
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.Direction
import com.spendlens.app.domain.ParseResult
import com.spendlens.app.domain.ParsedTxn
import com.spendlens.app.domain.SkipReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

data class ImportProgress(
    val scanned: Int = 0,
    val total: Int = 0,
    val imported: Int = 0,
    val running: Boolean = false,
)

data class ImportSummary(
    val scanned: Int,
    val imported: Int,
    val duplicates: Int,
    val skipped: Map<SkipReason, Int>,
)

class SpendRepository(private val context: Context) {

    private val db = AppDatabase.get(context)
    private val txnDao = db.txnDao()
    private val accountDao = db.accountDao()
    private val budgetDao = db.budgetDao()
    private val ruleDao = db.merchantRuleDao()
    private val logDao = db.importLogDao()

    val transactions: Flow<List<TxnEntity>> = txnDao.observeAll()
    val accounts: Flow<List<AccountEntity>> = accountDao.observeAll()
    val budgets: Flow<List<BudgetEntity>> = budgetDao.observeAll()
    val rules: Flow<List<MerchantRuleEntity>> = ruleDao.observeAll()
    val lastImport: Flow<ImportLogEntity?> = logDao.observeLatest()

    // ---- Import ---------------------------------------------------------------

    /**
     * Scans the SMS inbox from [sinceMillis] forward and stores every transaction
     * it can parse. Safe to re-run: rows are keyed by the message itself
     * (sender, timestamp and body hash), so an overlapping re-import inserts
     * nothing new.
     */
    suspend fun importHistory(
        sinceMillis: Long,
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportSummary = withContext(Dispatchers.IO) {
        val total = SmsReader.countSince(context, sinceMillis)
        onProgress(ImportProgress(total = total, running = true))

        val ruleMap = ruleDao.getAll().associate { it.merchantKey to it.category }
        val skipped = mutableMapOf<SkipReason, Int>()
        var scanned = 0
        var imported = 0
        var duplicates = 0

        // Phase 1 - read and parse. The content-provider callback is not a coroutine
        // body, so nothing is written to the database from inside it; parsed rows are
        // collected and persisted afterwards.
        val parsed = mutableListOf<ParsedTxn>()
        SmsReader.forEachSince(context, sinceMillis) { msg ->
            scanned++
            when (val result = SmsParser.parse(msg.sender, msg.body, msg.receivedAt)) {
                is ParseResult.Ok -> parsed += result.txn
                is ParseResult.Skipped ->
                    skipped[result.reason] = (skipped[result.reason] ?: 0) + 1
            }
            if (scanned % 50 == 0) {
                onProgress(ImportProgress(scanned, total, imported, running = true))
            }
        }

        // Phase 2 - write, in chunks, so the progress bar keeps moving on a long inbox.
        parsed.chunked(100).forEach { chunk ->
            val keys = chunk.map { "sms:" + sourceSuffix(it) }
            val res = persist(chunk, keys, ruleMap)
            imported += res.first
            duplicates += res.second
            onProgress(ImportProgress(scanned, total, imported, running = true))
        }

        logDao.insert(
            ImportLogEntity(
                ranAt = System.currentTimeMillis(),
                scanned = scanned,
                imported = imported,
                skippedNotBank = skipped[SkipReason.NOT_A_BANK_SENDER] ?: 0,
                skippedPromo = skipped[SkipReason.OTP_OR_PROMO] ?: 0,
                skippedNoAmount = skipped[SkipReason.NO_AMOUNT] ?: 0,
                skippedOther = skipped.filterKeys {
                    it !in setOf(
                        SkipReason.NOT_A_BANK_SENDER,
                        SkipReason.OTP_OR_PROMO,
                        SkipReason.NO_AMOUNT,
                    )
                }.values.sum(),
            ),
        )

        onProgress(ImportProgress(scanned, total, imported, running = false))
        ImportSummary(scanned, imported, duplicates, skipped)
    }

    /** Handles a single live message from the broadcast receiver. */
    suspend fun ingestLive(sender: String, body: String, receivedAt: Long): Boolean =
        withContext(Dispatchers.IO) {
            when (val result = SmsParser.parse(sender, body, receivedAt)) {
                is ParseResult.Ok -> {
                    val ruleMap = ruleDao.getAll().associate { it.merchantKey to it.category }
                    // Same prefix as importHistory on purpose: a message caught live
                    // and then seen again by a later inbox scan must collapse to one
                    // row, not two.
                    val key = "sms:" + sourceSuffix(result.txn)
                    persist(listOf(result.txn), listOf(key), ruleMap).first > 0
                }
                is ParseResult.Skipped -> false
            }
        }

    private suspend fun persist(
        parsed: List<ParsedTxn>,
        sourceKeys: List<String>,
        ruleMap: Map<String, Category>,
    ): Pair<Int, Int> {
        var inserted = 0
        var dupes = 0
        parsed.forEachIndexed { index, txn ->
            val account = ensureAccount(txn)
            val mKey = merchantKey(txn.merchant)
            val category = mKey?.let { ruleMap[it] } ?: txn.category
            val row = TxnEntity(
                sourceKey = sourceKeys[index],
                amountPaise = txn.amountPaise,
                direction = txn.direction,
                category = category,
                merchant = txn.merchant,
                merchantKey = mKey,
                accountId = account,
                occurredAt = txn.occurredAt,
                balancePaise = txn.balancePaise,
                refNo = txn.refNo,
                rawBody = txn.rawBody,
                sender = txn.sender,
            )
            val id = txnDao.insertIgnoring(row)
            if (id > 0) inserted++ else dupes++
            accountDao.touchBalance(account, txn.balancePaise, txn.occurredAt)
        }
        return inserted to dupes
    }

    /** Creates the account row on first sight, so accounts need no manual setup. */
    private suspend fun ensureAccount(txn: ParsedTxn): String {
        val id = accountId(txn.bankKey, txn.accountLast4, txn.accountKind)
        if (accountDao.byId(id) == null) {
            accountDao.upsert(
                AccountEntity(
                    id = id,
                    bankKey = txn.bankKey,
                    bankName = txn.bankName,
                    last4 = txn.accountLast4,
                    kind = txn.accountKind,
                    lastSeenAt = txn.occurredAt,
                ),
            )
        }
        return id
    }

    // ---- Manual entry & corrections ------------------------------------------

    suspend fun addManual(
        amountPaise: Long,
        direction: Direction,
        category: Category,
        merchant: String?,
        accountId: String,
        occurredAt: Long,
        note: String?,
    ) = withContext(Dispatchers.IO) {
        // Cash has no bank behind it, so the wallet it lands in is created here
        // rather than discovered from a message.
        if (accountId == CASH_ACCOUNT_ID && accountDao.byId(accountId) == null) {
            accountDao.upsert(
                AccountEntity(
                    id = CASH_ACCOUNT_ID,
                    bankKey = "cash",
                    bankName = "Cash",
                    last4 = null,
                    kind = AccountKind.WALLET,
                    customName = "Cash",
                    lastSeenAt = occurredAt,
                ),
            )
        }
        txnDao.insertIgnoring(
            TxnEntity(
                sourceKey = "manual:" + UUID.randomUUID(),
                amountPaise = amountPaise,
                direction = direction,
                category = category,
                merchant = merchant,
                merchantKey = merchantKey(merchant),
                accountId = accountId,
                occurredAt = occurredAt,
                balancePaise = null,
                refNo = null,
                note = note,
                isManual = true,
            ),
        )
        Unit
    }

    /**
     * Recategorises one transaction. When [applyToMerchant] is set, the choice is
     * stored as a rule and applied to that merchant's whole history, so the same
     * correction is never needed twice.
     */
    suspend fun recategorise(
        txnId: Long,
        category: Category,
        applyToMerchant: Boolean,
    ) = withContext(Dispatchers.IO) {
        val txn = txnDao.byId(txnId) ?: return@withContext
        val key = txn.merchantKey
        if (applyToMerchant && !key.isNullOrBlank()) {
            ruleDao.upsert(MerchantRuleEntity(merchantKey = key, category = category))
            txnDao.setCategoryForMerchant(key, category)
        } else {
            txnDao.setCategory(txnId, category)
        }
    }

    suspend fun updateTxn(txn: TxnEntity) = withContext(Dispatchers.IO) { txnDao.update(txn) }

    suspend fun deleteTxn(id: Long) = withContext(Dispatchers.IO) { txnDao.delete(id) }

    suspend fun clearRule(merchantKey: String) = withContext(Dispatchers.IO) {
        ruleDao.delete(merchantKey)
    }

    // ---- Accounts & budgets ----------------------------------------------------

    suspend fun renameAccount(id: String, name: String?) = withContext(Dispatchers.IO) {
        accountDao.rename(id, name?.takeIf { it.isNotBlank() })
    }

    suspend fun setAccountHidden(id: String, hidden: Boolean) = withContext(Dispatchers.IO) {
        accountDao.setHidden(id, hidden)
    }

    suspend fun setBudget(category: Category, limitPaise: Long) = withContext(Dispatchers.IO) {
        if (limitPaise <= 0) budgetDao.delete(category)
        else budgetDao.upsert(BudgetEntity(category, limitPaise))
    }

    suspend fun wipeAll() = withContext(Dispatchers.IO) {
        txnDao.deleteAll()
        accountDao.deleteAll()
    }

    suspend fun txnCount(): Int = withContext(Dispatchers.IO) { txnDao.count() }

    // ---- AI categorisation ------------------------------------------------------

    /**
     * Asks Jev about the debits the offline matcher left as Other. Network is only
     * touched from here, and only when the user has switched it on and supplied a
     * key. A failure leaves the ledger untouched.
     */
    suspend fun runAiCategorisation(
        apiKey: String,
        minConfidence: Double,
        onProgress: (AiProgress) -> Unit = {},
    ): AiSummary = withContext(Dispatchers.IO) {
        AiEnricher(
            client = JevClient(apiKey),
            txnDao = txnDao,
            ruleDao = ruleDao,
            minConfidence = minConfidence,
        ).run(onProgress = onProgress)
    }

    suspend fun unclassifiedCount(): Int = withContext(Dispatchers.IO) { txnDao.unclassifiedCount() }

    /** Re-runs the recurrence detector over the whole ledger. */
    suspend fun refreshRecurring() = withContext(Dispatchers.IO) {
        val all = txnDao.getAll()
        val groups = RecurringDetector.detect(all)
        txnDao.clearRecurrence()
        groups.forEach { (txnId, group) -> txnDao.setRecurrenceGroup(txnId, group) }
    }

    companion object {
        /** The synthetic wallet that hand-entered cash lands in. */
        const val CASH_ACCOUNT_ID = "cash:none:WALLET"

        fun accountId(bankKey: String, last4: String?, kind: AccountKind): String =
            "$bankKey:${last4 ?: "none"}:${kind.name}"

        fun accountLabel(account: AccountEntity): String {
            account.customName?.takeIf { it.isNotBlank() }?.let { return it }
            val bank = BankRegistry.byKey(account.bankKey)?.shortName ?: account.bankName
            // Some alerts omit the account number entirely. Saying so beats showing
            // a bare bank name next to a numbered one from the same bank, where the
            // two look like duplicates.
            val suffix = account.last4?.let { " ••$it" } ?: " (no number)"
            val kind = when (account.kind) {
                AccountKind.CARD -> " Card"
                AccountKind.WALLET -> ""
                AccountKind.SAVINGS -> ""
            }
            return "$bank$kind$suffix"
        }

        /** Normalised merchant handle used for grouping, rules and recurrence. */
        fun merchantKey(merchant: String?): String? {
            if (merchant.isNullOrBlank()) return null
            val k = merchant.lowercase().filter { it.isLetterOrDigit() || it == ' ' }
                .replace(Regex("\\s+"), " ")
                .trim()
            return k.ifBlank { null }
        }

        /** Stable per-message handle used to de-duplicate re-imports. */
        private fun sourceSuffix(txn: ParsedTxn): String =
            "${txn.sender}|${txn.occurredAt}|${txn.rawBody.hashCode()}"
    }
}
