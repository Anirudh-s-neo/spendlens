package com.spendlens.app.data.sms

import android.content.Context
import android.database.Cursor
import android.provider.Telephony

/** One row from the SMS inbox, reduced to what the parser needs. */
data class InboxMessage(
    val smsId: Long,
    val sender: String,
    val body: String,
    val receivedAt: Long,
)

/**
 * Reads historical SMS from the system inbox.
 *
 * Requires READ_SMS. The cursor is paged by the provider, so a multi-year inbox is
 * streamed rather than materialised in one allocation.
 */
object SmsReader {

    private val PROJECTION = arrayOf(
        Telephony.Sms._ID,
        Telephony.Sms.ADDRESS,
        Telephony.Sms.BODY,
        Telephony.Sms.DATE,
    )

    /**
     * Streams inbox messages received at or after [sinceMillis], newest first.
     * [onMessage] is called per row; return value is the number of rows scanned.
     */
    fun forEachSince(
        context: Context,
        sinceMillis: Long,
        onMessage: (InboxMessage) -> Unit,
    ): Int {
        var scanned = 0
        val cursor: Cursor? = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            PROJECTION,
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(sinceMillis.toString()),
            "${Telephony.Sms.DATE} DESC",
        )
        cursor?.use { c ->
            val idIdx = c.getColumnIndexOrThrow(Telephony.Sms._ID)
            val addrIdx = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyIdx = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateIdx = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            while (c.moveToNext()) {
                scanned++
                val body = c.getString(bodyIdx) ?: continue
                val sender = c.getString(addrIdx) ?: continue
                onMessage(
                    InboxMessage(
                        smsId = c.getLong(idIdx),
                        sender = sender,
                        body = body,
                        receivedAt = c.getLong(dateIdx),
                    ),
                )
            }
        }
        return scanned
    }

    /** Total inbox rows at or after [sinceMillis]; used to size the progress bar. */
    fun countSince(context: Context, sinceMillis: Long): Int {
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms._ID),
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(sinceMillis.toString()),
            null,
        )?.use { return it.count }
        return 0
    }
}
