package app.pfcs.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

/**
 * Data model of PFCS. It mirrors the tables of the Excel workbook
 * (tblAccounts, tblCategories, tblTransactions, tblTransfers, tblBudget, tblSettings)
 * with the same IDs, so records can move between the workbook and the app.
 *
 * Money is stored as whole cents (Long) to avoid rounding errors.
 */

@Serializable
enum class CategoryType { Income, Expense }

@Serializable
enum class TxType { Income, Expense, Refund }

/** What the entry form can save: the three transaction types and a transfer. */
enum class EntryType { Income, Expense, Refund, Transfer }

@Serializable
data class Account(
    val id: String,
    val name: String,
    val type: String,
    val openingBalance: Long,
    val openingDate: LocalDate,
    val institution: String = "",
    val isActive: Boolean = true,
    val notes: String = "",
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
)

@Serializable
data class Category(
    val id: String,
    val name: String,
    val type: CategoryType,
    val group: String = "",
    val sortOrder: Int,
    val isActive: Boolean = true,
    val createdAt: LocalDateTime,
)

@Serializable
data class Transaction(
    val id: String,
    val date: LocalDate,
    val type: TxType,
    val categoryId: String,
    val accountId: String,
    val amount: Long,
    val relatedId: String? = null,
    val description: String = "",
    val payee: String = "",
    val notes: String = "",
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val isVoided: Boolean = false,
)

@Serializable
data class Transfer(
    val id: String,
    val date: LocalDate,
    val fromAccountId: String,
    val toAccountId: String,
    val amount: Long,
    val fee: Long = 0,
    val feeCategoryId: String? = null,
    val description: String = "",
    val payee: String = "",
    val notes: String = "",
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val isVoided: Boolean = false,
)

@Serializable
data class BudgetEntry(
    val id: String,
    val year: Int,
    val month: Int,
    val categoryId: String,
    val planned: Long,
    val notes: String = "",
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
)

/**
 * An income, expense or transfer that repeats every month, such as rent or salary.
 * The app offers it for entry once its day has come; nothing is saved without a tap.
 */
@Serializable
data class Recurring(
    val id: String,
    val type: EntryType,
    /** Day of the month, 1 to 31; a shorter month uses its last day. */
    val day: Int,
    val amount: Long,
    val accountId: String,
    val toAccountId: String? = null,
    /** Income or expense category; for a transfer the fee category (null = the default one). */
    val categoryId: String? = null,
    val fee: Long = 0,
    val payee: String = "",
    val description: String = "",
    /** No occurrence before this date. */
    val startDate: LocalDate,
    /** The last occurrence that was entered or skipped. */
    val lastDone: LocalDate? = null,
    val isActive: Boolean = true,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
)

/** A savings goal. Progress is the balance of [accountId], or the amount the person puts aside by hand ([saved]). */
@Serializable
data class Goal(
    val id: String,
    val name: String,
    val target: Long,
    val saved: Long = 0,
    val accountId: String? = null,
    val deadline: LocalDate? = null,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
)

@Serializable
data class Settings(
    val baseCurrency: String = "EUR",
    val transferFeeCategoryId: String = "CAT-EXP-019",
    /**
     * Day the budget month starts on, 1..28 (e.g. payday). With 5, "January" runs from 5 January
     * to 4 February; budget, dashboard and analysis all count by that period.
     */
    val monthStartDay: Int = 1,
)

/** Everything the app knows. Also the format of a backup file. */
@Serializable
data class Ledger(
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val transfers: List<Transfer> = emptyList(),
    val budget: List<BudgetEntry> = emptyList(),
    val settings: Settings = Settings(),
    /** App only (not in the Excel workbook). */
    val recurring: List<Recurring> = emptyList(),
    val goals: List<Goal> = emptyList(),
) {
    fun account(id: String?) = accounts.firstOrNull { it.id.equals(id, ignoreCase = true) }
    fun category(id: String?) = categories.firstOrNull { it.id.equals(id, ignoreCase = true) }
    fun transaction(id: String?) = transactions.firstOrNull { it.id.equals(id, ignoreCase = true) }
    fun transfer(id: String?) = transfers.firstOrNull { it.id.equals(id, ignoreCase = true) }
    fun recurring(id: String?) = recurring.firstOrNull { it.id.equals(id, ignoreCase = true) }
    fun goal(id: String?) = goals.firstOrNull { it.id.equals(id, ignoreCase = true) }

    val hasFinancialData: Boolean
        get() = transactions.isNotEmpty() || transfers.isNotEmpty() || budget.isNotEmpty()
}
