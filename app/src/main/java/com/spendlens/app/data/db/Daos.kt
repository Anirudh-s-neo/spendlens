package com.spendlens.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.spendlens.app.domain.Category
import kotlinx.coroutines.flow.Flow

@Dao
interface TxnDao {

    /**
     * The whole ledger, newest first. Filtering and aggregation happen in Kotlin
     * over this list: personal volumes are a few thousand rows, where in-memory
     * work is instant and avoids a pile of hand-built dynamic SQL.
     */
    @Query("SELECT * FROM txn ORDER BY occurredAt DESC")
    fun observeAll(): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txn ORDER BY occurredAt DESC")
    suspend fun getAll(): List<TxnEntity>

    @Query("SELECT * FROM txn WHERE id = :id")
    suspend fun byId(id: Long): TxnEntity?

    /** Returns -1 for a row whose sourceKey already exists, instead of throwing. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoring(txn: TxnEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnoring(txns: List<TxnEntity>): List<Long>

    @Update
    suspend fun update(txn: TxnEntity)

    @Query("DELETE FROM txn WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE txn SET category = :category WHERE id = :id")
    suspend fun setCategory(id: Long, category: Category)

    /** Applies a merchant rule retroactively to the whole history. */
    @Query("UPDATE txn SET category = :category WHERE merchantKey = :merchantKey")
    suspend fun setCategoryForMerchant(merchantKey: String, category: Category)

    @Query("UPDATE txn SET recurrenceGroup = :group WHERE id = :id")
    suspend fun setRecurrenceGroup(id: Long, group: String?)

    @Query("UPDATE txn SET recurrenceGroup = NULL")
    suspend fun clearRecurrence()

    /**
     * Debits that the offline categoriser could not place and that have not been
     * sent to the classifier yet. Newest first, so a partial run covers the
     * transactions most likely to be looked at.
     */
    @Query(
        "SELECT * FROM txn WHERE aiConfidence IS NULL AND category = 'OTHER' " +
            "AND direction = 'DEBIT' ORDER BY occurredAt DESC",
    )
    suspend fun needingClassification(): List<TxnEntity>

    @Query("UPDATE txn SET category = :category, aiConfidence = :confidence WHERE id = :id")
    suspend fun applyClassification(id: Long, category: Category, confidence: Double)

    @Query("UPDATE txn SET aiConfidence = :confidence WHERE id = :id")
    suspend fun recordClassificationAttempt(id: Long, confidence: Double)

    @Query(
        "UPDATE txn SET category = :category, aiConfidence = :confidence " +
            "WHERE merchantKey = :merchantKey AND aiConfidence IS NULL AND category = 'OTHER'",
    )
    suspend fun applyClassificationToMerchant(merchantKey: String, category: Category, confidence: Double)

    @Query("SELECT COUNT(*) FROM txn WHERE aiConfidence IS NULL AND category = 'OTHER' AND direction = 'DEBIT'")
    suspend fun unclassifiedCount(): Int

    @Query("SELECT sourceKey FROM txn WHERE sourceKey LIKE 'sms:%'")
    suspend fun knownSmsKeys(): List<String>

    @Query("DELETE FROM txn")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM txn")
    suspend fun count(): Int
}

@Dao
interface AccountDao {

    @Query("SELECT * FROM account ORDER BY lastSeenAt DESC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM account")
    suspend fun getAll(): List<AccountEntity>

    @Upsert
    suspend fun upsert(account: AccountEntity)

    @Query("SELECT * FROM account WHERE id = :id")
    suspend fun byId(id: String): AccountEntity?

    @Query("UPDATE account SET customName = :name WHERE id = :id")
    suspend fun rename(id: String, name: String?)

    @Query("UPDATE account SET isHidden = :hidden WHERE id = :id")
    suspend fun setHidden(id: String, hidden: Boolean)

    @Query(
        "UPDATE account SET lastBalancePaise = :balance, lastSeenAt = :seenAt " +
            "WHERE id = :id AND :seenAt >= lastSeenAt",
    )
    suspend fun touchBalance(id: String, balance: Long?, seenAt: Long)

    @Query("DELETE FROM account")
    suspend fun deleteAll()
}

@Dao
interface BudgetDao {

    @Query("SELECT * FROM budget")
    fun observeAll(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budget")
    suspend fun getAll(): List<BudgetEntity>

    @Upsert
    suspend fun upsert(budget: BudgetEntity)

    @Query("DELETE FROM budget WHERE category = :category")
    suspend fun delete(category: Category)
}

@Dao
interface MerchantRuleDao {

    @Query("SELECT * FROM merchant_rule")
    fun observeAll(): Flow<List<MerchantRuleEntity>>

    @Query("SELECT * FROM merchant_rule")
    suspend fun getAll(): List<MerchantRuleEntity>

    @Query("SELECT * FROM merchant_rule WHERE merchantKey = :key")
    suspend fun byKey(key: String): MerchantRuleEntity?

    @Upsert
    suspend fun upsert(rule: MerchantRuleEntity)

    @Query("DELETE FROM merchant_rule WHERE merchantKey = :key")
    suspend fun delete(key: String)
}

@Dao
interface ImportLogDao {

    @Insert
    suspend fun insert(log: ImportLogEntity)

    @Query("SELECT * FROM import_log ORDER BY ranAt DESC LIMIT 1")
    fun observeLatest(): Flow<ImportLogEntity?>
}
