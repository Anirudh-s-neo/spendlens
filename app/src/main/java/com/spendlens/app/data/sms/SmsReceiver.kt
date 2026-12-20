package com.spendlens.app.data.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.spendlens.app.data.repo.SettingsStore
import com.spendlens.app.data.repo.SpendRepository
import com.spendlens.app.util.BudgetNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Captures transactions as they arrive.
 *
 * Multipart messages are reassembled before parsing: a long bank SMS is delivered
 * as several PDUs, and parsing them separately would both miss the amount and
 * invent phantom transactions.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        // Group the PDUs by originating address and stitch their bodies together.
        val bySender = messages.groupBy { it.originatingAddress ?: it.displayOriginatingAddress ?: "" }
        val assembled = bySender.mapNotNull { (sender, parts) ->
            if (sender.isBlank()) return@mapNotNull null
            val body = parts.joinToString("") { it.messageBody ?: "" }
            val at = parts.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()
            if (body.isBlank()) null else Triple(sender, body, at)
        }
        if (assembled.isEmpty()) return

        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val settings = SettingsStore(appContext).settings.first()
                if (!settings.liveCaptureEnabled) return@launch

                val repo = SpendRepository(appContext)
                var stored = 0
                assembled.forEach { (sender, body, at) ->
                    if (repo.ingestLive(sender, body, at)) stored++
                }
                if (stored > 0) {
                    repo.refreshRecurring()
                    if (settings.budgetAlertsEnabled) {
                        BudgetNotifier.checkAndNotify(appContext, repo)
                    }
                }
            } catch (t: Throwable) {
                Log.w("SmsReceiver", "Live capture failed", t)
            } finally {
                pending.finish()
            }
        }
    }
}
