package com.spendlens.app.domain

import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.util.DateUtil

enum class DatePreset(val label: String) {
    THIS_MONTH("This month"),
    LAST_MONTH("Last month"),
    LAST_7("Last 7 days"),
    LAST_30("Last 30 days"),
    LAST_90("Last 90 days"),
    THIS_YEAR("This year"),
    ALL_TIME("All time"),
    CUSTOM("Custom range"),
}

enum class DirectionFilter(val label: String) {
    ALL("Money in & out"),
    DEBIT("Spends only"),
    CREDIT("Income only"),
}

enum class SortOrder(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    HIGHEST("Highest amount"),
    LOWEST("Lowest amount"),
}

/**
 * The single filter object every screen reads from, so a filter set in one place
 * holds everywhere instead of each screen keeping its own idea of "this month".
 */
data class TxnFilter(
    val preset: DatePreset = DatePreset.THIS_MONTH,
    val customFrom: Long? = null,
    val customTo: Long? = null,
    /** Empty means every account. */
    val accountIds: Set<String> = emptySet(),
    /** Empty means every category. */
    val categories: Set<Category> = emptySet(),
    val direction: DirectionFilter = DirectionFilter.ALL,
    val minPaise: Long? = null,
    val maxPaise: Long? = null,
    val query: String = "",
    val recurringOnly: Boolean = false,
    /**
     * Self-transfers between your own accounts are money moving, not money spent,
     * so they are excluded from totals unless asked for.
     */
    val includeTransfers: Boolean = false,
    val sort: SortOrder = SortOrder.NEWEST,
) {

    val isNarrowed: Boolean
        get() = accountIds.isNotEmpty() || categories.isNotEmpty() ||
            direction != DirectionFilter.ALL || minPaise != null || maxPaise != null ||
            query.isNotBlank() || recurringOnly || includeTransfers

    /** Count of active non-date filters, for the badge on the filter button. */
    val activeCount: Int
        get() = listOf(
            accountIds.isNotEmpty(),
            categories.isNotEmpty(),
            direction != DirectionFilter.ALL,
            minPaise != null || maxPaise != null,
            query.isNotBlank(),
            recurringOnly,
            includeTransfers,
        ).count { it }

    fun range(now: Long = System.currentTimeMillis()): LongRange = when (preset) {
        DatePreset.THIS_MONTH -> DateUtil.startOfMonth(now)..DateUtil.endOfMonth(now)
        DatePreset.LAST_MONTH -> {
            val prev = DateUtil.addMonths(now, -1)
            DateUtil.startOfMonth(prev)..DateUtil.endOfMonth(prev)
        }
        DatePreset.LAST_7 -> DateUtil.startOfDay(DateUtil.addDays(now, -6))..DateUtil.endOfDay(now)
        DatePreset.LAST_30 -> DateUtil.startOfDay(DateUtil.addDays(now, -29))..DateUtil.endOfDay(now)
        DatePreset.LAST_90 -> DateUtil.startOfDay(DateUtil.addDays(now, -89))..DateUtil.endOfDay(now)
        DatePreset.THIS_YEAR -> DateUtil.startOfYear(now)..DateUtil.endOfDay(now)
        DatePreset.ALL_TIME -> 0L..Long.MAX_VALUE
        DatePreset.CUSTOM -> {
            val from = customFrom ?: DateUtil.startOfMonth(now)
            val to = customTo ?: DateUtil.endOfDay(now)
            from..to
        }
    }

    /** The equivalent window one period earlier, for "vs last period" deltas. */
    fun previousRange(now: Long = System.currentTimeMillis()): LongRange? = when (preset) {
        DatePreset.THIS_MONTH -> {
            val prev = DateUtil.addMonths(now, -1)
            DateUtil.startOfMonth(prev)..DateUtil.endOfMonth(prev)
        }
        DatePreset.LAST_MONTH -> {
            val prev = DateUtil.addMonths(now, -2)
            DateUtil.startOfMonth(prev)..DateUtil.endOfMonth(prev)
        }
        DatePreset.LAST_7, DatePreset.LAST_30, DatePreset.LAST_90 -> {
            val r = range(now)
            val span = r.last - r.first
            (r.first - span - 1)..(r.first - 1)
        }
        else -> null
    }
}

object FilterEngine {

    /** Applies [filter] to [all], honouring hidden accounts. */
    fun apply(
        all: List<TxnEntity>,
        filter: TxnFilter,
        hiddenAccountIds: Set<String> = emptySet(),
        now: Long = System.currentTimeMillis(),
    ): List<TxnEntity> {
        val range = filter.range(now)
        val q = filter.query.trim().lowercase()

        val filtered = all.asSequence()
            .filter { it.occurredAt in range }
            .filter { it.accountId !in hiddenAccountIds || filter.accountIds.contains(it.accountId) }
            .filter { filter.accountIds.isEmpty() || it.accountId in filter.accountIds }
            .filter { filter.categories.isEmpty() || it.category in filter.categories }
            .filter {
                when (filter.direction) {
                    DirectionFilter.ALL -> true
                    DirectionFilter.DEBIT -> it.direction == Direction.DEBIT
                    DirectionFilter.CREDIT -> it.direction == Direction.CREDIT
                }
            }
            .filter { filter.minPaise == null || it.amountPaise >= filter.minPaise }
            .filter { filter.maxPaise == null || it.amountPaise <= filter.maxPaise }
            .filter { !filter.recurringOnly || it.recurrenceGroup != null }
            .filter {
                // Transfers are hidden by default, but never hidden when the user has
                // explicitly filtered to the Transfers category.
                filter.includeTransfers ||
                    it.category != Category.TRANSFER ||
                    filter.categories.contains(Category.TRANSFER)
            }
            .filter {
                q.isEmpty() ||
                    it.merchant?.lowercase()?.contains(q) == true ||
                    it.note?.lowercase()?.contains(q) == true ||
                    it.category.label.lowercase().contains(q) ||
                    it.rawBody?.lowercase()?.contains(q) == true
            }
            .toList()

        return when (filter.sort) {
            SortOrder.NEWEST -> filtered.sortedByDescending { it.occurredAt }
            SortOrder.OLDEST -> filtered.sortedBy { it.occurredAt }
            SortOrder.HIGHEST -> filtered.sortedByDescending { it.amountPaise }
            SortOrder.LOWEST -> filtered.sortedBy { it.amountPaise }
        }
    }
}
