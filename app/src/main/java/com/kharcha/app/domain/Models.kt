package com.kharcha.app.domain

enum class TxnType { DEBIT, CREDIT }

/** How the money moved. Used for display and to help categorisation. */
enum class Channel(val label: String) {
    UPI("UPI"),
    CARD("Debit card"),
    CREDIT_CARD("Credit card"),
    BANK_TRANSFER("Bank transfer"),
    ATM("ATM"),
    AUTOPAY("Auto-debit"),
    WALLET("Wallet"),
    CASH("Cash"),
    OTHER("Bank"),
}

/** Where a transaction was captured from. */
enum class Source { SMS, NOTIFICATION, MANUAL, DEMO }

enum class CategoryKind { EXPENSE, INCOME, TRANSFER }

/**
 * Fixed category set. Colours are chosen to stay distinguishable in both themes and
 * to differ in lightness, not only hue.
 */
enum class Category(val label: String, val color: Long, val kind: CategoryKind) {
    FOOD("Food & dining", 0xFFE3713A, CategoryKind.EXPENSE),
    GROCERIES("Groceries", 0xFF2E9E6A, CategoryKind.EXPENSE),
    SHOPPING("Shopping", 0xFF2F6BDE, CategoryKind.EXPENSE),
    TRANSPORT("Transport", 0xFFC99A12, CategoryKind.EXPENSE),
    FUEL("Fuel", 0xFFA8551E, CategoryKind.EXPENSE),
    TRAVEL("Travel", 0xFF4F7CAC, CategoryKind.EXPENSE),
    BILLS("Bills & utilities", 0xFF9A6BD8, CategoryKind.EXPENSE),
    MOBILE("Mobile & internet", 0xFF0E8FA8, CategoryKind.EXPENSE),
    ENTERTAINMENT("Entertainment", 0xFFD9467A, CategoryKind.EXPENSE),
    HEALTH("Health", 0xFF13A08C, CategoryKind.EXPENSE),
    PERSONAL_CARE("Personal care", 0xFFC0609A, CategoryKind.EXPENSE),
    EDUCATION("Education", 0xFF5B6CD6, CategoryKind.EXPENSE),
    RENT("Rent & housing", 0xFF6A48B8, CategoryKind.EXPENSE),
    EMI("Loans & EMI", 0xFFA9473A, CategoryKind.EXPENSE),
    INSURANCE("Insurance", 0xFF3E7C6B, CategoryKind.EXPENSE),
    INVESTMENT("Investments", 0xFF1F7A8C, CategoryKind.EXPENSE),
    CASH("Cash", 0xFF6B7280, CategoryKind.EXPENSE),
    GIFTS("Gifts & donations", 0xFFD0743C, CategoryKind.EXPENSE),
    PEOPLE("Paid to people", 0xFF8A6D3B, CategoryKind.EXPENSE),
    OTHER("Other", 0xFFA39E93, CategoryKind.EXPENSE),

    SALARY("Salary", 0xFF0A7A53, CategoryKind.INCOME),
    REFUND("Refunds & cashback", 0xFF2E9E6A, CategoryKind.INCOME),
    INCOME("Other income", 0xFF138A61, CategoryKind.INCOME),

    TRANSFER("Transfer", 0xFF8A918C, CategoryKind.TRANSFER);

    companion object {
        fun of(name: String?): Category = entries.firstOrNull { it.name == name } ?: OTHER
        val expense = entries.filter { it.kind == CategoryKind.EXPENSE }
        val income = entries.filter { it.kind == CategoryKind.INCOME }
        fun forType(type: TxnType) = if (type == TxnType.DEBIT) expense + TRANSFER else income + TRANSFER
    }
}

/** Output of the SMS and notification parsers, before it is stored. */
data class ParsedTxn(
    val amountPaise: Long,
    val type: TxnType,
    val merchant: String?,
    val vpa: String?,
    val bank: String?,
    val last4: String?,
    val channel: Channel,
    val balancePaise: Long?,
    val refNo: String?,
    /** Credit-card bill payment (either side). Never counted as spending or income. */
    val isCardBillPayment: Boolean = false,
    val hint: String? = null,
)

sealed interface ParseResult {
    data class Txn(val txn: ParsedTxn) : ParseResult
    /** Not a transaction (OTP, promo, reminder, failed payment...). Discarded, never stored. */
    data class Ignored(val reason: String) : ParseResult
    /** Looks like a bank transaction but we could not read it reliably: goes to "Needs review". */
    data class NeedsReview(val reason: String, val amountPaise: Long?) : ParseResult
}
