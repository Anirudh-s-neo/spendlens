package com.spendlens.app.data.repo

import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.domain.Direction
import com.spendlens.app.domain.Recurrence
import kotlin.math.abs
import kotlin.math.roundToLong

data class RecurringSeries(
    val groupId: String,
    val merchant: String,
    val merchantKey: String,
    val accountId: String,
    val cadence: Recurrence,
    val typicalPaise: Long,
    val occurrences: Int,
    val lastSeenAt: Long,
    val nextExpectedAt: Long,
    val category: com.spendlens.app.domain.Category,
)

/**
 * Finds subscriptions and repeating payments.
 *
 * A series is a merchant paid at least three times from one account, where the
 * gaps cluster around a known cadence and the amounts stay within 15% of the
 * median. Three is the floor on purpose: two payments a month apart is a
 * coincidence, three is a pattern.
 */
object RecurringDetector {

    private const val DAY = 24L * 60 * 60 * 1000
    private const val MIN_OCCURRENCES = 3
    private const val AMOUNT_TOLERANCE = 0.15

    private val CADENCES = listOf(
        Recurrence.WEEKLY to 7.0,
        Recurrence.MONTHLY to 30.4,
        Recurrence.QUARTERLY to 91.3,
        Recurrence.YEARLY to 365.0,
    )

    /** Maps txn id to its recurrence group id, for rows that belong to a series. */
    fun detect(all: List<TxnEntity>): List<Pair<Long, String>> =
        series(all).flatMap { (group, rows) -> rows.map { it.id to group.groupId } }

    fun seriesOf(all: List<TxnEntity>): List<RecurringSeries> = series(all).map { it.first }

    private fun series(all: List<TxnEntity>): List<Pair<RecurringSeries, List<TxnEntity>>> {
        val candidates = all.filter {
            it.direction == Direction.DEBIT && !it.merchantKey.isNullOrBlank()
        }

        return candidates
            .groupBy { it.merchantKey!! to it.accountId }
            .mapNotNull { (key, rowsUnsorted) ->
                val rows = rowsUnsorted.sortedBy { it.occurredAt }
                if (rows.size < MIN_OCCURRENCES) return@mapNotNull null

                val median = medianOf(rows.map { it.amountPaise })
                if (median <= 0) return@mapNotNull null

                // Keep only the payments that sit near the median amount.
                val consistent = rows.filter {
                    abs(it.amountPaise - median).toDouble() / median <= AMOUNT_TOLERANCE
                }
                if (consistent.size < MIN_OCCURRENCES) return@mapNotNull null

                val gapsDays = consistent.zipWithNext { a, b ->
                    (b.occurredAt - a.occurredAt).toDouble() / DAY
                }.filter { it > 0.5 }
                if (gapsDays.size < MIN_OCCURRENCES - 1) return@mapNotNull null

                val medianGap = medianOfDouble(gapsDays)
                // Match the gap to a cadence, allowing 25% drift for billing-date wobble.
                val cadence = CADENCES.firstOrNull { (_, days) ->
                    abs(medianGap - days) / days <= 0.25
                }?.first ?: return@mapNotNull null

                val last = consistent.last()
                val periodDays = CADENCES.first { it.first == cadence }.second
                val groupId = "${key.first}|${key.second}|${cadence.name}"

                RecurringSeries(
                    groupId = groupId,
                    merchant = last.merchant ?: key.first,
                    merchantKey = key.first,
                    accountId = key.second,
                    cadence = cadence,
                    typicalPaise = median,
                    occurrences = consistent.size,
                    lastSeenAt = last.occurredAt,
                    nextExpectedAt = last.occurredAt + (periodDays * DAY).roundToLong(),
                    category = last.category,
                ) to consistent
            }
            .sortedByDescending { it.first.typicalPaise }
    }

    private fun medianOf(values: List<Long>): Long {
        if (values.isEmpty()) return 0
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2
    }

    private fun medianOfDouble(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
    }
}
