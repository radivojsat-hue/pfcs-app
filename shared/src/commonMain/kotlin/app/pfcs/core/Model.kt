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

@Serializable
data class Settings(
    val baseCurrency: String = "EUR",
    val transferFeeCategoryId: String = "CAT-EXP-019",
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
) {
    fun account(id: String?) = accounts.firstOrNull { it.id.equals(id, ignoreCase = true) }
    fun category(id: String?) = categories.firstOrNull { it.id.equals(id, ignoreCase = true) }
    fun transaction(id: String?) = transactions.firstOrNull { it.id.equals(id, ignoreCase = true) }
    fun transfer(id: String?) = transfers.firstOrNull { it.id.equals(id, ignoreCase = true) }

    val hasFinancialData: Boolean
        get() = transactions.isNotEmpty() || transfers.isNotEmpty() || budget.isNotEmpty()
}
