package com.kharcha.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * SQL predicate for rows that count towards spending/income: not excluded and not a transfer.
 * Kept in one place so every aggregate agrees with [TxnEntity.counted].
 */
private const val COUNTED = "excluded = 0 AND category != 'TRANSFER'"

/** Money from a payee is only re-filed when the payee turns out to be the user's own account. */
private const val PAYEE_WIDE = """merchantKey = :key AND ((userCategory = 0 AND category != 'TRANSFER') OR category = :previous)
    AND (type = 'DEBIT' OR :category = 'TRANSFER')"""

@Dao
interface TxnDao {
    @Query("SELECT * FROM txn WHERE timestamp >= :from AND timestamp < :to ORDER BY timestamp DESC, id DESC")
    fun observeRange(from: Long, to: Long): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txn WHERE timestamp >= :from AND timestamp < :to ORDER BY timestamp DESC, id DESC")
    suspend fun range(from: Long, to: Long): List<TxnEntity>

    /** Same as [observeRange] but without the SMS body (rawText is NULL): cheap for analytics that never show it. */
    @Query("SELECT id, amountPaise, type, category, merchant, merchantKey, vpa, bank, last4, channel, balancePaise, refNo, timestamp, source, sourceApp, sender, NULL AS rawText, smsKey, notifKey, note, excluded, userCategory FROM txn WHERE timestamp >= :from AND timestamp < :to ORDER BY timestamp DESC, id DESC")
    fun observeRangeLite(from: Long, to: Long): Flow<List<TxnEntity>>

    @Query("SELECT id, amountPaise, type, category, merchant, merchantKey, vpa, bank, last4, channel, balancePaise, refNo, timestamp, source, sourceApp, sender, NULL AS rawText, smsKey, notifKey, note, excluded, userCategory FROM txn WHERE timestamp >= :from AND timestamp < :to ORDER BY timestamp DESC, id DESC")
    suspend fun rangeLite(from: Long, to: Long): List<TxnEntity>

    @Query("SELECT * FROM txn ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txn WHERE id = :id")
    fun observe(id: Long): Flow<TxnEntity?>

    @Query("SELECT * FROM txn WHERE id = :id")
    suspend fun get(id: Long): TxnEntity?

    @Query(
        """SELECT category, SUM(amountPaise) AS total, COUNT(*) AS count FROM txn
           WHERE timestamp >= :from AND timestamp < :to AND type = 'DEBIT' AND $COUNTED
           GROUP BY category ORDER BY total DESC""",
    )
    fun observeCategoryTotals(from: Long, to: Long): Flow<List<CategoryTotal>>

    @Query("SELECT COALESCE(SUM(amountPaise), 0) FROM txn WHERE timestamp >= :from AND timestamp < :to AND type = :type AND $COUNTED")
    suspend fun sum(from: Long, to: Long, type: String): Long

    @Query(
        """SELECT COALESCE(SUM(amountPaise), 0) FROM txn WHERE timestamp >= :from AND timestamp < :to
           AND type = 'DEBIT' AND category = :category AND $COUNTED""",
    )
    suspend fun sumCategory(from: Long, to: Long, category: String): Long

    @Query(
        """SELECT COALESCE(merchant, 'Unknown') AS merchant, merchantKey, SUM(amountPaise) AS total, COUNT(*) AS count FROM txn
           WHERE timestamp >= :from AND timestamp < :to AND type = 'DEBIT' AND $COUNTED AND merchant IS NOT NULL
           GROUP BY COALESCE(merchantKey, merchant) ORDER BY total DESC LIMIT :limit""",
    )
    suspend fun topMerchants(from: Long, to: Long, limit: Int): List<MerchantTotal>

    /** Latest row per account (SQLite returns the bare columns of the MAX row). */
    @Query(
        """SELECT bank, last4, channel, balancePaise, MAX(timestamp) AS timestamp, COUNT(*) AS count FROM txn
           WHERE last4 IS NOT NULL GROUP BY bank, last4 ORDER BY timestamp DESC""",
    )
    fun observeAccounts(): Flow<List<AccountRow>>

    @Query("SELECT MIN(timestamp) FROM txn")
    suspend fun firstTimestamp(): Long?

    /** Candidate duplicates captured from another source within a time window. */
    @Query(
        """SELECT * FROM txn WHERE amountPaise = :amount AND type = :type AND timestamp BETWEEN :from AND :to
           ORDER BY ABS(timestamp - :at) LIMIT 10""",
    )
    suspend fun nearby(amount: Long, type: String, at: Long, from: Long, to: Long): List<TxnEntity>

    @Query("SELECT * FROM txn WHERE refNo = :ref AND amountPaise = :amount AND type = :type AND timestamp BETWEEN :from AND :to LIMIT 5")
    suspend fun byRef(ref: String, amount: Long, type: String, from: Long, to: Long): List<TxnEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM txn WHERE smsKey = :key)")
    suspend fun existsSmsKey(key: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM txn WHERE notifKey = :key)")
    suspend fun existsNotifKey(key: String): Boolean

    /** Notification-sourced rows from the same app with the same amount/type close in time; caller compares the payee. */
    @Query(
        """SELECT * FROM txn WHERE notifKey IS NOT NULL AND amountPaise = :amount AND type = :type AND sourceApp = :app
           AND timestamp BETWEEN :from AND :to LIMIT 10""",
    )
    suspend fun notifLookalikes(amount: Long, type: String, app: String, from: Long, to: Long): List<TxnEntity>

    /** SMS-sourced rows with the same amount/type in a window; caller compares sender and text. */
    @Query(
        """SELECT * FROM txn WHERE source = 'SMS' AND smsKey IS NOT NULL AND amountPaise = :amount AND type = :type
           AND timestamp BETWEEN :from AND :to LIMIT 10""",
    )
    suspend fun smsLookalikes(amount: Long, type: String, from: Long, to: Long): List<TxnEntity>

    /** Possible other halves of a self-transfer: same amount, opposite direction, a different account, close in time. */
    @Query(
        """SELECT * FROM txn WHERE amountPaise = :amount AND type = :type AND id != :excludeId
           AND timestamp BETWEEN :from AND :to AND category != 'TRANSFER' AND source IN ('SMS', 'DEMO')
           AND last4 IS NOT NULL AND last4 != :last4 LIMIT 5""",
    )
    suspend fun counterparts(amount: Long, type: String, excludeId: Long, last4: String, from: Long, to: Long): List<TxnEntity>

    @Query("UPDATE txn SET category = :category WHERE id = :id")
    suspend fun setCategory(id: Long, category: String)

    @Query("SELECT * FROM txn WHERE type = 'DEBIT' AND category = 'OTHER' AND userCategory = 0 AND (merchant IS NOT NULL OR vpa IS NOT NULL)")
    suspend fun uncategorizedDebits(): List<TxnEntity>

    @Query("UPDATE txn SET category = :category, userCategory = :userCategory, note = :note, merchant = :merchant, excluded = :excluded WHERE id = :id")
    suspend fun updateEditable(id: Long, category: String, userCategory: Boolean, note: String?, merchant: String?, excluded: Boolean)

    @Query(
        """SELECT merchantKey, merchant AS label,
           (SELECT t2.vpa FROM txn t2 WHERE t2.merchantKey = txn.merchantKey AND t2.vpa IS NOT NULL LIMIT 1) AS vpa,
           COUNT(*) AS count, SUM(amountPaise) AS totalPaise, MAX(timestamp) AS lastTimestamp FROM txn
           WHERE type = 'DEBIT' AND userCategory = 0 AND excluded = 0 AND merchantKey IS NOT NULL
           AND (category = 'OTHER' OR (category = 'PEOPLE' AND merchant LIKE 'UPI ••%'))
           AND merchantKey NOT IN (SELECT merchantKey FROM merchant_rule WHERE displayName IS NOT NULL OR category != 'OTHER')
           GROUP BY merchantKey ORDER BY totalPaise DESC""",
    )
    fun observeUnnamedPayees(): Flow<List<PayeeSummary>>

    @Query("UPDATE txn SET merchant = :name WHERE merchantKey = :key")
    suspend fun renameMerchant(key: String, name: String)

    /**
     * Files a payee's payments under [category]. Payments the user categorised one by one, and transfers
     * (card bills, self-transfers), are left alone unless they only carry the payee's [previous] category.
     */
    @Query("UPDATE txn SET category = :category WHERE $PAYEE_WIDE")
    suspend fun setCategoryForPayee(key: String, category: String, previous: String?)

    /** How many payments other than [exceptId] [setCategoryForPayee] would change. */
    @Query("SELECT COUNT(*) FROM txn WHERE id != :exceptId AND category != :category AND $PAYEE_WIDE")
    suspend fun countForPayee(key: String, category: String, previous: String?, exceptId: Long): Int

    @Query("SELECT * FROM txn WHERE merchantKey = :key AND type = 'CREDIT' AND category = 'TRANSFER'")
    suspend fun transferCredits(key: String): List<TxnEntity>

    @Query("SELECT * FROM txn WHERE id > :afterId ORDER BY id LIMIT :limit")
    suspend fun page(afterId: Long, limit: Int): List<TxnEntity>

    @Query("UPDATE txn SET merchantKey = :key WHERE id = :id")
    suspend fun setMerchantKey(id: Long, key: String?)

    @Query("SELECT smsKey FROM txn WHERE smsKey IS NOT NULL AND timestamp >= :from")
    suspend fun smsKeysSince(from: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(t: TxnEntity): Long

    @Update
    suspend fun update(t: TxnEntity)

    @Delete
    suspend fun delete(t: TxnEntity)

    @Query("DELETE FROM txn WHERE source = 'DEMO'")
    suspend fun deleteDemo()

    @Query("SELECT * FROM txn WHERE timestamp >= :from ORDER BY timestamp ASC")
    suspend fun allSince(from: Long): List<TxnEntity>
}

@Dao
interface ReviewDao {
    @Query("SELECT * FROM review ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<ReviewEntity>>

    @Query("SELECT COUNT(*) FROM review")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(r: ReviewEntity): Long

    @Query("SELECT smsKey FROM review WHERE id = :id")
    suspend fun keyOf(id: Long): String?

    @Query("DELETE FROM review WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM review")
    suspend fun clear()
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM merchant_rule")
    suspend fun all(): List<MerchantRuleEntity>

    @Upsert
    suspend fun upsert(rule: MerchantRuleEntity)

    @Query("DELETE FROM merchant_rule WHERE merchantKey = :key")
    suspend fun delete(key: String)
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budget")
    fun observeAll(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budget")
    suspend fun all(): List<BudgetEntity>

    @Upsert
    suspend fun upsert(b: BudgetEntity)

    @Query("DELETE FROM budget WHERE `key` = :key")
    suspend fun delete(key: String)
}

@Dao
interface IgnoredDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(k: IgnoredKeyEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM ignored_key WHERE `key` = :key)")
    suspend fun exists(key: String): Boolean

    @Query("DELETE FROM ignored_key")
    suspend fun clear()
}
