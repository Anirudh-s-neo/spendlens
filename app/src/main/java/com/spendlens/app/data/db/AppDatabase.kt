package com.spendlens.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        TxnEntity::class,
        AccountEntity::class,
        BudgetEntity::class,
        MerchantRuleEntity::class,
        ImportLogEntity::class,
    ],
    version = 2,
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

        /**
         * Adds the AI confidence column. Written out rather than left to the
         * destructive fallback because by this version people have real imported
         * history, and losing it to a schema bump would be unacceptable.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE txn ADD COLUMN aiConfidence REAL")
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "spendlens.db",
            )
                .addMigrations(MIGRATION_1_2)
                // Last resort only: every schema change above ships a real
                // migration, and the ledger is rebuildable from the SMS inbox.
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
    }
}
