package com.spendlens.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.spendlens.app.data.db.AccountEntity
import com.spendlens.app.data.db.BudgetEntity
import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.data.ai.AiProgress
import com.spendlens.app.data.repo.ImportProgress
import com.spendlens.app.data.repo.RecurringDetector
import com.spendlens.app.data.repo.RecurringSeries
import com.spendlens.app.data.repo.Settings
import com.spendlens.app.data.repo.SettingsStore
import com.spendlens.app.data.repo.SpendRepository
import com.spendlens.app.domain.Analytics
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.CategorySlice
import com.spendlens.app.domain.Direction
import com.spendlens.app.domain.FilterEngine
import com.spendlens.app.domain.MerchantSlice
import com.spendlens.app.domain.TimeBucket
import com.spendlens.app.domain.Totals
import com.spendlens.app.domain.TxnFilter
import com.spendlens.app.util.BudgetNotifier
import com.spendlens.app.util.DateUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

data class BudgetProgress(
    val category: Category,
    val limitPaise: Long,
    val spentPaise: Long,
) {
    val ratio: Float get() = if (limitPaise <= 0) 0f else spentPaise.toFloat() / limitPaise
    val remainingPaise: Long get() = (limitPaise - spentPaise).coerceAtLeast(0)
    val isOver: Boolean get() = spentPaise > limitPaise
}

/**
 * Everything the screens render, derived from one filter and one ledger.
 *
 * [stackOrder] is computed from the unfiltered ledger on purpose: the colours in
 * the monthly trend stay attached to the same categories as you change filters,
 * instead of the surviving series being repainted.
 */
data class SpendUiState(
    val loading: Boolean = true,
    val transactions: List<TxnEntity> = emptyList(),
    val filtered: List<TxnEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val totals: Totals = Totals(0, 0, 0),
    val previousSpentPaise: Long = 0,
    val categories: List<CategorySlice> = emptyList(),
    val merchants: List<MerchantSlice> = emptyList(),
    val monthly: List<TimeBucket> = emptyList(),
    val daily: List<TimeBucket> = emptyList(),
    val stackOrder: List<Category> = emptyList(),
    val recurring: List<RecurringSeries> = emptyList(),
    val budgets: List<BudgetProgress> = emptyList(),
    val projectedPaise: Long = 0,
    val dailyBurnPaise: Long = 0,
) {
    val deltaPercent: Int?
        get() {
            if (previousSpentPaise <= 0L) return null
            val delta = totals.spentPaise - previousSpentPaise
            return ((delta.toDouble() / previousSpentPaise) * 100).toInt()
        }
}

class SpendViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SpendRepository(app)
    private val settingsStore = SettingsStore(app)

    private val _filter = MutableStateFlow(TxnFilter())
    val filter: StateFlow<TxnFilter> = _filter.asStateFlow()

    private val _importProgress = MutableStateFlow(ImportProgress())
    val importProgress: StateFlow<ImportProgress> = _importProgress.asStateFlow()

    private val _aiProgress = MutableStateFlow(AiProgress())
    val aiProgress: StateFlow<AiProgress> = _aiProgress.asStateFlow()

    private val _unclassified = MutableStateFlow(0)
    val unclassified: StateFlow<Int> = _unclassified.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val settings: StateFlow<Settings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())

    val state: StateFlow<SpendUiState> = combine(
        repo.transactions,
        repo.accounts,
        repo.budgets,
        _filter,
    ) { txns, accounts, budgets, filter ->
        build(txns, accounts, budgets, filter)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpendUiState())

    private fun build(
        txns: List<TxnEntity>,
        accounts: List<AccountEntity>,
        budgets: List<BudgetEntity>,
        filter: TxnFilter,
    ): SpendUiState {
        val now = System.currentTimeMillis()
        val hidden = accounts.filter { it.isHidden }.map { it.id }.toSet()
        val filtered = FilterEngine.apply(txns, filter, hidden, now)
        val range = filter.range(now)

        val previous = filter.previousRange(now)?.let { prev ->
            val prevFilter = filter.copy(
                preset = com.spendlens.app.domain.DatePreset.CUSTOM,
                customFrom = prev.first,
                customTo = prev.last,
            )
            Analytics.totals(FilterEngine.apply(txns, prevFilter, hidden, now)).spentPaise
        } ?: 0L

        // Stack colours come from the whole ledger, not the filtered slice.
        val stackOrder = Analytics.stackCategories(
            FilterEngine.apply(txns, TxnFilter(preset = com.spendlens.app.domain.DatePreset.ALL_TIME), hidden, now),
        )

        val monthlySource = FilterEngine.apply(
            txns,
            filter.copy(preset = com.spendlens.app.domain.DatePreset.ALL_TIME, customFrom = null, customTo = null),
            hidden,
            now,
        )

        val categorySlices = Analytics.byCategory(filtered)
        val monthSpend = categorySlices.associate { it.category to it.totalPaise }

        return SpendUiState(
            loading = false,
            transactions = txns,
            filtered = filtered,
            accounts = accounts,
            totals = Analytics.totals(filtered),
            previousSpentPaise = previous,
            categories = categorySlices,
            merchants = Analytics.topMerchants(filtered),
            monthly = Analytics.monthlySpend(monthlySource, stackOrder).takeLast(12),
            daily = Analytics.dailySpend(filtered, range),
            stackOrder = stackOrder,
            recurring = RecurringDetector.seriesOf(txns),
            budgets = budgets.map {
                BudgetProgress(it.category, it.limitPaise, monthSpend[it.category] ?: 0L)
            }.sortedByDescending { it.ratio },
            projectedPaise = Analytics.projectedPaise(filtered, range, now),
            dailyBurnPaise = Analytics.dailyBurnPaise(filtered, range, now),
        )
    }

    // ---- Filter mutations -------------------------------------------------------

    fun updateFilter(transform: (TxnFilter) -> TxnFilter) {
        _filter.value = transform(_filter.value)
    }

    fun resetFilter() {
        _filter.value = TxnFilter(preset = _filter.value.preset)
    }

    fun toggleCategory(category: Category) = updateFilter { f ->
        f.copy(
            categories = if (category in f.categories) f.categories - category
            else f.categories + category,
        )
    }

    fun toggleAccount(id: String) = updateFilter { f ->
        f.copy(accountIds = if (id in f.accountIds) f.accountIds - id else f.accountIds + id)
    }

    // ---- Actions -----------------------------------------------------------------

    fun runImport(months: Int) {
        viewModelScope.launch {
            val since = if (months <= 0) 0L
            else DateUtil.startOfDay(DateUtil.addMonths(System.currentTimeMillis(), -months))

            _importProgress.value = ImportProgress(running = true)
            val summary = repo.importHistory(since) { _importProgress.value = it }
            repo.refreshRecurring()
            settingsStore.setLastImportAt(System.currentTimeMillis())
            settingsStore.setLookbackMonths(months)
            settingsStore.setOnboarded(true)
            _importProgress.value = ImportProgress(running = false)

            val skippedTotal = summary.skipped.values.sum()
            _message.value = buildString {
                append("Imported ${summary.imported} transactions")
                if (summary.duplicates > 0) append(", ${summary.duplicates} already known")
                append(" from ${summary.scanned} messages")
                if (skippedTotal > 0) append(" · $skippedTotal not transactional")
            }
            if (settings.value.budgetAlertsEnabled) {
                BudgetNotifier.checkAndNotify(getApplication(), repo)
            }
        }
    }

    fun refreshUnclassifiedCount() {
        viewModelScope.launch { _unclassified.value = repo.unclassifiedCount() }
    }

    fun runAiCategorisation() {
        viewModelScope.launch {
            val s = settings.value
            if (!s.aiEnabled || s.jevApiKey.isBlank()) {
                _message.value = "Add your TypeSafe API key in Settings first"
                return@launch
            }
            _aiProgress.value = AiProgress(running = true)
            val summary = repo.runAiCategorisation(s.jevApiKey, s.aiMinConfidence) {
                _aiProgress.value = it
            }
            _aiProgress.value = AiProgress(running = false)
            _unclassified.value = repo.unclassifiedCount()

            val cost = String.format(Locale.US, "%.4f", summary.estimatedCostUsd)
            _message.value = when {
                summary.error != null -> "Stopped: " + summary.error
                summary.examined == 0 -> "Nothing left to categorise"
                else -> buildString {
                    append("Categorised ${summary.applied} of ${summary.examined}")
                    if (summary.uncertain > 0) {
                        append(" · ${summary.uncertain} left alone (unsure)")
                    }
                    append(" · about \$$cost")
                }
            }
        }
    }

    fun setAiEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAiEnabled(enabled) }
    }

    fun setJevApiKey(key: String) {
        viewModelScope.launch { settingsStore.setJevApiKey(key) }
    }

    fun recategorise(txnId: Long, category: Category, applyToMerchant: Boolean) {
        viewModelScope.launch {
            repo.recategorise(txnId, category, applyToMerchant)
            _message.value = if (applyToMerchant) {
                "Saved. Future payments here will be ${category.label}."
            } else {
                "Moved to ${category.label}"
            }
        }
    }

    fun addManual(
        amountPaise: Long,
        direction: Direction,
        category: Category,
        merchant: String?,
        accountId: String,
        occurredAt: Long,
        note: String?,
    ) {
        viewModelScope.launch {
            repo.addManual(amountPaise, direction, category, merchant, accountId, occurredAt, note)
            repo.refreshRecurring()
            _message.value = "Transaction added"
        }
    }

    fun deleteTxn(id: Long) {
        viewModelScope.launch {
            repo.deleteTxn(id)
            _message.value = "Transaction deleted"
        }
    }

    fun setBudget(category: Category, limitPaise: Long) {
        viewModelScope.launch { repo.setBudget(category, limitPaise) }
    }

    fun renameAccount(id: String, name: String?) {
        viewModelScope.launch { repo.renameAccount(id, name) }
    }

    fun setAccountHidden(id: String, hidden: Boolean) {
        viewModelScope.launch { repo.setAccountHidden(id, hidden) }
    }

    fun setLiveCapture(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setLiveCapture(enabled) }
    }

    fun setBudgetAlerts(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setBudgetAlerts(enabled) }
    }

    fun wipeAll() {
        viewModelScope.launch {
            repo.wipeAll()
            _message.value = "All local data cleared"
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun accountLabel(id: String): String {
        val account = state.value.accounts.firstOrNull { it.id == id } ?: return "Unknown account"
        return SpendRepository.accountLabel(account)
    }
}
