package com.spendlens.app.util

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * All money is stored as paise (integer), never as a floating-point rupee value -
 * repeated float arithmetic on a ledger drifts, and a spend total that is a few
 * paise off looks like a bug to the person reading it.
 */
object Money {

    private val INDIA = Locale.Builder().setLanguage("en").setRegion("IN").build()

    private val currency: NumberFormat = NumberFormat.getCurrencyInstance(INDIA).apply {
        maximumFractionDigits = 0
        minimumFractionDigits = 0
    }
    private val currencyPrecise: NumberFormat = NumberFormat.getCurrencyInstance(INDIA).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 2
    }
    private val plain: NumberFormat = NumberFormat.getNumberInstance(INDIA)

    /** `1234567` paise -> `₹12,346` (rounded; for headline figures and axes). */
    fun format(paise: Long): String = currency.format(paise / 100.0)

    /** `1234567` paise -> `₹12,345.67` (exact; for a single transaction). */
    fun formatExact(paise: Long): String = currencyPrecise.format(paise / 100.0)

    /** Rupees without the symbol, Indian grouping - for inputs and tables. */
    fun formatPlain(paise: Long): String = plain.format(paise / 100)

    /** Compact form for tight chart labels: `₹1.2L`, `₹45.3k`, `₹820`. */
    fun compact(paise: Long): String {
        val rupees = paise / 100.0
        val sign = if (rupees < 0) "-" else ""
        val v = abs(rupees)
        return when {
            v >= 10_000_000 -> "$sign₹${trim(v / 10_000_000)}Cr"
            v >= 100_000 -> "$sign₹${trim(v / 100_000)}L"
            v >= 1_000 -> "$sign₹${trim(v / 1_000)}k"
            else -> "$sign₹${v.toLong()}"
        }
    }

    private fun trim(value: Double): String {
        val oneDp = Math.round(value * 10) / 10.0
        return if (oneDp % 1.0 == 0.0) oneDp.toLong().toString() else oneDp.toString()
    }

    /** Parses user input like "1,234.50" or "1234" into paise; null when invalid. */
    fun parseToPaise(input: String): Long? {
        val cleaned = input.replace(",", "").replace("₹", "").trim()
        if (cleaned.isEmpty()) return null
        val value = cleaned.toDoubleOrNull() ?: return null
        if (value < 0) return null
        return Math.round(value * 100)
    }
}
