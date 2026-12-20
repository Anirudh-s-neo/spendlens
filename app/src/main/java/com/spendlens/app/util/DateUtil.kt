package com.spendlens.app.util

import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Calendar-based date maths.
 *
 * java.time is avoided deliberately: it needs desugaring below API 26 and this app
 * targets minSdk 26 without it, so Calendar keeps the build free of that whole
 * dependency. All boundaries are local-time, which is what a person means by
 * "this month".
 */
object DateUtil {

    fun startOfDay(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun endOfDay(millis: Long): Long = startOfDay(millis) + TimeUnit.DAYS.toMillis(1) - 1

    fun startOfMonth(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = startOfDay(millis)
        set(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis

    fun endOfMonth(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = startOfMonth(millis)
        add(Calendar.MONTH, 1)
    }.timeInMillis - 1

    fun startOfYear(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = startOfDay(millis)
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.MONTH, Calendar.JANUARY)
    }.timeInMillis

    fun addMonths(millis: Long, months: Int): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        add(Calendar.MONTH, months)
    }.timeInMillis

    fun addDays(millis: Long, days: Int): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        add(Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    /** `Mar 2026` */
    fun monthLabel(millis: Long): String = fmt(millis, "MMM yyyy")

    /** `Mar` */
    fun monthShort(millis: Long): String = fmt(millis, "MMM")

    /** `14 Mar` */
    fun dayLabel(millis: Long): String = fmt(millis, "d MMM")

    /** `14 Mar 2026, 4:21 pm` */
    fun fullLabel(millis: Long): String = fmt(millis, "d MMM yyyy, h:mm a")

    /** `Sat, 14 Mar` */
    fun dayHeader(millis: Long): String = fmt(millis, "EEE, d MMM")

    fun isSameDay(a: Long, b: Long): Boolean = startOfDay(a) == startOfDay(b)

    /** Month buckets covering [from]..[to], oldest first. */
    fun monthsBetween(from: Long, to: Long): List<Long> {
        val out = mutableListOf<Long>()
        var cursor = startOfMonth(from)
        val limit = startOfMonth(to)
        var guard = 0
        while (cursor <= limit && guard < 120) {
            out += cursor
            cursor = startOfMonth(addMonths(cursor, 1))
            guard++
        }
        return out
    }

    /** Day buckets covering [from]..[to], oldest first. */
    fun daysBetween(from: Long, to: Long): List<Long> {
        val out = mutableListOf<Long>()
        var cursor = startOfDay(from)
        val limit = startOfDay(to)
        var guard = 0
        while (cursor <= limit && guard < 400) {
            out += cursor
            cursor = startOfDay(addDays(cursor, 1))
            guard++
        }
        return out
    }

    private fun fmt(millis: Long, pattern: String): String =
        android.text.format.DateFormat.format(pattern, millis).toString()

    @Suppress("unused")
    private val locale: Locale = Locale.getDefault()
}
