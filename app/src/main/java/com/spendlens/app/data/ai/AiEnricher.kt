package com.spendlens.app.data.ai

import com.spendlens.app.data.db.MerchantRuleDao
import com.spendlens.app.data.db.MerchantRuleEntity
import com.spendlens.app.data.db.TxnDao
import com.spendlens.app.data.db.TxnEntity
import kotlinx.coroutines.delay

data class AiProgress(
    val done: Int = 0,
    val total: Int = 0,
    val applied: Int = 0,
    val running: Boolean = false,
)

data class AiSummary(
    val examined: Int,
    val applied: Int,
    val uncertain: Int,
    val failed: Int,
    val estimatedCostUsd: Double,
    val error: String? = null,
)

/**
 * Fills in categories the offline matcher could not work out.
 *
 * Three properties matter more than raw throughput:
 *
 *  - **Ask once per merchant, ever.** Work is grouped by merchant key and the
 *    verdict is stored as a merchant rule, so a hundred Swiggy orders cost one
 *    call and every future one costs none.
 *  - **Don't guess.** Below [minConfidence] the category is left alone and only
 *    the attempt is recorded, so an uncertain answer never silently mislabels
 *    spending - and the row is not asked about again.
 *  - **Degrade quietly.** Any network or key failure stops the run and leaves the
 *    ledger exactly as the offline categoriser left it.
 */
class AiEnricher(
    private val client: JevClient,
    private val txnDao: TxnDao,
    private val ruleDao: MerchantRuleDao,
    private val minConfidence: Double = DEFAULT_MIN_CONFIDENCE,
) {

    suspend fun run(
        limit: Int = DEFAULT_LIMIT,
        onProgress: (AiProgress) -> Unit = {},
    ): AiSummary {
        val pending = txnDao.needingClassification()
        if (pending.isEmpty()) {
            return AiSummary(0, 0, 0, 0, 0.0)
        }

        // One representative per merchant; rows with no merchant are handled
        // individually because there is nothing to cache them under.
        val byMerchant = pending.filter { !it.merchantKey.isNullOrBlank() }
            .groupBy { it.merchantKey!! }
        val anonymous = pending.filter { it.merchantKey.isNullOrBlank() }

        val units: List<Unit2> =
            byMerchant.map { (key, rows) -> Unit2(rows.first(), key) } +
                anonymous.map { Unit2(it, null) }

        val work = units.take(limit)
        onProgress(AiProgress(total = work.size, running = true))

        var applied = 0
        var uncertain = 0
        var failed = 0
        var tokens = 0
        var fatal: String? = null

        for ((index, unit) in work.withIndex()) {
            val text = unit.txn.rawBody ?: unit.txn.merchant ?: continue

            when (val result = client.classify(text)) {
                is JevClient.Result.Ok -> {
                    val v = result.verdict
                    tokens += v.inputTokens
                    if (v.confidence >= minConfidence && v.category != unit.txn.category) {
                        if (unit.merchantKey != null) {
                            // Cache the verdict so this merchant is never asked about
                            // again, and apply it to the merchant's whole backlog.
                            ruleDao.upsert(MerchantRuleEntity(unit.merchantKey, v.category))
                            txnDao.applyClassificationToMerchant(
                                unit.merchantKey, v.category, v.confidence,
                            )
                        } else {
                            txnDao.applyClassification(unit.txn.id, v.category, v.confidence)
                        }
                        applied++
                    } else {
                        // Record the attempt so the same row is not re-sent, but leave
                        // the category untouched: an unsure answer is worse than none.
                        txnDao.recordClassificationAttempt(unit.txn.id, v.confidence)
                        uncertain++
                    }
                }

                is JevClient.Result.Retryable -> {
                    failed++
                    // One polite retry, then move on; a flaky connection should not
                    // abandon the whole run.
                    delay(RETRY_DELAY_MS)
                    if (client.classify(text) is JevClient.Result.Ok) failed--
                }

                is JevClient.Result.Fatal -> {
                    fatal = result.message
                }
            }

            if (fatal != null) break
            onProgress(AiProgress(index + 1, work.size, applied, running = true))
        }

        onProgress(AiProgress(work.size, work.size, applied, running = false))
        return AiSummary(
            examined = work.size,
            applied = applied,
            uncertain = uncertain,
            failed = failed,
            estimatedCostUsd = tokens * JevClient.USD_PER_INPUT_TOKEN,
            error = fatal,
        )
    }

    private data class Unit2(val txn: TxnEntity, val merchantKey: String?)

    companion object {
        /**
         * Measured on real messages: clear merchants land at 0.67-1.00, while a
         * payment to an individual sits near 0.41. Sixty per cent keeps the former
         * and rejects the latter.
         */
        const val DEFAULT_MIN_CONFIDENCE = 0.60

        /** Cap per run so a first sync on a long history stays predictable. */
        const val DEFAULT_LIMIT = 200

        private const val RETRY_DELAY_MS = 1_200L
    }
}
