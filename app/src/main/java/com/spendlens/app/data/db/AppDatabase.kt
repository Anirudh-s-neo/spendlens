package com.spendlens.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        TxnEntity::class,
        AccountEntity::class,
        BudgetEntity::class,
        MerchantRuleEntity::class,
        ImportLogEntity::class,
    ],
    version = 1,
    // Export is off: the debug and release variants build in parallel and race on
    // one shared schema file ("Empty schema file"). With a rebuildable ledger and a
    // destructive-migration fallback, the exported schema buys nothing anyway.
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun txnDao(): TxnDao
    abstract fun accountDao(): AccountDao
    abstract fun budgetDao(): BudgetDao
    abstract fun merchantRuleDao(): MerchantRuleDao
    abstract fun importLogDao(): ImportLogDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "spendlens.db",
            )
                // The ledger is rebuildable from the SMS inbox at any time, so a
                // destructive migration is an acceptable fallback rather than a
                // data-loss event.
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
    }
}
