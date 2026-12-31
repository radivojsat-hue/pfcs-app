package app.pfcs.data

import app.cash.sqldelight.db.SqlDriver
import app.pfcs.core.Account
import app.pfcs.core.BudgetEntry
import app.pfcs.core.Category
import app.pfcs.core.CategoryType
import app.pfcs.core.EntryType
import app.pfcs.core.Goal
import app.pfcs.core.Ledger
import app.pfcs.core.Recurring
import app.pfcs.core.LedgerStore
import app.pfcs.core.Settings
import app.pfcs.core.Transaction
import app.pfcs.core.Transfer
import app.pfcs.core.TxType
import app.pfcs.db.PfcsDatabase
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import app.pfcs.db.Account as AccountRow
import app.pfcs.db.Budget as BudgetRow
import app.pfcs.db.Category as CategoryRow
import app.pfcs.db.Goal as GoalRow
import app.pfcs.db.Recurring as RecurringRow
import app.pfcs.db.Transfer as TransferRow
import app.pfcs.db.Tx as TxRow

/** Ledger stored in the SQLite database on the phone. */
class SqlStore(driver: SqlDriver) : LedgerStore {
    private val db = PfcsDatabase(driver)
    private val q = db.pfcsQueries

    override fun load(): Ledger? {
        val settings = q.allSettings().executeAsList().associate { it.name to it.value_ }
        if (settings.isEmpty()) return null
        return Ledger(
            accounts = q.allAccounts().executeAsList().map { it.toModel() },
            categories = q.allCategories().executeAsList().map { it.toModel() },
            transactions = q.allTx().executeAsList().map { it.toModel() },
            transfers = q.allTransfers().executeAsList().map { it.toModel() },
            budget = q.allBudget().executeAsList().map { it.toModel() },
            settings = Settings(
                baseCurrency = settings["BaseCurrency"] ?: "EUR",
                transferFeeCategoryId = settings["TransferFeeCategoryID"] ?: "CAT-EXP-019",
                monthStartDay = settings["MonthStartDay"]?.toIntOrNull()?.coerceIn(1, 28) ?: 1,
            ),
            recurring = q.allRecurring().executeAsList().map { it.toModel() },
            goals = q.allGoals().executeAsList().map { it.toModel() },
        )
    }

    override fun replaceAll(ledger: Ledger) = db.transaction {
        q.clearAccounts(); q.clearCategories(); q.clearTx(); q.clearTransfers(); q.clearBudget(); q.clearSettings()
        q.clearRecurring(); q.clearGoals()
        ledger.accounts.forEach { q.upsertAccount(it.toRow()) }
        ledger.categories.forEach { q.upsertCategory(it.toRow()) }
        ledger.transactions.forEach { q.upsertTx(it.toRow()) }
        ledger.transfers.forEach { q.upsertTransfer(it.toRow()) }
        ledger.budget.forEach { q.upsertBudget(it.toRow()) }
        ledger.recurring.forEach { q.upsertRecurring(it.toRow()) }
        ledger.goals.forEach { q.upsertGoal(it.toRow()) }
        writeSettings(ledger.settings)
    }

    override fun upsertAccount(a: Account) = q.upsertAccount(a.toRow())
    override fun deleteAccount(id: String) = q.deleteAccount(id)
    override fun upsertCategory(c: Category) = q.upsertCategory(c.toRow())
    override fun deleteCategory(id: String) = q.deleteCategory(id)
    override fun upsertTransaction(t: Transaction) = q.upsertTx(t.toRow())
    override fun upsertTransfer(t: Transfer) = q.upsertTransfer(t.toRow())
    override fun upsertBudget(b: BudgetEntry) = q.upsertBudget(b.toRow())
    override fun deleteBudget(id: String) = q.deleteBudget(id)
    override fun saveSettings(s: Settings) = db.transaction { writeSettings(s) }
    override fun upsertRecurring(r: Recurring) = q.upsertRecurring(r.toRow())
    override fun deleteRecurring(id: String) = q.deleteRecurring(id)
    override fun upsertGoal(g: Goal) = q.upsertGoal(g.toRow())
    override fun deleteGoal(id: String) = q.deleteGoal(id)

    private fun writeSettings(s: Settings) {
        q.upsertSetting("BaseCurrency", s.baseCurrency)
        q.upsertSetting("TransferFeeCategoryID", s.transferFeeCategoryId)
        q.upsertSetting("MonthStartDay", s.monthStartDay.toString())
    }
}

private fun Boolean.int() = if (this) 1L else 0L
private fun d(s: String) = LocalDate.parse(s)
private fun ts(s: String) = LocalDateTime.parse(s)

private fun Account.toRow() = AccountRow(id, name, type, openingBalance, openingDate.toString(), institution,
    isActive.int(), notes, createdAt.toString(), updatedAt.toString())
private fun AccountRow.toModel() = Account(id, name, type, opening_balance, d(opening_date), institution,
    is_active != 0L, notes, ts(created_at), ts(updated_at))

private fun Category.toRow() = CategoryRow(id, name, type.name, group, sortOrder.toLong(), isActive.int(), createdAt.toString())
private fun CategoryRow.toModel() = Category(id, name, CategoryType.valueOf(type), grp, sort_order.toInt(),
    is_active != 0L, ts(created_at))

private fun Transaction.toRow() = TxRow(id, date.toString(), type.name, categoryId, accountId, amount, relatedId,
    description, payee, notes, createdAt.toString(), updatedAt.toString(), isVoided.int())
private fun TxRow.toModel() = Transaction(id, d(date), TxType.valueOf(type), category_id, account_id, amount, related_id,
    description, payee, notes, ts(created_at), ts(updated_at), is_voided != 0L)

private fun Transfer.toRow() = TransferRow(id, date.toString(), fromAccountId, toAccountId, amount, fee, feeCategoryId,
    description, payee, notes, createdAt.toString(), updatedAt.toString(), isVoided.int())
private fun TransferRow.toModel() = Transfer(id, d(date), from_account_id, to_account_id, amount, fee, fee_category_id,
    description, payee, notes, ts(created_at), ts(updated_at), is_voided != 0L)

private fun BudgetEntry.toRow() = BudgetRow(id, year.toLong(), month.toLong(), categoryId, planned, notes,
    createdAt.toString(), updatedAt.toString())
private fun BudgetRow.toModel() = BudgetEntry(id, year.toInt(), month.toInt(), category_id, planned, notes,
    ts(created_at), ts(updated_at))

private fun Recurring.toRow() = RecurringRow(id, type.name, day.toLong(), amount, accountId, toAccountId, categoryId, fee,
    payee, description, startDate.toString(), lastDone?.toString(), isActive.int(), createdAt.toString(), updatedAt.toString())
private fun RecurringRow.toModel() = Recurring(id, EntryType.valueOf(type), day.toInt(), amount, account_id, to_account_id, category_id, fee,
    payee, description, d(start_date), last_done?.let(::d), is_active != 0L, ts(created_at), ts(updated_at))

private fun Goal.toRow() = GoalRow(id, name, target, saved, accountId, deadline?.toString(), createdAt.toString(), updatedAt.toString())
private fun GoalRow.toModel() = Goal(id, name, target, saved, account_id, deadline?.let(::d), ts(created_at), ts(updated_at))
