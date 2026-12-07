package app.pfcs.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/** Form fields, used to point the person at the field that needs fixing. */
enum class Field {
    Type, Date, Amount, Account, ToAccount, Category, RelatedExpense, Fee,
    Name, AccountType, OpeningBalance, OpeningDate, SortOrder, Currency, FeeCategory,
}

/** Questions the person must answer with Yes before a save goes ahead. */
enum class Confirm { Duplicate, RefundCategory, Deactivate, Delete, Void, Restore, CopyBudget }

sealed interface Outcome {
    /** Saved. [warning] is set when a balance went below zero (the record is still kept). */
    data class Done(val id: String, val message: String, val warning: String? = null) : Outcome

    /** Not saved; [field] is the form field to fix. */
    data class Rejected(val message: String, val field: Field? = null) : Outcome

    /** Needs a Yes first: call again with [confirm] added to the confirmed set. */
    data class Ask(val confirm: Confirm, val title: String, val message: String) : Outcome
}

data class EntryInput(
    val type: EntryType?,
    val date: LocalDate?,
    val amount: Long?,
    val accountId: String?,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val relatedExpenseId: String? = null,
    /** Transfer fee; null or 0 = no fee. Negative values are rejected. */
    val fee: Long? = null,
    val payee: String = "",
    val description: String = "",
    val notes: String = "",
    /** ID of the record being edited (TX-… or TR-…), or null for a new one. */
    val editId: String? = null,
)

data class AccountInput(
    val name: String,
    val type: String,
    val openingBalance: Long?,
    val openingDate: LocalDate?,
    val institution: String = "",
    val notes: String = "",
    val editId: String? = null,
)

data class CategoryInput(
    val name: String,
    val type: CategoryType?,
    val group: String = "",
    /** null = next free number for that type. */
    val sortOrder: Int? = null,
    val editId: String? = null,
)

/** Where changes are written. The engine calls it only after every check has passed. */
interface LedgerStore {
    fun load(): Ledger?
    fun replaceAll(ledger: Ledger)
    fun upsertAccount(a: Account)
    fun deleteAccount(id: String)
    fun upsertCategory(c: Category)
    fun deleteCategory(id: String)
    fun upsertTransaction(t: Transaction)
    fun upsertTransfer(t: Transfer)
    fun upsertBudget(b: BudgetEntry)
    fun deleteBudget(id: String)
    fun saveSettings(s: Settings)
}

class InMemoryStore(private var data: Ledger? = null) : LedgerStore {
    override fun load() = data
    override fun replaceAll(ledger: Ledger) { data = ledger }
    private fun edit(f: (Ledger) -> Ledger) { data = f(data ?: Ledger()) }
    override fun upsertAccount(a: Account) = edit { l -> l.copy(accounts = l.accounts.upsert(a) { it.id }) }
    override fun deleteAccount(id: String) = edit { l -> l.copy(accounts = l.accounts.filterNot { it.id == id }) }
    override fun upsertCategory(c: Category) = edit { l -> l.copy(categories = l.categories.upsert(c) { it.id }) }
    override fun deleteCategory(id: String) = edit { l -> l.copy(categories = l.categories.filterNot { it.id == id }) }
    override fun upsertTransaction(t: Transaction) = edit { l -> l.copy(transactions = l.transactions.upsert(t) { it.id }) }
    override fun upsertTransfer(t: Transfer) = edit { l -> l.copy(transfers = l.transfers.upsert(t) { it.id }) }
    override fun upsertBudget(b: BudgetEntry) = edit { l -> l.copy(budget = l.budget.upsert(b) { it.id }) }
    override fun deleteBudget(id: String) = edit { l -> l.copy(budget = l.budget.filterNot { it.id == id }) }
    override fun saveSettings(s: Settings) = edit { l -> l.copy(settings = s) }
}

internal fun <T> List<T>.upsert(item: T, key: (T) -> String): List<T> {
    val i = indexOfFirst { key(it) == key(item) }
    return if (i < 0) this + item else toMutableList().also { it[i] = item }
}

/**
 * The rules of PFCS 1.0 (modPFCS_v1_15.bas), without Excel.
 * Every public function checks first, then writes, then returns an [Outcome].
 */
class Pfcs(
    private val store: LedgerStore,
    private val now: () -> LocalDateTime,
    private val initial: () -> Ledger = { Defaults.ledger(now()) },
) {
    private val _ledger = MutableStateFlow(store.load() ?: initial().also { store.replaceAll(it) })
    val ledger: StateFlow<Ledger> = _ledger.asStateFlow()
    private val l get() = _ledger.value
    private val cur get() = " " + l.settings.baseCurrency

    private fun commit(write: () -> Unit) {
        write()
        _ledger.value = store.load() ?: l
    }

    // ------------------------------------------------------------------
    // Transactions and transfers
    // ------------------------------------------------------------------

    fun saveEntry(input: EntryInput, confirmed: Set<Confirm> = emptySet()): Outcome {
        val type = input.type ?: return Outcome.Rejected("Select a transaction type first.", Field.Type)
        val editId = input.editId?.trim()?.ifEmpty { null }
        if (editId != null) {
            val original = storedType(editId)
                ?: return Outcome.Rejected("$editId was not found any more. The form leaves edit mode.")
            if (original != type) {
                return Outcome.Rejected(
                    "You are editing $editId ($original). The type cannot be changed to $type.\n" +
                        "Set the type back, or Void it and enter a new transaction.", Field.Type,
                )
            }
        }
        return if (type == EntryType.Transfer) saveTransfer(input, editId, confirmed)
        else saveSimple(TxType.valueOf(type.name), input, editId, confirmed)
    }

    private fun storedType(id: String): EntryType? =
        l.transaction(id)?.let { EntryType.valueOf(it.type.name) } ?: l.transfer(id)?.let { EntryType.Transfer }

    private fun saveSimple(type: TxType, input: EntryInput, editId: String?, confirmed: Set<Confirm>): Outcome {
        val catType = if (type == TxType.Income) CategoryType.Income else CategoryType.Expense
        val article = if (catType == CategoryType.Income) "an Income" else "an Expense"
        val editing = editId?.let { l.transaction(it) }
        if (editId != null) {
            if (editing == null) return Outcome.Rejected("$editId was not found.")
            if (editing.isVoided) return Outcome.Rejected("$editId is voided. Restore it first if you want to change it.")
        }

        val date = input.date ?: return Outcome.Rejected("Enter a valid date, for example 15.03.2026.", Field.Date)
        val amount = input.amount?.takeIf { it > 0 }
            ?: return Outcome.Rejected("Enter an amount greater than zero.", Field.Amount)

        val acc = l.account(input.accountId) ?: return Outcome.Rejected("Select an account.", Field.Account)
        if (!acc.isActive) return Outcome.Rejected("Account '${acc.name}' is inactive. Select an active account.", Field.Account)
        if (date < acc.openingDate) {
            return Outcome.Rejected(
                "The date cannot be earlier than the opening balance date of ${acc.name} (${Fmt.date(acc.openingDate)}).",
                Field.Date,
            )
        }

        val payee = input.payee.trim()
        val descr = input.description.trim()
        val notes = input.notes.trim()
        val relatedId = if (type == TxType.Refund) input.relatedExpenseId?.trim()?.ifEmpty { null } else null
        var leftToRefund = 0L
        val categoryId: String

        if (relatedId != null) {
            // Linked refund: the original expense sets the rules.
            val rel = l.transaction(relatedId)
                ?: return Outcome.Rejected("The related expense $relatedId was not found.", Field.RelatedExpense)
            if (rel.type != TxType.Expense || rel.isVoided) {
                return Outcome.Rejected("$relatedId is not an active Expense, so a refund cannot be linked to it.", Field.RelatedExpense)
            }
            if (date < rel.date) {
                return Outcome.Rejected(
                    "A refund cannot be dated before the expense it refunds ($relatedId, ${Fmt.date(rel.date)}).", Field.Date,
                )
            }
            leftToRefund = rel.amount - linkedRefundTotal(rel.id, excludeId = editId)
            if (amount > leftToRefund) {
                return Outcome.Rejected(
                    "The refund (${Fmt.money(amount)}) is larger than what is left to refund for $relatedId " +
                        "(${Fmt.money(leftToRefund)}).", Field.Amount,
                )
            }
            val chosen = input.categoryId?.ifEmpty { null }
            if (chosen != null && !chosen.equals(rel.categoryId, ignoreCase = true) && Confirm.RefundCategory !in confirmed) {
                val name = l.category(rel.categoryId)?.name ?: rel.categoryId
                return Outcome.Ask(
                    Confirm.RefundCategory, "Refund category",
                    "A linked refund uses the category of the original expense: $name.\n\nUse $name for this refund?",
                )
            }
            categoryId = rel.categoryId
        } else {
            val cat = l.category(input.categoryId) ?: return Outcome.Rejected("Select $article category.", Field.Category)
            if (cat.type != catType) {
                return Outcome.Rejected("'${cat.name}' is not $article category. Select a category from the list.", Field.Category)
            }
            if (!cat.isActive) return Outcome.Rejected("Category '${cat.name}' is inactive. Select an active category.", Field.Category)
            categoryId = cat.id
        }

        // Transfer fees are recorded only as part of a Transfer, never as a separate Expense.
        if (type == TxType.Expense && categoryId.equals(l.settings.transferFeeCategoryId, ignoreCase = true)) {
            val name = l.category(categoryId)?.name ?: categoryId
            return Outcome.Rejected(
                "'$name' is used only for fees that are part of a Transfer.\n" +
                    "Record the fee together with the transfer, or choose another Expense category.", Field.Category,
            )
        }

        // An expense that already has refunds stays consistent with them.
        if (editing != null && type == TxType.Expense) {
            val refunded = linkedRefundTotal(editing.id)
            if (refunded > 0) {
                if (amount < refunded) {
                    return Outcome.Rejected(
                        "${editing.id} already has refunds of ${Fmt.money(refunded)}. The amount cannot be lower than that.",
                        Field.Amount,
                    )
                }
                if (!categoryId.equals(editing.categoryId, ignoreCase = true)) {
                    return Outcome.Rejected(
                        "${editing.id} has linked refunds, so its category cannot be changed (refunds use the same category).",
                        Field.Category,
                    )
                }
                val firstRefund = activeRefunds(editing.id).minOfOrNull { it.date }
                if (firstRefund != null && date > firstRefund) {
                    return Outcome.Rejected(
                        "The date cannot be after the first linked refund (${Fmt.date(firstRefund)}).", Field.Date,
                    )
                }
            }
        }

        if (Confirm.Duplicate !in confirmed) {
            val dup = l.transactions.any {
                !it.isVoided && it.type == type && !it.id.equals(editId, ignoreCase = true) &&
                    it.accountId == acc.id && it.categoryId == categoryId && it.date == date && it.amount == amount &&
                    it.description.equals(descr, ignoreCase = true) && it.payee.equals(payee, ignoreCase = true)
            }
            if (dup) {
                return Outcome.Ask(
                    Confirm.Duplicate, "Possible duplicate",
                    "An active $type with the same date, account, category, amount, payee and description already exists.\n\n" +
                        "Save another identical transaction?",
                )
            }
        }

        val stamp = now()
        val id = editId?.let { editing!!.id } ?: nextId(l.transactions.map { it.id }, "TX-", 6)
        val record = Transaction(
            id = id, date = date, type = type, categoryId = categoryId, accountId = acc.id, amount = amount,
            relatedId = relatedId?.let { l.transaction(it)!!.id }, description = descr, payee = payee, notes = notes,
            createdAt = editing?.createdAt ?: stamp, updatedAt = stamp, isVoided = false,
        )
        commit { store.upsertTransaction(record) }

        val bal = Reports.balance(l, acc.id)
        var msg = "$type ${if (editing != null) "updated" else "saved"}.\n\n" +
            "ID: $id\nDate: ${Fmt.date(date)}\nAccount: ${acc.name}\nAmount: ${Fmt.money(amount)}$cur\n\n" +
            "New balance of ${acc.name}: ${Fmt.money(bal)}$cur"
        if (relatedId != null) msg += "\nLinked to ${record.relatedId}. Left to refund: ${Fmt.money(leftToRefund - amount)}$cur"
        val warning = if (bal < 0) "Warning: the balance of ${acc.name} is below zero." else null
        return Outcome.Done(id, msg, warning)
    }

    private fun saveTransfer(input: EntryInput, editId: String?, confirmed: Set<Confirm>): Outcome {
        val editing = editId?.let { l.transfer(it) }
        if (editId != null) {
            if (editing == null) return Outcome.Rejected("$editId was not found.")
            if (editing.isVoided) return Outcome.Rejected("$editId is voided. Restore it first if you want to change it.")
        }
        val date = input.date ?: return Outcome.Rejected("Enter a valid date, for example 15.03.2026.", Field.Date)
        val amount = input.amount?.takeIf { it > 0 }
            ?: return Outcome.Rejected("Enter the amount to transfer (greater than zero).", Field.Amount)
        val fee = input.fee ?: 0
        if (fee < 0) return Outcome.Rejected("Enter the transfer fee as 0 or more, or leave it empty if there is no fee.", Field.Fee)

        if (input.accountId.isNullOrEmpty()) return Outcome.Rejected("Select the account the money leaves (From account).", Field.Account)
        if (input.toAccountId.isNullOrEmpty()) return Outcome.Rejected("Select the account that receives the money (To account).", Field.ToAccount)
        if (input.accountId.equals(input.toAccountId, ignoreCase = true)) {
            return Outcome.Rejected("From account and To account must be different.", Field.ToAccount)
        }
        val from = checkAccountForDate(input.accountId, date, Field.Account).let { it.second ?: return it.first!! }
        val to = checkAccountForDate(input.toAccountId, date, Field.ToAccount).let { it.second ?: return it.first!! }

        var feeCategory: Category? = null
        if (fee > 0) {
            val chosen = input.categoryId?.ifEmpty { null }
            feeCategory = if (chosen == null) {
                l.category(l.settings.transferFeeCategoryId)
                    ?: return Outcome.Rejected("Select the fee category (an Expense category).", Field.Category)
            } else {
                val c = l.category(chosen)
                if (c == null || c.type != CategoryType.Expense) {
                    return Outcome.Rejected("'${c?.name ?: chosen}' is not an Expense category. Select the fee category from the list.", Field.Category)
                }
                if (!c.isActive) return Outcome.Rejected("Category '${c.name}' is inactive. Select an active category.", Field.Category)
                c
            }
        }

        val payee = input.payee.trim()
        val descr = input.description.trim()
        val notes = input.notes.trim()
        if (Confirm.Duplicate !in confirmed) {
            val dup = l.transfers.any {
                !it.isVoided && !it.id.equals(editId, ignoreCase = true) && it.fromAccountId == from.id &&
                    it.toAccountId == to.id && it.description.equals(descr, ignoreCase = true) &&
                    it.amount == amount && it.fee == fee && it.date == date
            }
            if (dup) {
                return Outcome.Ask(
                    Confirm.Duplicate, "Possible duplicate",
                    "An active transfer with the same date, accounts, amount, fee and description already exists.\n\n" +
                        "Save another identical transfer?",
                )
            }
        }

        val stamp = now()
        val id = editing?.id ?: nextId(l.transfers.map { it.id }, "TR-", 6)
        val record = Transfer(
            id = id, date = date, fromAccountId = from.id, toAccountId = to.id, amount = amount, fee = fee,
            feeCategoryId = if (fee > 0) feeCategory!!.id else null, description = descr, payee = payee, notes = notes,
            createdAt = editing?.createdAt ?: stamp, updatedAt = stamp, isVoided = false,
        )
        commit { store.upsertTransfer(record) }

        val fromBal = Reports.balance(l, from.id)
        val toBal = Reports.balance(l, to.id)
        var msg = "Transfer ${if (editing != null) "updated" else "saved"}.\n\nID: $id\nDate: ${Fmt.date(date)}\n" +
            "From ${from.name} to ${to.name}: ${Fmt.money(amount)}$cur"
        if (fee > 0) msg += "\nFee: ${Fmt.money(fee)}$cur (${feeCategory!!.name})"
        msg += "\n\nNew balance of ${from.name}: ${Fmt.money(fromBal)}$cur\nNew balance of ${to.name}: ${Fmt.money(toBal)}$cur"
        val warning = if (fromBal < 0) "Warning: the balance of ${from.name} is below zero." else null
        return Outcome.Done(id, msg, warning)
    }

    /** Account must exist, be active and have an opening date on or before the date. */
    private fun checkAccountForDate(id: String?, date: LocalDate, field: Field): Pair<Outcome?, Account?> {
        val acc = l.account(id) ?: return Outcome.Rejected("Account '$id' was not found.", field) to null
        if (!acc.isActive) return Outcome.Rejected("Account '${acc.name}' is inactive. Select an active account.", field) to null
        if (date < acc.openingDate) {
            return Outcome.Rejected(
                "The date cannot be earlier than the opening balance date of ${acc.name} (${Fmt.date(acc.openingDate)}).",
                Field.Date,
            ) to null
        }
        return null to acc
    }

    fun activeRefunds(expenseId: String): List<Transaction> =
        l.transactions.filter {
            it.type == TxType.Refund && !it.isVoided && it.relatedId.equals(expenseId, ignoreCase = true)
        }

    fun linkedRefundTotal(expenseId: String, excludeId: String? = null): Long =
        activeRefunds(expenseId).filterNot { it.id.equals(excludeId, ignoreCase = true) }.sumOf { it.amount }

    /** Active expenses a refund can still be linked to (something left to refund). */
    fun refundableExpenses(editId: String? = null): List<Pair<Transaction, Long>> =
        l.transactions.filter { it.type == TxType.Expense && !it.isVoided }
            .map { it to (it.amount - linkedRefundTotal(it.id, editId)) }
            .filter { it.second > 0 || l.transaction(editId)?.relatedId == it.first.id }
            .sortedByDescending { it.first.date }

    // ------------------------------------------------------------------
    // Void and restore
    // ------------------------------------------------------------------

    fun void(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val tx = l.transaction(id)
        val tr = l.transfer(id)
        if (tx == null && tr == null) return Outcome.Rejected("$id was not found.")
        if (tx?.isVoided == true || tr?.isVoided == true) return Outcome.Rejected("$id is already voided.")
        if (tx != null && tx.type == TxType.Expense) {
            val refunds = activeRefunds(tx.id)
            if (refunds.isNotEmpty()) {
                return Outcome.Rejected(
                    "${tx.id} has active refunds linked to it: ${refunds.joinToString(", ") { it.id }}.\nVoid those refunds first.",
                )
            }
        }
        if (Confirm.Void !in confirmed) {
            return Outcome.Ask(
                Confirm.Void, "Void $id",
                "Void this transaction?\n\n${summary(id)}\n\n" +
                    "It stays in the history as Voided and is no longer counted in balances and totals.",
            )
        }
        val stamp = now()
        commit {
            if (tx != null) store.upsertTransaction(tx.copy(isVoided = true, updatedAt = stamp))
            else store.upsertTransfer(tr!!.copy(isVoided = true, updatedAt = stamp))
        }
        return balanceOutcome(id, "$id voided.")
    }

    fun restore(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val tx = l.transaction(id)
        val tr = l.transfer(id)
        if (tx == null && tr == null) return Outcome.Rejected("$id was not found.")
        if (tx?.isVoided == false || tr?.isVoided == false) {
            return Outcome.Rejected("$id is active; there is nothing to restore.")
        }
        val problem: String? = if (tr != null) {
            inactiveAccountProblem(tr.fromAccountId) ?: inactiveAccountProblem(tr.toAccountId)
        } else {
            inactiveAccountProblem(tx!!.accountId) ?: run {
                val relId = tx.relatedId
                if (tx.type != TxType.Refund || relId == null) return@run null
                val rel = l.transaction(relId)
                when {
                    rel == null -> "The related expense $relId no longer exists."
                    rel.isVoided -> "The related expense $relId is voided. Restore it first."
                    else -> {
                        val left = rel.amount - linkedRefundTotal(rel.id)
                        if (tx.amount > left) "Restoring would refund more than $relId allows (left: ${Fmt.money(left)})." else null
                    }
                }
            }
        }
        if (problem != null) return Outcome.Rejected("$id cannot be restored.\n$problem")
        if (Confirm.Restore !in confirmed) {
            return Outcome.Ask(
                Confirm.Restore, "Restore $id",
                "Restore this transaction?\n\n${summary(id)}\n\nIt will be counted in balances and totals again.",
            )
        }
        val stamp = now()
        commit {
            if (tx != null) store.upsertTransaction(tx.copy(isVoided = false, updatedAt = stamp))
            else store.upsertTransfer(tr!!.copy(isVoided = false, updatedAt = stamp))
        }
        return balanceOutcome(id, "$id restored.")
    }

    private fun inactiveAccountProblem(accountId: String): String? {
        val a = l.account(accountId) ?: return "Account $accountId no longer exists."
        return if (!a.isActive) "Account ${a.name} is inactive. Activate it first." else null
    }

    private fun accountName(id: String) = l.account(id)?.name ?: id

    fun summary(id: String): String {
        l.transfer(id)?.let {
            return "${it.id}  |  Transfer  |  ${Fmt.date(it.date)}  |  ${Fmt.money(it.amount)}  |  " +
                "${accountName(it.fromAccountId)} -> ${accountName(it.toAccountId)}"
        }
        val t = l.transaction(id) ?: return id
        return "${t.id}  |  ${t.type}  |  ${Fmt.date(t.date)}  |  ${Fmt.money(t.amount)}  |  ${accountName(t.accountId)}"
    }

    private fun balanceOutcome(id: String, first: String): Outcome.Done {
        val ids = l.transfer(id)?.let { listOf(it.fromAccountId, it.toAccountId) } ?: listOf(l.transaction(id)!!.accountId)
        val lines = ids.joinToString("\n") { "Balance of ${accountName(it)}: ${Fmt.money(Reports.balance(l, it))}$cur" }
        val below = ids.filter { Reports.balance(l, it) < 0 }
        val warning = if (below.isEmpty()) null else "Warning: the balance of ${below.joinToString(" and ") { accountName(it) }} is below zero."
        return Outcome.Done(id, "$first\n\n$lines", warning)
    }

    // ------------------------------------------------------------------
    // Monthly budget
    // ------------------------------------------------------------------

    /**
     * Saves the changed amounts of one month. A null amount = Not budgeted (the record is removed);
     * 0 is a saved budget of zero. One record per Year + Month + Category.
     */
    fun saveBudget(period: YearMonth, changes: Map<String, Long?>): Outcome {
        if (changes.isEmpty()) return Outcome.Rejected("There are no unsaved changes for $period.")
        val bad = changes.filter { (_, v) -> v != null && v < 0 }.keys
        if (bad.isNotEmpty()) {
            return Outcome.Rejected("Nothing was saved. These amounts are not valid (use 0 or more):\n" +
                bad.joinToString("\n") { "- " + (l.category(it)?.name ?: it) })
        }
        val unknown = changes.keys.filter { l.category(it) == null }
        if (unknown.isNotEmpty()) return Outcome.Rejected("Unknown categories: ${unknown.joinToString()}.")

        var added = 0; var updated = 0; var removed = 0
        val stamp = now()
        commit {
            for ((catId, amount) in changes) {
                val existing = l.budget.filter { it.year == period.year && it.month == period.month && it.categoryId == catId }
                if (amount == null) {
                    existing.forEach { store.deleteBudget(it.id); removed++ }
                } else if (existing.isNotEmpty()) {
                    store.upsertBudget(existing.first().copy(planned = amount, updatedAt = stamp)); updated++
                    existing.drop(1).forEach { store.deleteBudget(it.id); removed++ }
                } else {
                    val id = "BUD-${period.year}-${period.month.toString().padStart(2, '0')}-$catId"
                    store.upsertBudget(BudgetEntry(id, period.year, period.month, catId, amount, "", stamp, stamp)); added++
                }
            }
        }
        return Outcome.Done(
            "BUD-${period.year}-${period.month}",
            "Budget saved for $period.\n\nAdded: $added\nUpdated: $updated\nRemoved (Not budgeted): $removed",
        )
    }

    /** Amounts of the previous month, for the screen to show as unsaved changes. */
    fun previousMonthBudget(period: YearMonth): Map<String, Long> {
        val p = period.previous()
        val visible = Reports.budgetRows(l, period).map { it.category.id }.toSet()
        return l.budget.filter { it.year == p.year && it.month == p.month && it.categoryId in visible }
            .associate { it.categoryId to it.planned }
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    fun saveSettings(currency: String, feeCategoryId: String?): Outcome {
        val code = currency.trim().take(3).uppercase()
        if (code.length != 3 || !code.all { it in 'A'..'Z' }) return Outcome.Rejected("Choose the base currency from the list.", Field.Currency)
        val fee = l.category(feeCategoryId)
            ?: return Outcome.Rejected("Choose the category for transfer fees (an active Expense category).", Field.FeeCategory)
        if (fee.type != CategoryType.Expense) return Outcome.Rejected("'${fee.name}' is not an Expense category.", Field.FeeCategory)
        if (!fee.isActive) return Outcome.Rejected("'${fee.name}' is inactive. Choose an active Expense category.", Field.FeeCategory)

        val old = l.settings
        var newCode = code
        var lockNote: String? = null
        val changes = mutableListOf<String>()
        if (code != old.baseCurrency) {
            if (l.hasFinancialData) {
                lockNote = "The base currency stays ${old.baseCurrency}: it is locked because transactions, transfers " +
                    "or budgets already exist and all amounts are in ${old.baseCurrency}."
                newCode = old.baseCurrency
            } else {
                changes += "- Base currency: ${old.baseCurrency} -> $code"
            }
        }
        if (!fee.id.equals(old.transferFeeCategoryId, ignoreCase = true)) {
            changes += "- Category for transfer fees: ${l.category(old.transferFeeCategoryId)?.name ?: old.transferFeeCategoryId} -> ${fee.name}"
        }
        if (changes.isEmpty()) {
            return if (lockNote != null) Outcome.Rejected(lockNote, Field.Currency) else Outcome.Rejected("No changes to save.")
        }
        commit { store.saveSettings(Settings(newCode, fee.id)) }
        return Outcome.Done("SETTINGS", "Settings saved.\n" + changes.joinToString("\n"), lockNote)
    }

    // ------------------------------------------------------------------
    // Accounts
    // ------------------------------------------------------------------

    fun saveAccount(input: AccountInput): Outcome {
        val name = input.name.trim()
        val type = input.type.trim()
        if (name.isEmpty()) return Outcome.Rejected("Enter the account name.", Field.Name)
        if (type.isEmpty()) return Outcome.Rejected("Choose the account type.", Field.AccountType)
        val opening = input.openingBalance ?: 0
        if (opening < 0) return Outcome.Rejected("Enter the opening balance as 0 or more.", Field.OpeningBalance)
        val obDate = input.openingDate
            ?: return Outcome.Rejected("Enter the opening balance date, for example 01.01.2026.", Field.OpeningDate)
        val editId = input.editId?.ifEmpty { null }
        val dup = l.accounts.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (dup != null && !dup.id.equals(editId, ignoreCase = true)) {
            return Outcome.Rejected("An account named '$name' already exists (also among inactive accounts).", Field.Name)
        }
        val stamp = now()
        val record: Account
        if (editId != null) {
            val old = l.account(editId) ?: return Outcome.Rejected("$editId was not found. Start again.")
            // The opening date may move later only up to the first active transaction or transfer.
            if (obDate > old.openingDate) {
                val first = earliestActivity(old.id)
                if (first != null && first < obDate) {
                    return Outcome.Rejected(
                        "The opening date cannot be after ${Fmt.date(first)}, the date of the first transaction or " +
                            "transfer of this account.\nThe opening amount can still be changed.", Field.OpeningDate,
                    )
                }
            }
            record = old.copy(name = name, type = type, openingBalance = opening, openingDate = obDate,
                institution = input.institution.trim(), notes = input.notes.trim(), updatedAt = stamp)
        } else {
            record = Account(nextId(l.accounts.map { it.id }, "ACC-", 3), name, type, opening, obDate,
                input.institution.trim(), true, input.notes.trim(), stamp, stamp)
        }
        commit { store.upsertAccount(record) }
        return Outcome.Done(record.id, "Account ${if (editId != null) "updated" else "added"}: $name (${record.id}).")
    }

    fun earliestActivity(accountId: String): LocalDate? {
        val a = l.transactions.filter { !it.isVoided && it.accountId == accountId }.map { it.date }
        val b = l.transfers.filter { !it.isVoided && (it.fromAccountId == accountId || it.toAccountId == accountId) }.map { it.date }
        return (a + b).minOrNull()
    }

    fun toggleAccountActive(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val a = l.account(id) ?: return Outcome.Rejected("$id was not found.")
        if (Confirm.Deactivate !in confirmed) {
            return if (a.isActive) {
                val bal = Reports.balance(l, a.id)
                val extra = if (bal != 0L) "\n\nIts current balance is ${Fmt.money(bal)}$cur." else ""
                Outcome.Ask(Confirm.Deactivate, "Deactivate account",
                    "Deactivate ${a.name}?\nIt disappears from the account lists for new entries; its history and balance stay.$extra")
            } else {
                Outcome.Ask(Confirm.Deactivate, "Activate account", "Activate ${a.name} again?")
            }
        }
        commit { store.upsertAccount(a.copy(isActive = !a.isActive, updatedAt = now())) }
        return Outcome.Done(a.id, "${a.name} is now ${if (a.isActive) "inactive" else "active"}.")
    }

    fun deleteAccount(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val a = l.account(id) ?: return Outcome.Rejected("$id was not found.")
        val used = l.transactions.count { it.accountId == a.id } +
            l.transfers.count { it.fromAccountId == a.id } + l.transfers.count { it.toAccountId == a.id }
        if (used > 0) {
            return Outcome.Rejected("${a.name} cannot be deleted: it is used in $used transaction(s) or transfer(s), " +
                "including voided ones.\nDeactivate it instead.")
        }
        if (Confirm.Delete !in confirmed) {
            return Outcome.Ask(Confirm.Delete, "Delete account", "Delete ${a.name} (${a.id}) permanently?\nIt has never been used.")
        }
        commit { store.deleteAccount(a.id) }
        return Outcome.Done(a.id, "${a.name} deleted.")
    }

    // ------------------------------------------------------------------
    // Categories
    // ------------------------------------------------------------------

    fun saveCategory(input: CategoryInput): Outcome {
        val name = input.name.trim()
        if (name.isEmpty()) return Outcome.Rejected("Enter the category name.", Field.Name)
        val type = input.type ?: return Outcome.Rejected("Choose the category type: Income or Expense.", Field.Type)
        val editId = input.editId?.ifEmpty { null }
        if (input.sortOrder != null && input.sortOrder < 1) {
            return Outcome.Rejected("Enter the sort order as a whole number from 1 up, or leave it empty.", Field.SortOrder)
        }
        val sort = input.sortOrder ?: ((l.categories.filter { it.type == type && !it.id.equals(editId, true) }
            .maxOfOrNull { it.sortOrder } ?: 0) + 1)
        val dup = l.categories.firstOrNull { it.type == type && it.name.equals(name, ignoreCase = true) }
        if (dup != null && !dup.id.equals(editId, ignoreCase = true)) {
            return Outcome.Rejected("An $type category named '$name' already exists (also among inactive ones).", Field.Name)
        }
        val prefix = if (type == CategoryType.Income) "CAT-INC-" else "CAT-EXP-"
        if (editId != null) {
            val old = l.category(editId) ?: return Outcome.Rejected("$editId was not found. Start again.")
            if (old.type != type) {
                if (categoryUsage(old.id) > 0) {
                    return Outcome.Rejected("The type of a category that is already used cannot change (${old.type}).", Field.Type)
                }
                if (old.id.equals(l.settings.transferFeeCategoryId, ignoreCase = true)) {
                    return Outcome.Rejected("This category is used for transfer fees; it must stay an Expense category.", Field.Type)
                }
                // An unused category that changes type also gets an ID with the matching prefix.
                val newId = nextId(l.categories.map { it.id }, prefix, 3)
                val record = old.copy(id = newId, name = name, type = type, group = input.group.trim(), sortOrder = sort)
                commit { store.deleteCategory(old.id); store.upsertCategory(record) }
                return Outcome.Done(newId, "Category updated: $name ($newId, $type).")
            }
            val record = old.copy(name = name, group = input.group.trim(), sortOrder = sort)
            commit { store.upsertCategory(record) }
            return Outcome.Done(record.id, "Category updated: $name (${record.id}, $type).")
        }
        val record = Category(nextId(l.categories.map { it.id }, prefix, 3), name, type, input.group.trim(), sort, true, now())
        commit { store.upsertCategory(record) }
        return Outcome.Done(record.id, "Category added: $name (${record.id}, $type).")
    }

    fun categoryUsage(id: String): Int =
        l.transactions.count { it.categoryId.equals(id, true) } +
            l.transfers.count { it.feeCategoryId.equals(id, true) } +
            l.budget.count { it.categoryId.equals(id, true) }

    fun toggleCategoryActive(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val c = l.category(id) ?: return Outcome.Rejected("$id was not found.")
        if (c.isActive && c.id.equals(l.settings.transferFeeCategoryId, ignoreCase = true)) {
            return Outcome.Rejected("${c.name} is used for transfer fees and cannot be deactivated.\n" +
                "First choose another Category for transfer fees in Settings.")
        }
        if (Confirm.Deactivate !in confirmed) {
            return if (c.isActive) Outcome.Ask(Confirm.Deactivate, "Deactivate category",
                "Deactivate ${c.name}?\nIt disappears from the category lists and the budget; existing records keep it.")
            else Outcome.Ask(Confirm.Deactivate, "Activate category", "Activate ${c.name} again?")
        }
        commit { store.upsertCategory(c.copy(isActive = !c.isActive)) }
        return Outcome.Done(c.id, "${c.name} is now ${if (c.isActive) "inactive" else "active"}.")
    }

    fun deleteCategory(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val c = l.category(id) ?: return Outcome.Rejected("$id was not found.")
        if (c.id.equals(l.settings.transferFeeCategoryId, ignoreCase = true)) {
            return Outcome.Rejected("${c.name} is used for transfer fees and cannot be deleted.\n" +
                "First choose another Category for transfer fees in Settings.")
        }
        val used = categoryUsage(c.id)
        if (used > 0) {
            return Outcome.Rejected("${c.name} cannot be deleted: it is used in $used record(s) (transactions, transfer " +
                "fees or budgets, including voided ones).\nDeactivate it instead.")
        }
        if (Confirm.Delete !in confirmed) {
            return Outcome.Ask(Confirm.Delete, "Delete category", "Delete ${c.name} (${c.id}) permanently?\nIt has never been used.")
        }
        commit { store.deleteCategory(c.id) }
        return Outcome.Done(c.id, "${c.name} deleted.")
    }

    // ------------------------------------------------------------------
    // Backup
    // ------------------------------------------------------------------

    fun exportBackup(): String = Backup.encode(l)

    fun importBackup(json: String): Outcome {
        val data = runCatching { Backup.decode(json) }.getOrElse {
            return Outcome.Rejected("This file is not a PFCS backup.\nDetails: ${it.message}")
        }
        val problems = Backup.validate(data)
        if (problems.isNotEmpty()) return Outcome.Rejected("The backup was not restored:\n" + problems.joinToString("\n") { "- $it" })
        commit { store.replaceAll(data) }
        return Outcome.Done("BACKUP", "Backup restored: ${data.accounts.size} account(s), ${data.categories.size} categories, " +
            "${data.transactions.size} transaction(s), ${data.transfers.size} transfer(s), ${data.budget.size} budget record(s).")
    }

    /** Deletes every record and starts again with the PFCS 1.0 starting data. */
    fun resetAll(confirmed: Set<Confirm> = emptySet()): Outcome {
        if (Confirm.Delete !in confirmed) {
            return Outcome.Ask(Confirm.Delete, "Delete all data",
                "Delete all accounts, categories, transactions, transfers and budgets and start again " +
                    "with the starting data?\n\nThis cannot be undone. Save a backup first if you may need the data.")
        }
        val fresh = initial()
        commit { store.replaceAll(fresh) }
        return Outcome.Done("RESET", "All data deleted. The app starts again with the starting data.")
    }

    companion object {
        /** Next ID with a prefix and zero-padded number: TX-000001, ACC-004, CAT-EXP-020. */
        fun nextId(existing: List<String>, prefix: String, digits: Int): String {
            val max = existing.filter { it.startsWith(prefix, ignoreCase = true) }
                .maxOfOrNull { it.substring(prefix.length).takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 } ?: 0
            return prefix + (max + 1).toString().padStart(digits, '0')
        }
    }
}
