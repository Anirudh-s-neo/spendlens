package com.spendlens.app.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.spendlens.app.R
import com.spendlens.app.data.repo.SpendRepository
import com.spendlens.app.domain.Analytics
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.DatePreset
import com.spendlens.app.domain.FilterEngine
import com.spendlens.app.domain.TxnFilter
import kotlinx.coroutines.flow.first

/**
 * Raises a local notification when a category budget crosses 80% or 100%.
 *
 * Each (category, month, threshold) fires at most once, tracked in prefs, so
 * every subsequent transaction in an over-budget category does not re-notify.
 */
object BudgetNotifier {

    private const val CHANNEL_ID = "budget_alerts"
    private const val PREFS = "budget_alert_state"

    suspend fun checkAndNotify(context: Context, repo: SpendRepository) {
        val budgets = repo.budgets.first()
        if (budgets.isEmpty()) return

        val all = repo.transactions.first()
        val accounts = repo.accounts.first()
        val hidden = accounts.filter { it.isHidden }.map { it.id }.toSet()

        val monthFilter = TxnFilter(preset = DatePreset.THIS_MONTH)
        val monthTxns = FilterEngine.apply(all, monthFilter, hidden)
        val spendByCategory = Analytics.byCategory(monthTxns).associate { it.category to it.totalPaise }

        val monthKey = DateUtil.monthLabel(System.currentTimeMillis())
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        budgets.forEach { budget ->
            val spent = spendByCategory[budget.category] ?: 0L
            if (budget.limitPaise <= 0) return@forEach
            val ratio = spent.toDouble() / budget.limitPaise
            val threshold = when {
                ratio >= 1.0 -> 100
                ratio >= 0.8 -> 80
                else -> return@forEach
            }
            val stateKey = "${budget.category.name}:$monthKey:$threshold"
            if (prefs.getBoolean(stateKey, false)) return@forEach

            notify(
                context = context,
                category = budget.category,
                spentPaise = spent,
                limitPaise = budget.limitPaise,
                threshold = threshold,
            )
            prefs.edit().putBoolean(stateKey, true).apply()
        }
    }

    private fun notify(
        context: Context,
        category: Category,
        spentPaise: Long,
        limitPaise: Long,
        threshold: Int,
    ) {
        ensureChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val title = if (threshold >= 100) {
            "${category.label} budget is spent"
        } else {
            "${category.label} is at $threshold%"
        }
        val body = "${Money.format(spentPaise)} of ${Money.format(limitPaise)} this month"

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context)
                .notify(category.name.hashCode() and 0xFFFF, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.budget_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.budget_channel_desc)
            },
        )
    }
}
