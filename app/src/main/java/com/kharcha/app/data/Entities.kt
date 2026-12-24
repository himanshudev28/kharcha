package com.kharcha.app.data

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.CategoryKind
import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.Source
import com.kharcha.app.domain.TxnType

@Immutable
@Entity(
    tableName = "txn",
    indices = [
        Index("timestamp"),
        Index(value = ["smsKey"], unique = true),
        Index(value = ["notifKey"], unique = true),
        Index("merchantKey"),
        Index("refNo"),
    ],
)
data class TxnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountPaise: Long,
    val type: TxnType,
    val category: String,
    val merchant: String?,
    val merchantKey: String?,
    val vpa: String?,
    val bank: String?,
    val last4: String?,
    val channel: Channel,
    val balancePaise: Long?,
    val refNo: String?,
    val timestamp: Long,
    val source: Source,
    /** Payment app that also reported it (e.g. "Google Pay"). */
    val sourceApp: String? = null,
    val sender: String? = null,
    val rawText: String? = null,
    /** Unique per SMS, so re-importing the inbox never creates duplicates. */
    val smsKey: String? = null,
    /** Unique per payment-app notification. */
    val notifKey: String? = null,
    val note: String? = null,
    /** User said "don't count in spending". */
    val excluded: Boolean = false,
    /** User picked the category themselves; automatic rules won't overwrite it. */
    val userCategory: Boolean = false,
) {
    val categoryEnum: Category get() = Category.of(category)

    /** Counts toward spending/income totals. */
    val counted: Boolean get() = !excluded && categoryEnum.kind != CategoryKind.TRANSFER

    val accountLabel: String?
        get() = when {
            bank != null && last4 != null -> "$bank ••$last4"
            last4 != null -> "••$last4"
            bank != null -> bank
            else -> null
        }
}

@Entity(tableName = "review", indices = [Index(value = ["smsKey"], unique = true)])
data class ReviewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    val timestamp: Long,
    val reason: String,
    val amountPaise: Long?,
    val smsKey: String,
)

/** Tombstone: keys of deleted transactions / dismissed reviews, so re-syncing never resurrects them. */
@Entity(tableName = "ignored_key")
data class IgnoredKeyEntity(
    @PrimaryKey val key: String,
    /** "TXN" or "REVIEW". */
    val kind: String,
)

@Entity(tableName = "merchant_rule")
data class MerchantRuleEntity(
    @PrimaryKey val merchantKey: String,
    val category: String,
    /** Name the user (or a payment-app notification) gave this payee; shown instead of the UPI ID label. */
    val displayName: String? = null,
)

@Entity(tableName = "budget")
data class BudgetEntity(
    /** A category name, or [TOTAL] for the overall monthly budget. */
    @PrimaryKey val key: String,
    val limitPaise: Long,
) {
    companion object { const val TOTAL = "__TOTAL__" }
}

/** Aggregate rows returned straight from SQL. */
data class CategoryTotal(val category: String, @ColumnInfo(name = "total") val totalPaise: Long, val count: Int)
data class DayTotal(val day: Int, @ColumnInfo(name = "total") val totalPaise: Long)
data class MerchantTotal(val merchant: String, val merchantKey: String?, @ColumnInfo(name = "total") val totalPaise: Long, val count: Int)
data class AccountRow(val bank: String?, val last4: String?, val channel: Channel, val balancePaise: Long?, val timestamp: Long, val count: Int)

/** A payee the app could not categorise, with what it has spent there, so the user can name it once. */
data class PayeeSummary(
    val merchantKey: String,
    val label: String?,
    val vpa: String?,
    val count: Int,
    val totalPaise: Long,
    val lastTimestamp: Long,
)
