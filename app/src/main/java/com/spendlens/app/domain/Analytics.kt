package com.spendlens.app.domain

import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.util.DateUtil

data class CategorySlice(
    val category: Category,
    val totalPaise: Long,
    val count: Int,
    val share: Float,
)

data class MerchantSlice(
    val merchantKey: String,
    val merchant: String,
    val totalPaise: Long,
    val count: Int,
)

data class AccountSlice(
    val accountId: String,
    val spentPaise: Long,
    val receivedPaise: Long,
    val count: Int,
)

data class TimeBucket(
    val startMillis: Long,
    val label: String,
    val totalPaise: Long,
    /** Per-category split, used by the stacked trend. */
    val byCategory: Map<Category, Long> = emptyMap(),
)

data class Totals(
    val spentPaise: Long,
    val receivedPaise: Long,
    val txnCount: Int,
) {
    val netPaise: Long get() = receivedPaise - spentPaise
}

object Analytics {

    /** Spend excludes credits and, by convention, anything marked as a transfer. */
    fun totals(txns: List<TxnEntity>): Totals = Totals(
        spentPaise = txns.filter { it.direction == Direction.DEBIT && it.category != Category.TRANSFER }
            .sumOf { it.amountPaise },
        receivedPaise = txns.filter { it.direction == Direction.CREDIT }.sumOf { it.amountPaise },
        txnCount = txns.size,
    )

    fun byCategory(txns: List<TxnEntity>): List<CategorySlice> {
        val debits = txns.filter { it.direction == Direction.DEBIT && it.category != Category.TRANSFER }
        val total = debits.sumOf { it.amountPaise }.coerceAtLeast(1L)
        return debits.groupBy { it.category }
            .map { (category, rows) ->
                val sum = rows.sumOf { it.amountPaise }
                CategorySlice(category, sum, rows.size, sum.toFloat() / total)
            }
            .sortedByDescending { it.totalPaise }
    }

    fun topMerchants(txns: List<TxnEntity>, limit: Int = 8): List<MerchantSlice> =
        txns.filter { it.direction == Direction.DEBIT && !it.merchantKey.isNullOrBlank() }
            .groupBy { it.merchantKey!! }
            .map { (key, rows) ->
                MerchantSlice(
                    merchantKey = key,
                    merchant = rows.firstOrNull { !it.merchant.isNullOrBlank() }?.merchant ?: key,
                    totalPaise = rows.sumOf { it.amountPaise },
                    count = rows.size,
                )
            }
            .sortedByDescending { it.totalPaise }
            .take(limit)

    fun byAccount(txns: List<TxnEntity>): List<AccountSlice> =
        txns.groupBy { it.accountId }
            .map { (id, rows) ->
                AccountSlice(
                    accountId = id,
                    spentPaise = rows.filter { it.direction == Direction.DEBIT && it.category != Category.TRANSFER }
                        .sumOf { it.amountPaise },
                    receivedPaise = rows.filter { it.direction == Direction.CREDIT }.sumOf { it.amountPaise },
                    count = rows.size,
                )
            }
            .sortedByDescending { it.spentPaise }

    /**
     * Daily spend buckets across [range], including days with no spend so the
     * x-axis stays evenly spaced rather than skipping quiet days.
     */
    fun dailySpend(txns: List<TxnEntity>, range: LongRange): List<TimeBucket> {
        val debits = txns.filter { it.direction == Direction.DEBIT && it.category != Category.TRANSFER }
        if (debits.isEmpty()) return emptyList()
        val from = if (range.first <= 0) debits.minOf { it.occurredAt } else range.first
        val to = if (range.last == Long.MAX_VALUE) debits.maxOf { it.occurredAt } else range.last
        val grouped = debits.groupBy { DateUtil.startOfDay(it.occurredAt) }
        return DateUtil.daysBetween(from, to).map { day ->
            TimeBucket(
                startMillis = day,
                label = DateUtil.dayLabel(day),
                totalPaise = grouped[day]?.sumOf { it.amountPaise } ?: 0L,
            )
        }
    }

    /**
     * Monthly spend buckets with a per-category split.
     *
     * [stackCategories] is computed from the whole dataset rather than per month,
     * so a category keeps the same colour as you scroll through months instead of
     * the stack repainting itself.
     */
    fun monthlySpend(
        txns: List<TxnEntity>,
        stackCategories: List<Category> = emptyList(),
    ): List<TimeBucket> {
        val debits = txns.filter { it.direction == Direction.DEBIT && it.category != Category.TRANSFER }
        if (debits.isEmpty()) return emptyList()
        val from = debits.minOf { it.occurredAt }
        val to = debits.maxOf { it.occurredAt }
        val grouped = debits.groupBy { DateUtil.startOfMonth(it.occurredAt) }

        return DateUtil.monthsBetween(from, to).map { month ->
            val rows = grouped[month].orEmpty()
            val split = if (stackCategories.isEmpty()) {
                emptyMap()
            } else {
                buildMap {
                    stackCategories.forEach { c ->
                        put(c, rows.filter { it.category == c }.sumOf { it.amountPaise })
                    }
                    // Everything outside the stacked set is folded into one bucket,
                    // rather than generating extra colours beyond the validated set.
                    val others = rows.filter { it.category !in stackCategories }.sumOf { it.amountPaise }
                    if (others > 0) put(Category.OTHER, others)
                }
            }
            TimeBucket(
                startMillis = month,
                label = DateUtil.monthShort(month),
                totalPaise = rows.sumOf { it.amountPaise },
                byCategory = split,
            )
        }
    }

    /**
     * The categories that get their own colour in the stacked trend. Capped at five
     * because colour identity stops being reliable past a handful of hues.
     */
    fun stackCategories(txns: List<TxnEntity>, limit: Int = 5): List<Category> =
        byCategory(txns).take(limit).map { it.category }.filter { it != Category.OTHER }

    /** Average spend per active day, used for the pace projection. */
    fun dailyBurnPaise(txns: List<TxnEntity>, range: LongRange, now: Long): Long {
        val spent = totals(txns).spentPaise
        if (spent <= 0) return 0
        val from = if (range.first <= 0) txns.minOfOrNull { it.occurredAt } ?: now else range.first
        val elapsedDays = ((minOf(now, range.last) - from) / (24.0 * 60 * 60 * 1000)).coerceAtLeast(1.0)
        return (spent / elapsedDays).toLong()
    }

    /** Projected end-of-period spend if the current pace holds. */
    fun projectedPaise(txns: List<TxnEntity>, range: LongRange, now: Long): Long {
        if (range.last == Long.MAX_VALUE) return totals(txns).spentPaise
        val burn = dailyBurnPaise(txns, range, now)
        val remainingDays = ((range.last - now) / (24.0 * 60 * 60 * 1000)).coerceAtLeast(0.0)
        return totals(txns).spentPaise + (burn * remainingDays).toLong()
    }
}
