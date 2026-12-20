package com.spendlens.app.domain

import androidx.compose.ui.graphics.Color

/**
 * Spend categories.
 *
 * [tint] is used for the icon chip in lists, where the icon and the text label
 * carry identity and colour is reinforcement only. Charts do NOT key identity off
 * these: 12 hues cannot clear the perceptual-separation floor for colour-blind
 * readers (at achievable chroma the ceiling is ~8), so the breakdown chart uses a
 * single accent with direct labels, and only the 5-slot stacked trend uses hues.
 */
enum class Category(
    val label: String,
    val tint: Color,
    val isSpend: Boolean = true,
) {
    FOOD("Food & Dining", Color(0xFFD95926)),
    GROCERIES("Groceries", Color(0xFF199E70)),
    TRANSPORT("Transport", Color(0xFF3987E5)),
    SHOPPING("Shopping", Color(0xFFD55181)),
    BILLS("Bills & Utilities", Color(0xFFC98500)),
    ENTERTAINMENT("Entertainment", Color(0xFFA66CC8)),
    HEALTH("Health", Color(0xFFE66767)),
    TRAVEL("Travel", Color(0xFF2795B0)),
    RENT("Rent & Housing", Color(0xFFB06F2E)),
    INVESTMENTS("Investments", Color(0xFF7E9429)),
    EDUCATION("Education", Color(0xFF9085E9)),
    CASH("Cash & ATM", Color(0xFF008300)),
    FEES("Fees & Charges", Color(0xFF8A94A0)),
    TRANSFER("Transfers", Color(0xFF6F7A86), isSpend = false),
    INCOME("Income", Color(0xFF0CA30C), isSpend = false),
    OTHER("Other", Color(0xFF7A8694)),
    ;

    companion object {
        fun fromName(raw: String?): Category =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER

        /** Categories a user can assign by hand, income first for manual credits. */
        val assignable: List<Category> = entries.toList()

        /** Categories that count toward "spend" totals and budgets. */
        val spendable: List<Category> = entries.filter { it.isSpend }
    }
}
