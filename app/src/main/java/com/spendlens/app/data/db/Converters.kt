package com.spendlens.app.data.db

import androidx.room.TypeConverter
import com.spendlens.app.domain.AccountKind
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.Direction

/**
 * Enums are stored by name, not ordinal: reordering or inserting an enum constant
 * must not silently rewrite the meaning of existing rows.
 */
class Converters {
    @TypeConverter
    fun directionToString(value: Direction): String = value.name

    @TypeConverter
    fun stringToDirection(value: String): Direction =
        runCatching { Direction.valueOf(value) }.getOrDefault(Direction.DEBIT)

    @TypeConverter
    fun categoryToString(value: Category): String = value.name

    @TypeConverter
    fun stringToCategory(value: String): Category = Category.fromName(value)

    @TypeConverter
    fun kindToString(value: AccountKind): String = value.name

    @TypeConverter
    fun stringToKind(value: String): AccountKind =
        runCatching { AccountKind.valueOf(value) }.getOrDefault(AccountKind.SAVINGS)
}
