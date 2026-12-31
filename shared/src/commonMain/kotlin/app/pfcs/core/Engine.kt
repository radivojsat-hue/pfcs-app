package app.pfcs.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/** Form fields, used to point the person at the field that needs fixing. */
enum class Field {
    Type, Date, Amount, Account, ToAccount, Category, RelatedExpense, Fee,
    Name, AccountType, OpeningBalance, OpeningDate, SortOrder, Currency, FeeCategory, MonthStartDay,
}

/** Questions the person must answer with Yes before a save goes ahead. */
enum class Confirm { Duplicate, RefundCategory, Deactivate, Delete, Void, Restore, CopyBudget }

sealed interface Outcome {
    /** Saved. [warning] is set when a balance went below zero (the record is still kept). */
    data class Done(val id: String, private val text: String, private val warningText: String? = null) : Outcome {
        val message: String get() = stripRaw(text)
        val warning: String? get() = warningText?.let(::stripRaw)
    }

    /** Not saved; [field] is the form field to fix. */
    data class Rejected(private val text: String, val field: Field? = null) : Outcome {
        val message: String get() = stripRaw(text)
    }

    /** Needs a Yes first: call again with [confirm] added to the confirmed set. */
    data class Ask(val confirm: Confirm, private val titleText: String, private val text: String) : Outcome {
        val title: String get() = stripRaw(titleText)
        val message: String get() = stripRaw(text)
    }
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

data class RecurringInput(
    val type: EntryType?,
    val day: Int,
    val amount: Long?,
    val accountId: String?,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val fee: Long? = null,
    val payee: String = "",
    val description: String = "",
    val startDate: LocalDate,
    /** The occurrence on this date was already entered (the entry that created the repeat). */
    val doneOn: LocalDate? = null,
    val editId: String? = null,
)

data class GoalInput(
    val name: String,
    val target: Long?,
    val saved: Long? = null,
    val accountId: String? = null,
    val deadline: LocalDate? = null,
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
    fun upsertRecurring(r: Recurring)
    fun deleteRecurring(id: String)
    fun upsertGoal(g: Goal)
    fun deleteGoal(id: String)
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
    override fun upsertRecurring(r: Recurring) = edit { l -> l.copy(recurring = l.recurring.upsert(r) { it.id }) }
    override fun deleteRecurring(id: String) = edit { l -> l.copy(recurring = l.recurring.filterNot { it.id == id }) }
    override fun upsertGoal(g: Goal) = edit { l -> l.copy(goals = l.goals.upsert(g) { it.id }) }
    override fun deleteGoal(id: String) = edit { l -> l.copy(goals = l.goals.filterNot { it.id == id }) }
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
        val type = input.type ?: return Outcome.Rejected(L("Select a transaction type first.", "Prvo izaberi tip unosa."), Field.Type)
        val editId = input.editId?.trim()?.ifEmpty { null }
        if (editId != null) {
            val original = storedType(editId)
                ?: return Outcome.Rejected(L("$editId was not found any more. The form leaves edit mode.", "$editId više ne postoji. Obrazac izlazi iz izmjene."))
            if (original != type) {
                return Outcome.Rejected(
                    L("You are editing $editId (${original.label()}). The type cannot be changed to ${type.label()}.\n" +
                        "Set the type back, or Void it and enter a new transaction.",
                        "Mijenjaš $editId (${original.label()}). Tip se ne može promijeniti u ${type.label()}.\n" +
                        "Vrati prethodni tip, ili poništi zapis i unesi novi."), Field.Type,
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
        val article = if (catType == CategoryType.Income) L("an Income", "prihoda") else L("an Expense", "troška")
        val editing = editId?.let { l.transaction(it) }
        if (editId != null) {
            if (editing == null) return Outcome.Rejected(L("$editId was not found.", "$editId nije pronađen."))
            if (editing.isVoided) return Outcome.Rejected(L("$editId is voided. Restore it first if you want to change it.", "$editId je poništen. Prvo ga vrati ako želiš da ga mijenjaš."))
        }

        val date = input.date ?: return Outcome.Rejected(L("Enter a valid date, for example ${Fmt.date(LocalDate(2026, 3, 15))}.", "Unesi ispravan datum, na primjer ${Fmt.date(LocalDate(2026, 3, 15))}."), Field.Date)
        val amount = input.amount?.takeIf { it > 0 }
            ?: return Outcome.Rejected(L("Enter an amount greater than zero.", "Unesi iznos veći od nule."), Field.Amount)

        val acc = l.account(input.accountId) ?: return Outcome.Rejected(L("Select an account.", "Izaberi račun."), Field.Account)
        if (!acc.isActive) return Outcome.Rejected(L("Account '${raw(acc.name)}' is inactive. Select an active account.", "Račun '${raw(acc.name)}' nije aktivan. Izaberi aktivan račun."), Field.Account)
        if (date < acc.openingDate) {
            return Outcome.Rejected(
                L("The date cannot be earlier than the opening balance date of ${raw(acc.name)} (${Fmt.date(acc.openingDate)}).",
                    "Datum ne može biti prije datuma početnog stanja računa ${raw(acc.name)} (${Fmt.date(acc.openingDate)})."),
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
                ?: return Outcome.Rejected(L("The related expense $relatedId was not found.", "Povezani trošak $relatedId nije pronađen."), Field.RelatedExpense)
            if (rel.type != TxType.Expense || rel.isVoided) {
                return Outcome.Rejected(L("$relatedId is not an active Expense, so a refund cannot be linked to it.", "$relatedId nije aktivan trošak, pa se povrat ne može povezati s njim."), Field.RelatedExpense)
            }
            if (date < rel.date) {
                return Outcome.Rejected(
                    L("A refund cannot be dated before the expense it refunds ($relatedId, ${Fmt.date(rel.date)}).",
                        "Povrat ne može imati datum prije troška koji vraća ($relatedId, ${Fmt.date(rel.date)})."), Field.Date,
                )
            }
            leftToRefund = rel.amount - linkedRefundTotal(rel.id, excludeId = editId)
            if (amount > leftToRefund) {
                return Outcome.Rejected(
                    L("The refund (${Fmt.money(amount)}) is larger than what is left to refund for $relatedId " +
                        "(${Fmt.money(leftToRefund)}).",
                        "Povrat (${Fmt.money(amount)}) je veći od iznosa koji je ostao za povrat za $relatedId " +
                        "(${Fmt.money(leftToRefund)})."), Field.Amount,
                )
            }
            val chosen = input.categoryId?.ifEmpty { null }
            if (chosen != null && !chosen.equals(rel.categoryId, ignoreCase = true) && Confirm.RefundCategory !in confirmed) {
                val name = l.category(rel.categoryId)?.name ?: rel.categoryId
                return Outcome.Ask(
                    Confirm.RefundCategory, L("Refund category", "Kategorija povrata"),
                    L("A linked refund uses the category of the original expense: ${raw(name)}.\n\nUse ${raw(name)} for this refund?",
                        "Povezani povrat koristi kategoriju originalnog troška: ${raw(name)}.\n\nKoristiti ${raw(name)} za ovaj povrat?"),
                )
            }
            categoryId = rel.categoryId
        } else {
            val cat = l.category(input.categoryId) ?: return Outcome.Rejected(L("Select $article category.", "Izaberi kategoriju $article."), Field.Category)
            if (cat.type != catType) {
                return Outcome.Rejected(L("'${raw(cat.name)}' is not $article category. Select a category from the list.", "'${raw(cat.name)}' nije kategorija $article. Izaberi kategoriju sa liste."), Field.Category)
            }
            if (!cat.isActive) return Outcome.Rejected(L("Category '${raw(cat.name)}' is inactive. Select an active category.", "Kategorija '${raw(cat.name)}' nije aktivna. Izaberi aktivnu kategoriju."), Field.Category)
            categoryId = cat.id
        }

        // Transfer fees are recorded only as part of a Transfer, never as a separate Expense.
        if (type == TxType.Expense && categoryId.equals(l.settings.transferFeeCategoryId, ignoreCase = true)) {
            val name = l.category(categoryId)?.name ?: categoryId
            return Outcome.Rejected(
                L("'${raw(name)}' is used only for fees that are part of a Transfer.\n" +
                    "Record the fee together with the transfer, or choose another Expense category.",
                    "'${raw(name)}' se koristi samo za provizije koje su dio prenosa.\n" +
                    "Unesi proviziju zajedno sa prenosom, ili izaberi drugu kategoriju troška."), Field.Category,
            )
        }

        // An expense that already has refunds stays consistent with them.
        if (editing != null && type == TxType.Expense) {
            val refunded = linkedRefundTotal(editing.id)
            if (refunded > 0) {
                if (amount < refunded) {
                    return Outcome.Rejected(
                        L("${editing.id} already has refunds of ${Fmt.money(refunded)}. The amount cannot be lower than that.",
                            "${editing.id} već ima povrate od ${Fmt.money(refunded)}. Iznos ne može biti manji od toga."),
                        Field.Amount,
                    )
                }
                if (!categoryId.equals(editing.categoryId, ignoreCase = true)) {
                    return Outcome.Rejected(
                        L("${editing.id} has linked refunds, so its category cannot be changed (refunds use the same category).",
                            "${editing.id} ima povezane povrate, pa mu se kategorija ne može promijeniti (povrati koriste istu kategoriju)."),
                        Field.Category,
                    )
                }
                val firstRefund = activeRefunds(editing.id).minOfOrNull { it.date }
                if (firstRefund != null && date > firstRefund) {
                    return Outcome.Rejected(
                        L("The date cannot be after the first linked refund (${Fmt.date(firstRefund)}).",
                            "Datum ne može biti poslije prvog povezanog povrata (${Fmt.date(firstRefund)})."), Field.Date,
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
                    Confirm.Duplicate, L("Possible duplicate", "Mogući duplikat"),
                    L("An active $type with the same date, account, category, amount, payee and description already exists.\n\n" +
                        "Save another identical transaction?",
                        "Već postoji aktivan unos (${type.label()}) sa istim datumom, računom, kategorijom, iznosom, primaocem i opisom.\n\n" +
                        "Sačuvati još jedan isti unos?"),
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
        var msg = L("$type ${if (editing != null) "updated" else "saved"}.\n\n" +
            "ID: $id\nDate: ${Fmt.date(date)}\nAccount: ${raw(acc.name)}\nAmount: ${Fmt.money(amount)}$cur\n\n" +
            "New balance of ${raw(acc.name)}: ${Fmt.money(bal)}$cur",
            "${type.label()} ${if (editing != null) "izmijenjen" else "sačuvan"}.\n\n" +
            "ID: $id\nDatum: ${Fmt.date(date)}\nRačun: ${raw(acc.name)}\nIznos: ${Fmt.money(amount)}$cur\n\n" +
            "Novo stanje računa ${raw(acc.name)}: ${Fmt.money(bal)}$cur")
        if (relatedId != null) msg += L("\nLinked to ${record.relatedId}. Left to refund: ${Fmt.money(leftToRefund - amount)}$cur",
            "\nPovezano sa ${record.relatedId}. Ostalo za povrat: ${Fmt.money(leftToRefund - amount)}$cur")
        val warning = if (bal < 0) L("Warning: the balance of ${raw(acc.name)} is below zero.", "Upozorenje: stanje računa ${raw(acc.name)} je ispod nule.") else null
        return Outcome.Done(id, msg, warning)
    }

    private fun saveTransfer(input: EntryInput, editId: String?, confirmed: Set<Confirm>): Outcome {
        val editing = editId?.let { l.transfer(it) }
        if (editId != null) {
            if (editing == null) return Outcome.Rejected(L("$editId was not found.", "$editId nije pronađen."))
            if (editing.isVoided) return Outcome.Rejected(L("$editId is voided. Restore it first if you want to change it.", "$editId je poništen. Prvo ga vrati ako želiš da ga mijenjaš."))
        }
        val date = input.date ?: return Outcome.Rejected(L("Enter a valid date, for example ${Fmt.date(LocalDate(2026, 3, 15))}.", "Unesi ispravan datum, na primjer ${Fmt.date(LocalDate(2026, 3, 15))}."), Field.Date)
        val amount = input.amount?.takeIf { it > 0 }
            ?: return Outcome.Rejected(L("Enter the amount to transfer (greater than zero).", "Unesi iznos prenosa (veći od nule)."), Field.Amount)
        val fee = input.fee ?: 0
        if (fee < 0) return Outcome.Rejected(L("Enter the transfer fee as 0 or more, or leave it empty if there is no fee.", "Unesi proviziju kao 0 ili više, ili ostavi prazno ako je nema."), Field.Fee)

        if (input.accountId.isNullOrEmpty()) return Outcome.Rejected(L("Select the account the money leaves (From account).", "Izaberi račun sa kojeg novac odlazi (Sa računa)."), Field.Account)
        if (input.toAccountId.isNullOrEmpty()) return Outcome.Rejected(L("Select the account that receives the money (To account).", "Izaberi račun koji prima novac (Na račun)."), Field.ToAccount)
        if (input.accountId.equals(input.toAccountId, ignoreCase = true)) {
            return Outcome.Rejected(L("From account and To account must be different.", "Računi Sa i Na moraju biti različiti."), Field.ToAccount)
        }
        val from = checkAccountForDate(input.accountId, date, Field.Account).let { it.second ?: return it.first!! }
        val to = checkAccountForDate(input.toAccountId, date, Field.ToAccount).let { it.second ?: return it.first!! }

        var feeCategory: Category? = null
        if (fee > 0) {
            val chosen = input.categoryId?.ifEmpty { null }
            feeCategory = if (chosen == null) {
                l.category(l.settings.transferFeeCategoryId)
                    ?: return Outcome.Rejected(L("Select the fee category (an Expense category).", "Izaberi kategoriju provizije (kategoriju troška)."), Field.Category)
            } else {
                val c = l.category(chosen)
                if (c == null || c.type != CategoryType.Expense) {
                    return Outcome.Rejected(L("'${raw(c?.name ?: chosen)}' is not an Expense category. Select the fee category from the list.", "'${raw(c?.name ?: chosen)}' nije kategorija troška. Izaberi kategoriju provizije sa liste."), Field.Category)
                }
                if (!c.isActive) return Outcome.Rejected(L("Category '${raw(c.name)}' is inactive. Select an active category.", "Kategorija '${raw(c.name)}' nije aktivna. Izaberi aktivnu kategoriju."), Field.Category)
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
                    Confirm.Duplicate, L("Possible duplicate", "Mogući duplikat"),
                    L("An active transfer with the same date, accounts, amount, fee and description already exists.\n\n" +
                        "Save another identical transfer?",
                        "Već postoji aktivan prenos sa istim datumom, računima, iznosom, provizijom i opisom.\n\n" +
                        "Sačuvati još jedan isti prenos?"),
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
        var msg = L("Transfer ${if (editing != null) "updated" else "saved"}.\n\nID: $id\nDate: ${Fmt.date(date)}\n" +
            "From ${raw(from.name)} to ${raw(to.name)}: ${Fmt.money(amount)}$cur",
            "Prenos ${if (editing != null) "izmijenjen" else "sačuvan"}.\n\nID: $id\nDatum: ${Fmt.date(date)}\n" +
            "Sa ${raw(from.name)} na ${raw(to.name)}: ${Fmt.money(amount)}$cur")
        if (fee > 0) msg += L("\nFee: ", "\nProvizija: ") + "${Fmt.money(fee)}$cur (${feeCategory!!.name})"
        msg += L("\n\nNew balance of ${raw(from.name)}: ${Fmt.money(fromBal)}$cur\nNew balance of ${raw(to.name)}: ${Fmt.money(toBal)}$cur",
            "\n\nNovo stanje računa ${raw(from.name)}: ${Fmt.money(fromBal)}$cur\nNovo stanje računa ${raw(to.name)}: ${Fmt.money(toBal)}$cur")
        val warning = if (fromBal < 0) L("Warning: the balance of ${raw(from.name)} is below zero.", "Upozorenje: stanje računa ${raw(from.name)} je ispod nule.") else null
        return Outcome.Done(id, msg, warning)
    }

    /** Account must exist, be active and have an opening date on or before the date. */
    private fun checkAccountForDate(id: String?, date: LocalDate, field: Field): Pair<Outcome?, Account?> {
        val acc = l.account(id) ?: return Outcome.Rejected(L("Account '$id' was not found.", "Račun '$id' nije pronađen."), field) to null
        if (!acc.isActive) return Outcome.Rejected(L("Account '${raw(acc.name)}' is inactive. Select an active account.", "Račun '${raw(acc.name)}' nije aktivan. Izaberi aktivan račun."), field) to null
        if (date < acc.openingDate) {
            return Outcome.Rejected(
                L("The date cannot be earlier than the opening balance date of ${raw(acc.name)} (${Fmt.date(acc.openingDate)}).",
                    "Datum ne može biti prije datuma početnog stanja računa ${raw(acc.name)} (${Fmt.date(acc.openingDate)})."),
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
        if (tx == null && tr == null) return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        if (tx?.isVoided == true || tr?.isVoided == true) return Outcome.Rejected(L("$id is already voided.", "$id je već poništen."))
        if (tx != null && tx.type == TxType.Expense) {
            val refunds = activeRefunds(tx.id)
            if (refunds.isNotEmpty()) {
                return Outcome.Rejected(
                    L("${tx.id} has active refunds linked to it: ${refunds.joinToString(", ") { it.id }}.\nVoid those refunds first.",
                        "${tx.id} ima aktivne povezane povrate: ${refunds.joinToString(", ") { it.id }}.\nPrvo poništi te povrate."),
                )
            }
        }
        if (Confirm.Void !in confirmed) {
            return Outcome.Ask(
                Confirm.Void, L("Void $id", "Poništi $id"),
                L("Void this transaction?\n\n${summary(id)}\n\n" +
                    "It stays in the history as Voided and is no longer counted in balances and totals.",
                    "Poništiti ovaj unos?\n\n${summary(id)}\n\n" +
                    "Ostaje u istoriji kao poništen i više se ne računa u stanja i zbirove."),
            )
        }
        val stamp = now()
        commit {
            if (tx != null) store.upsertTransaction(tx.copy(isVoided = true, updatedAt = stamp))
            else store.upsertTransfer(tr!!.copy(isVoided = true, updatedAt = stamp))
        }
        return balanceOutcome(id, L("$id voided.", "$id poništen."))
    }

    fun restore(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val tx = l.transaction(id)
        val tr = l.transfer(id)
        if (tx == null && tr == null) return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        if (tx?.isVoided == false || tr?.isVoided == false) {
            return Outcome.Rejected(L("$id is active; there is nothing to restore.", "$id je aktivan; nema šta da se vrati."))
        }
        val problem: String? = if (tr != null) {
            inactiveAccountProblem(tr.fromAccountId) ?: inactiveAccountProblem(tr.toAccountId)
        } else {
            inactiveAccountProblem(tx!!.accountId) ?: run {
                val relId = tx.relatedId
                if (tx.type != TxType.Refund || relId == null) return@run null
                val rel = l.transaction(relId)
                when {
                    rel == null -> L("The related expense $relId no longer exists.", "Povezani trošak $relId više ne postoji.")
                    rel.isVoided -> L("The related expense $relId is voided. Restore it first.", "Povezani trošak $relId je poništen. Prvo njega vrati.")
                    else -> {
                        val left = rel.amount - linkedRefundTotal(rel.id)
                        if (tx.amount > left) L("Restoring would refund more than $relId allows (left: ${Fmt.money(left)}).", "Vraćanjem bi povrat bio veći nego što $relId dozvoljava (ostalo: ${Fmt.money(left)}).") else null
                    }
                }
            }
        }
        if (problem != null) return Outcome.Rejected(L("$id cannot be restored.\n$problem", "$id se ne može vratiti.\n$problem"))
        if (Confirm.Restore !in confirmed) {
            return Outcome.Ask(
                Confirm.Restore, L("Restore $id", "Vrati $id"),
                L("Restore this transaction?\n\n${summary(id)}\n\nIt will be counted in balances and totals again.",
                    "Vratiti ovaj unos?\n\n${summary(id)}\n\nPonovo će se računati u stanja i zbirove."),
            )
        }
        val stamp = now()
        commit {
            if (tx != null) store.upsertTransaction(tx.copy(isVoided = false, updatedAt = stamp))
            else store.upsertTransfer(tr!!.copy(isVoided = false, updatedAt = stamp))
        }
        return balanceOutcome(id, L("$id restored.", "$id vraćen."))
    }

    private fun inactiveAccountProblem(accountId: String): String? {
        val a = l.account(accountId) ?: return L("Account $accountId no longer exists.", "Račun $accountId više ne postoji.")
        return if (!a.isActive) L("Account ${raw(a.name)} is inactive. Activate it first.", "Račun ${raw(a.name)} nije aktivan. Prvo ga aktiviraj.") else null
    }

    private fun accountName(id: String) = l.account(id)?.name ?: id

    fun summary(id: String): String {
        l.transfer(id)?.let {
            return "${it.id}  |  ${EntryType.Transfer.label()}  |  ${Fmt.date(it.date)}  |  ${Fmt.money(it.amount)}  |  " +
                "${accountName(it.fromAccountId)} -> ${accountName(it.toAccountId)}"
        }
        val t = l.transaction(id) ?: return id
        return "${t.id}  |  ${t.type.label()}  |  ${Fmt.date(t.date)}  |  ${Fmt.money(t.amount)}  |  ${accountName(t.accountId)}"
    }

    private fun balanceOutcome(id: String, first: String): Outcome.Done {
        val ids = l.transfer(id)?.let { listOf(it.fromAccountId, it.toAccountId) } ?: listOf(l.transaction(id)!!.accountId)
        val lines = ids.joinToString("\n") { L("Balance of ", "Stanje računa ") + "${raw(accountName(it))}: ${Fmt.money(Reports.balance(l, it))}$cur" }
        val below = ids.filter { Reports.balance(l, it) < 0 }
        val warning = if (below.isEmpty()) null else L("Warning: the balance of ${below.joinToString(" and ") { raw(accountName(it)) }} is below zero.", "Upozorenje: stanje računa ${below.joinToString(" i ") { accountName(it) }} je ispod nule.")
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
        if (changes.isEmpty()) return Outcome.Rejected(L("There are no unsaved changes for $period.", "Nema nesačuvanih izmjena za $period."))
        val bad = changes.filter { (_, v) -> v != null && v < 0 }.keys
        if (bad.isNotEmpty()) {
            return Outcome.Rejected(L("Nothing was saved. These amounts are not valid (use 0 or more):\n", "Ništa nije sačuvano. Ovi iznosi nisu ispravni (koristi 0 ili više):\n") +
                bad.joinToString("\n") { "- " + (l.category(it)?.name ?: it) })
        }
        val unknown = changes.keys.filter { l.category(it) == null }
        if (unknown.isNotEmpty()) return Outcome.Rejected(L("Unknown categories: ", "Nepoznate kategorije: ") + "${unknown.joinToString()}.")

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
            L("Budget saved for $period.\n\nAdded: $added\nUpdated: $updated\nRemoved (Not budgeted): $removed",
                "Budžet sačuvan za $period.\n\nDodato: $added\nIzmijenjeno: $updated\nUklonjeno (nije planirano): $removed"),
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

    fun saveSettings(currency: String, feeCategoryId: String?, monthStartDay: Int = l.settings.monthStartDay): Outcome {
        val code = currency.trim().take(3).uppercase()
        if (code.length != 3 || !code.all { it in 'A'..'Z' }) return Outcome.Rejected(L("Choose the base currency from the list.", "Izaberi osnovnu valutu sa liste."), Field.Currency)
        val fee = l.category(feeCategoryId)
            ?: return Outcome.Rejected(L("Choose the category for transfer fees (an active Expense category).", "Izaberi kategoriju za provizije (aktivnu kategoriju troška)."), Field.FeeCategory)
        if (fee.type != CategoryType.Expense) return Outcome.Rejected(L("'${raw(fee.name)}' is not an Expense category.", "'${raw(fee.name)}' nije kategorija troška."), Field.FeeCategory)
        if (!fee.isActive) return Outcome.Rejected(L("'${raw(fee.name)}' is inactive. Choose an active Expense category.", "'${raw(fee.name)}' nije aktivna. Izaberi aktivnu kategoriju troška."), Field.FeeCategory)
        if (monthStartDay !in 1..28) return Outcome.Rejected(L("Choose a day from 1 to 28 for the start of the month.", "Izaberi dan od 1 do 28 za početak mjeseca."), Field.MonthStartDay)

        val old = l.settings
        var newCode = code
        var lockNote: String? = null
        val changes = mutableListOf<String>()
        if (code != old.baseCurrency) {
            if (l.hasFinancialData) {
                lockNote = L("The base currency stays ${old.baseCurrency}: it is locked because transactions, transfers " +
                    "or budgets already exist and all amounts are in ${old.baseCurrency}.",
                    "Osnovna valuta ostaje ${old.baseCurrency}: zaključana je jer već postoje transakcije, prenosi " +
                    "ili budžeti, a svi iznosi su u ${old.baseCurrency}.")
                newCode = old.baseCurrency
            } else {
                changes += L("- Base currency: ", "- Osnovna valuta: ") + "${old.baseCurrency} -> $code"
            }
        }
        if (!fee.id.equals(old.transferFeeCategoryId, ignoreCase = true)) {
            changes += L("- Category for transfer fees: ", "- Kategorija za provizije: ") + "${l.category(old.transferFeeCategoryId)?.name ?: old.transferFeeCategoryId} -> ${raw(fee.name)}"
        }
        if (monthStartDay != old.monthStartDay) {
            changes += L("- Month starts on day: ", "- Mjesec počinje od dana: ") + "${old.monthStartDay} -> $monthStartDay"
        }
        if (changes.isEmpty()) {
            return if (lockNote != null) Outcome.Rejected(lockNote, Field.Currency) else Outcome.Rejected(L("No changes to save.", "Nema izmjena za čuvanje."))
        }
        commit { store.saveSettings(old.copy(baseCurrency = newCode, transferFeeCategoryId = fee.id, monthStartDay = monthStartDay)) }
        return Outcome.Done("SETTINGS", L("Settings saved.\n", "Postavke sačuvane.\n") + changes.joinToString("\n"), lockNote)
    }

    // ------------------------------------------------------------------
    // Accounts
    // ------------------------------------------------------------------

    fun saveAccount(input: AccountInput): Outcome {
        val name = input.name.trim()
        val type = input.type.trim()
        if (name.isEmpty()) return Outcome.Rejected(L("Enter the account name.", "Unesi naziv računa."), Field.Name)
        if (type.isEmpty()) return Outcome.Rejected(L("Choose the account type.", "Izaberi vrstu računa."), Field.AccountType)
        val opening = input.openingBalance ?: 0
        if (opening < 0) return Outcome.Rejected(L("Enter the opening balance as 0 or more.", "Unesi početno stanje kao 0 ili više."), Field.OpeningBalance)
        val obDate = input.openingDate
            ?: return Outcome.Rejected(L("Enter the opening balance date, for example ${Fmt.date(LocalDate(2026, 1, 1))}.", "Unesi datum početnog stanja, na primjer ${Fmt.date(LocalDate(2026, 1, 1))}."), Field.OpeningDate)
        val editId = input.editId?.ifEmpty { null }
        val dup = l.accounts.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (dup != null && !dup.id.equals(editId, ignoreCase = true)) {
            return Outcome.Rejected(L("An account named '${raw(name)}' already exists (also among inactive accounts).", "Račun sa nazivom '${raw(name)}' već postoji (i među neaktivnim računima)."), Field.Name)
        }
        val stamp = now()
        val record: Account
        if (editId != null) {
            val old = l.account(editId) ?: return Outcome.Rejected(L("$editId was not found. Start again.", "$editId nije pronađen. Počni ponovo."))
            // The opening date may move later only up to the first active transaction or transfer.
            if (obDate > old.openingDate) {
                val first = earliestActivity(old.id)
                if (first != null && first < obDate) {
                    return Outcome.Rejected(
                        L("The opening date cannot be after ${Fmt.date(first)}, the date of the first transaction or " +
                            "transfer of this account.\nThe opening amount can still be changed.",
                            "Datum početnog stanja ne može biti poslije ${Fmt.date(first)}, datuma prve transakcije ili " +
                            "prenosa ovog računa.\nIznos početnog stanja se i dalje može promijeniti."), Field.OpeningDate,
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
        return Outcome.Done(record.id, L("Account ${if (editId != null) "updated" else "added"}: ${raw(name)} (${record.id}).",
            "Račun ${if (editId != null) "izmijenjen" else "dodat"}: ${raw(name)} (${record.id})."))
    }

    fun earliestActivity(accountId: String): LocalDate? {
        val a = l.transactions.filter { !it.isVoided && it.accountId == accountId }.map { it.date }
        val b = l.transfers.filter { !it.isVoided && (it.fromAccountId == accountId || it.toAccountId == accountId) }.map { it.date }
        return (a + b).minOrNull()
    }

    fun toggleAccountActive(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val a = l.account(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        if (Confirm.Deactivate !in confirmed) {
            return if (a.isActive) {
                val bal = Reports.balance(l, a.id)
                val extra = if (bal != 0L) L("\n\nIts current balance is ", "\n\nNjegovo trenutno stanje je ") + "${Fmt.money(bal)}$cur." else ""
                Outcome.Ask(Confirm.Deactivate, L("Deactivate account", "Deaktiviraj račun"),
                    L("Deactivate ${raw(a.name)}?\nIt disappears from the account lists for new entries; its history and balance stay.",
                        "Deaktivirati ${raw(a.name)}?\nNestaje sa liste računa za nove unose; istorija i stanje ostaju.") + extra)
            } else {
                Outcome.Ask(Confirm.Deactivate, L("Activate account", "Aktiviraj račun"), L("Activate ${raw(a.name)} again?", "Ponovo aktivirati ${raw(a.name)}?"))
            }
        }
        commit { store.upsertAccount(a.copy(isActive = !a.isActive, updatedAt = now())) }
        return Outcome.Done(a.id, L("${raw(a.name)} is now ${if (a.isActive) "inactive" else "active"}.", "${raw(a.name)} je sada ${if (a.isActive) "neaktivan" else "aktivan"}."))
    }

    fun deleteAccount(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val a = l.account(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        val used = l.transactions.count { it.accountId == a.id } +
            l.transfers.count { it.fromAccountId == a.id } + l.transfers.count { it.toAccountId == a.id }
        val planned = l.recurring.count { it.accountId == a.id || it.toAccountId == a.id } + l.goals.count { it.accountId == a.id }
        if (used == 0 && planned > 0) {
            return Outcome.Rejected(L("${raw(a.name)} cannot be deleted: a recurring entry or a savings goal uses it.\nChange or delete those first.",
                "${raw(a.name)} se ne može obrisati: koristi ga ponavljajući unos ili cilj štednje.\nPrvo njih izmijeni ili obriši."))
        }
        if (used > 0) {
            return Outcome.Rejected(L("${raw(a.name)} cannot be deleted: it is used in $used transaction(s) or transfer(s), " +
                "including voided ones.\nDeactivate it instead.",
                "${raw(a.name)} se ne može obrisati: koristi se u ${srCount(used, "zapisu", "zapisa", "zapisa")} (transakcije ili prenosi, " +
                "uključujući poništene).\nUmjesto toga ga deaktiviraj."))
        }
        if (Confirm.Delete !in confirmed) {
            return Outcome.Ask(Confirm.Delete, L("Delete account", "Obriši račun"),
                L("Delete ${raw(a.name)} (${a.id}) permanently?\nIt has never been used.", "Trajno obrisati ${raw(a.name)} (${a.id})?\nNikada nije korišten."))
        }
        commit { store.deleteAccount(a.id) }
        return Outcome.Done(a.id, L("${raw(a.name)} deleted.", "${raw(a.name)} obrisan."))
    }

    // ------------------------------------------------------------------
    // Categories
    // ------------------------------------------------------------------

    fun saveCategory(input: CategoryInput): Outcome {
        val name = input.name.trim()
        if (name.isEmpty()) return Outcome.Rejected(L("Enter the category name.", "Unesi naziv kategorije."), Field.Name)
        val type = input.type ?: return Outcome.Rejected(L("Choose the category type: Income or Expense.", "Izaberi tip kategorije: Prihod ili Trošak."), Field.Type)
        val editId = input.editId?.ifEmpty { null }
        if (input.sortOrder != null && input.sortOrder < 1) {
            return Outcome.Rejected(L("Enter the sort order as a whole number from 1 up, or leave it empty.", "Unesi redoslijed kao cijeli broj od 1 naviše, ili ostavi prazno."), Field.SortOrder)
        }
        val sort = input.sortOrder ?: ((l.categories.filter { it.type == type && !it.id.equals(editId, true) }
            .maxOfOrNull { it.sortOrder } ?: 0) + 1)
        val dup = l.categories.firstOrNull { it.type == type && it.name.equals(name, ignoreCase = true) }
        if (dup != null && !dup.id.equals(editId, ignoreCase = true)) {
            return Outcome.Rejected(L("An $type category named '${raw(name)}' already exists (also among inactive ones).", "Kategorija (${type.label()}) sa nazivom '${raw(name)}' već postoji (i među neaktivnim)."), Field.Name)
        }
        val prefix = if (type == CategoryType.Income) "CAT-INC-" else "CAT-EXP-"
        if (editId != null) {
            val old = l.category(editId) ?: return Outcome.Rejected(L("$editId was not found. Start again.", "$editId nije pronađen. Počni ponovo."))
            if (old.type != type) {
                if (categoryUsage(old.id) > 0) {
                    return Outcome.Rejected(L("The type of a category that is already used cannot change (${old.type}).", "Tip kategorije koja se već koristi ne može se promijeniti (${old.type.label()})."), Field.Type)
                }
                if (old.id.equals(l.settings.transferFeeCategoryId, ignoreCase = true)) {
                    return Outcome.Rejected(L("This category is used for transfer fees; it must stay an Expense category.", "Ova kategorija se koristi za provizije; mora ostati kategorija troška."), Field.Type)
                }
                // An unused category that changes type also gets an ID with the matching prefix.
                val newId = nextId(l.categories.map { it.id }, prefix, 3)
                val record = old.copy(id = newId, name = name, type = type, group = input.group.trim(), sortOrder = sort)
                commit { store.deleteCategory(old.id); store.upsertCategory(record) }
                return Outcome.Done(newId, L("Category updated: ", "Kategorija izmijenjena: ") + "${raw(name)} ($newId, ${type.label()}).")
            }
            val record = old.copy(name = name, group = input.group.trim(), sortOrder = sort)
            commit { store.upsertCategory(record) }
            return Outcome.Done(record.id, L("Category updated: ", "Kategorija izmijenjena: ") + "${raw(name)} (${record.id}, ${type.label()}).")
        }
        val record = Category(nextId(l.categories.map { it.id }, prefix, 3), name, type, input.group.trim(), sort, true, now())
        commit { store.upsertCategory(record) }
        return Outcome.Done(record.id, L("Category added: ", "Kategorija dodata: ") + "${raw(name)} (${record.id}, ${type.label()}).")
    }

    fun categoryUsage(id: String): Int =
        l.transactions.count { it.categoryId.equals(id, true) } +
            l.transfers.count { it.feeCategoryId.equals(id, true) } +
            l.budget.count { it.categoryId.equals(id, true) } +
            l.recurring.count { it.categoryId.equals(id, true) }

    fun toggleCategoryActive(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val c = l.category(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        if (c.isActive && c.id.equals(l.settings.transferFeeCategoryId, ignoreCase = true)) {
            return Outcome.Rejected(L("${raw(c.name)} is used for transfer fees and cannot be deactivated.\n" +
                "First choose another Category for transfer fees in Settings.",
                "${raw(c.name)} se koristi za provizije i ne može se deaktivirati.\n" +
                "Prvo izaberi drugu kategoriju za provizije u Postavkama."))
        }
        if (Confirm.Deactivate !in confirmed) {
            return if (c.isActive) Outcome.Ask(Confirm.Deactivate, L("Deactivate category", "Deaktiviraj kategoriju"),
                L("Deactivate ${raw(c.name)}?\nIt disappears from the category lists and the budget; existing records keep it.",
                    "Deaktivirati ${raw(c.name)}?\nNestaje sa liste kategorija i iz budžeta; postojeći zapisi je zadržavaju."))
            else Outcome.Ask(Confirm.Deactivate, L("Activate category", "Aktiviraj kategoriju"), L("Activate ${raw(c.name)} again?", "Ponovo aktivirati ${raw(c.name)}?"))
        }
        commit { store.upsertCategory(c.copy(isActive = !c.isActive)) }
        return Outcome.Done(c.id, L("${raw(c.name)} is now ${if (c.isActive) "inactive" else "active"}.", "${raw(c.name)} je sada ${if (c.isActive) "neaktivna" else "aktivna"}."))
    }

    fun deleteCategory(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val c = l.category(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        if (c.id.equals(l.settings.transferFeeCategoryId, ignoreCase = true)) {
            return Outcome.Rejected(L("${raw(c.name)} is used for transfer fees and cannot be deleted.\n" +
                "First choose another Category for transfer fees in Settings.",
                "${raw(c.name)} se koristi za provizije i ne može se obrisati.\n" +
                "Prvo izaberi drugu kategoriju za provizije u Postavkama."))
        }
        val used = categoryUsage(c.id)
        if (used > 0) {
            return Outcome.Rejected(L("${raw(c.name)} cannot be deleted: it is used in $used record(s) (transactions, transfer " +
                "fees, budgets or recurring entries, including voided ones).\nDeactivate it instead.",
                "${raw(c.name)} se ne može obrisati: koristi se u ${srCount(used, "zapisu", "zapisa", "zapisa")} (transakcije, provizije, " +
                "budžeti ili ponavljajući unosi, uključujući poništene).\nUmjesto toga je deaktiviraj."))
        }
        if (Confirm.Delete !in confirmed) {
            return Outcome.Ask(Confirm.Delete, L("Delete category", "Obriši kategoriju"),
                L("Delete ${raw(c.name)} (${c.id}) permanently?\nIt has never been used.", "Trajno obrisati ${raw(c.name)} (${c.id})?\nNikada nije korištena."))
        }
        commit { store.deleteCategory(c.id) }
        return Outcome.Done(c.id, L("${raw(c.name)} deleted.", "${raw(c.name)} obrisana."))
    }

    // ------------------------------------------------------------------
    // Recurring entries (app only)
    // ------------------------------------------------------------------

    /** The next occurrence of [r] that was neither entered nor skipped. */
    fun nextOccurrence(r: Recurring): LocalDate {
        var ym = YearMonth.of(r.lastDone ?: r.startDate)
        while (true) {
            val d = ym.day(r.day)
            if (d >= r.startDate && (r.lastDone == null || d > r.lastDone)) return d
            ym = ym.next()
        }
    }

    /** Active recurring entries whose next occurrence is today or earlier, oldest first. */
    fun dueRecurring(today: LocalDate): List<Pair<Recurring, LocalDate>> =
        l.recurring.filter { it.isActive }.map { it to nextOccurrence(it) }.filter { it.second <= today }
            .sortedWith(compareBy<Pair<Recurring, LocalDate>> { it.second }.thenBy { it.first.id })

    /** What the entry form or a quick save uses for one occurrence. */
    fun recurringInput(r: Recurring, date: LocalDate) = EntryInput(
        type = r.type, date = date, amount = r.amount, accountId = r.accountId, toAccountId = r.toAccountId,
        categoryId = r.categoryId, fee = r.fee, payee = r.payee, description = r.description,
    )

    /** Short name of a recurring entry: payee, description or category. */
    fun recurringTitle(r: Recurring): String = r.payee.ifBlank { r.description }.ifBlank {
        if (r.type == EntryType.Transfer) "${accountName(r.accountId)} → ${accountName(r.toAccountId ?: "")}"
        else l.category(r.categoryId)?.name ?: r.type.label()
    }

    /** Saves the occurrence as an entry, as it is, and marks it done. */
    fun enterRecurring(id: String, date: LocalDate, confirmed: Set<Confirm> = emptySet()): Outcome {
        val r = l.recurring(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        val result = saveEntry(recurringInput(r, date), confirmed)
        if (result is Outcome.Done) markRecurringDone(r.id, date)
        return result
    }

    /** The occurrence was entered through the form (maybe with another amount). */
    fun markRecurringDone(id: String, date: LocalDate) {
        val r = l.recurring(id) ?: return
        if (r.lastDone != null && r.lastDone >= date) return
        commit { store.upsertRecurring(r.copy(lastDone = date, updatedAt = now())) }
    }

    fun skipRecurring(id: String, date: LocalDate): Outcome {
        val r = l.recurring(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        markRecurringDone(r.id, date)
        return Outcome.Done(r.id, L("Skipped this time: ", "Preskočeno ovaj put: ") + raw(recurringTitle(r)) + " (${Fmt.date(date)}).")
    }

    /**
     * Adds or changes a recurring entry. The same checks as a normal entry apply to its accounts and categories.
     * A new one starts at [RecurringInput.startDate]; with [RecurringInput.doneOn] that day's occurrence counts as entered.
     */
    fun saveRecurring(input: RecurringInput): Outcome {
        val type = input.type?.takeIf { it != EntryType.Refund }
            ?: return Outcome.Rejected(L("Choose Income, Expense or Transfer.", "Izaberi prihod, trošak ili prenos."), Field.Type)
        if (input.day !in 1..31) return Outcome.Rejected(L("Enter the day of the month, from 1 to 31.", "Unesi dan u mjesecu, od 1 do 31."), Field.Date)
        val amount = input.amount?.takeIf { it > 0 }
            ?: return Outcome.Rejected(L("Enter the amount (greater than zero).", "Unesi iznos (veći od nule)."), Field.Amount)
        val fee = input.fee ?: 0
        if (fee < 0) return Outcome.Rejected(L("Enter the transfer fee as 0 or more, or leave it empty if there is no fee.", "Unesi proviziju kao 0 ili više, ili ostavi prazno ako je nema."), Field.Fee)
        val account = l.account(input.accountId)?.takeIf { it.isActive }
            ?: return Outcome.Rejected(L("Select an active account.", "Izaberi aktivan račun."), Field.Account)
        var to: Account? = null
        var category: String? = input.categoryId?.ifEmpty { null }
        if (type == EntryType.Transfer) {
            to = l.account(input.toAccountId)?.takeIf { it.isActive }
                ?: return Outcome.Rejected(L("Select the account that receives the money (To account).", "Izaberi račun koji prima novac (Na račun)."), Field.ToAccount)
            if (to.id == account.id) return Outcome.Rejected(L("From account and To account must be different.", "Računi Sa i Na moraju biti različiti."), Field.ToAccount)
            if (fee == 0L) category = null
            if (category != null && l.category(category)?.type != CategoryType.Expense) category = null
        } else {
            val want = if (type == EntryType.Income) CategoryType.Income else CategoryType.Expense
            val c = l.category(category)?.takeIf { it.isActive && it.type == want }
                ?: return Outcome.Rejected(if (want == CategoryType.Income) L("Select an Income category.", "Izaberi kategoriju prihoda.")
                    else L("Select an Expense category.", "Izaberi kategoriju troška."), Field.Category)
            category = c.id
        }
        val editId = input.editId?.ifEmpty { null }
        val old = editId?.let { l.recurring(it) ?: return Outcome.Rejected(L("$it was not found.", "$it nije pronađen.")) }
        val record = Recurring(
            id = old?.id ?: nextId(l.recurring.map { it.id }, "RC-", 3),
            type = old?.type ?: type, day = input.day, amount = amount, accountId = account.id, toAccountId = to?.id,
            categoryId = category, fee = if (type == EntryType.Transfer) fee else 0,
            payee = input.payee.trim(), description = input.description.trim(),
            startDate = old?.startDate ?: input.startDate, lastDone = old?.lastDone ?: input.doneOn,
            isActive = old?.isActive ?: true, createdAt = old?.createdAt ?: now(), updatedAt = now(),
        )
        commit { store.upsertRecurring(record) }
        val next = Fmt.date(nextOccurrence(record))
        return Outcome.Done(record.id, if (old == null) L("Repeats every month. Next: $next.", "Ponavlja se svaki mjesec. Sljedeći put: $next.")
            else L("Recurring entry updated. Next: $next.", "Ponavljajući unos izmijenjen. Sljedeći put: $next."))
    }

    /** Pauses or resumes; resuming does not bring back the months that passed in between. */
    fun toggleRecurring(id: String, today: LocalDate): Outcome {
        val r = l.recurring(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        val resumed = r.copy(isActive = true, startDate = maxOf(r.startDate, today), updatedAt = now())
        commit { store.upsertRecurring(if (r.isActive) r.copy(isActive = false, updatedAt = now()) else resumed) }
        return Outcome.Done(r.id, if (r.isActive) L("Paused: ", "Pauzirano: ") + raw(recurringTitle(r)) + "."
            else L("Resumed. Next: ", "Ponovo aktivno. Sljedeći put: ") + Fmt.date(nextOccurrence(resumed)) + ".")
    }

    fun deleteRecurring(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val r = l.recurring(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        if (Confirm.Delete !in confirmed) {
            return Outcome.Ask(Confirm.Delete, L("Delete recurring entry", "Obriši ponavljajući unos"),
                L("Stop repeating ${raw(recurringTitle(r))}?\nEntries that were already saved stay.", "Prestati sa ponavljanjem: ${raw(recurringTitle(r))}?\nVeć sačuvani unosi ostaju."))
        }
        commit { store.deleteRecurring(r.id) }
        return Outcome.Done(r.id, L("Recurring entry deleted.", "Ponavljajući unos obrisan."))
    }

    // ------------------------------------------------------------------
    // Savings goals (app only)
    // ------------------------------------------------------------------

    fun saveGoal(input: GoalInput): Outcome {
        val name = input.name.trim()
        if (name.isEmpty()) return Outcome.Rejected(L("Enter a name for the goal, for example Holiday.", "Unesi naziv cilja, npr. More."), Field.Name)
        val target = input.target?.takeIf { it > 0 }
            ?: return Outcome.Rejected(L("Enter the target amount (greater than zero).", "Unesi ciljani iznos (veći od nule)."), Field.Amount)
        val saved = input.saved ?: 0
        if (saved < 0) return Outcome.Rejected(L("The saved amount cannot be below zero.", "Skupljeni iznos ne može biti ispod nule."), Field.OpeningBalance)
        val accountId = input.accountId?.ifEmpty { null }
        if (accountId != null && l.account(accountId) == null) return Outcome.Rejected(L("$accountId was not found.", "$accountId nije pronađen."), Field.Account)
        val editId = input.editId?.ifEmpty { null }
        val old = editId?.let { l.goal(it) ?: return Outcome.Rejected(L("$it was not found.", "$it nije pronađen.")) }
        val record = Goal(old?.id ?: nextId(l.goals.map { it.id }, "GL-", 3), name, target, if (accountId == null) saved else 0,
            accountId, input.deadline, old?.createdAt ?: now(), now())
        commit { store.upsertGoal(record) }
        return Outcome.Done(record.id, if (old == null) L("Goal added: ", "Cilj dodat: ") + raw(name) + "." else L("Goal updated: ", "Cilj izmijenjen: ") + raw(name) + ".")
    }

    /** Puts money aside for a goal (or takes it back with a negative amount). Only for goals without an account. */
    fun addToGoal(id: String, amount: Long?): Outcome {
        val g = l.goal(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        if (g.accountId != null) return Outcome.Rejected(L("This goal follows the balance of ${raw(accountName(g.accountId))}.", "Ovaj cilj prati stanje računa ${raw(accountName(g.accountId))}."))
        val a = amount?.takeIf { it != 0L } ?: return Outcome.Rejected(L("Enter the amount.", "Unesi iznos."), Field.Amount)
        if (g.saved + a < 0) return Outcome.Rejected(L("You can take back at most ${Fmt.money(g.saved)}$cur.", "Možeš uzeti najviše ${Fmt.money(g.saved)}$cur."), Field.Amount)
        val next = g.copy(saved = g.saved + a, updatedAt = now())
        commit { store.upsertGoal(next) }
        val done = next.saved >= next.target && g.saved < g.target
        return Outcome.Done(g.id, if (done) L("Goal reached: ${raw(g.name)}! Well done.", "Cilj ostvaren: ${raw(g.name)}! Bravo.")
            else L("${raw(g.name)}: ${Fmt.money(next.saved)} of ${Fmt.money(next.target)}$cur.", "${raw(g.name)}: ${Fmt.money(next.saved)} od ${Fmt.money(next.target)}$cur."))
    }

    fun deleteGoal(id: String, confirmed: Set<Confirm> = emptySet()): Outcome {
        val g = l.goal(id) ?: return Outcome.Rejected(L("$id was not found.", "$id nije pronađen."))
        if (Confirm.Delete !in confirmed) {
            return Outcome.Ask(Confirm.Delete, L("Delete goal", "Obriši cilj"),
                L("Delete the goal ${raw(g.name)}?\nYour accounts and entries do not change.", "Obrisati cilj ${raw(g.name)}?\nRačuni i unosi se ne mijenjaju."))
        }
        commit { store.deleteGoal(g.id) }
        return Outcome.Done(g.id, L("Goal deleted.", "Cilj obrisan."))
    }

    // ------------------------------------------------------------------
    // Backup
    // ------------------------------------------------------------------

    /** Shows the starting accounts and categories in the app's language; renamed ones stay as they are. */
    fun localizeDefaults(lang: Lang = I18n.lang) {
        val next = Defaults.localize(l, lang)
        val accounts = next.accounts.filter { a -> l.account(a.id) != a }
        val cats = next.categories.filter { c -> l.categories.firstOrNull { it.id == c.id } != c }
        if (accounts.isEmpty() && cats.isEmpty()) return
        commit {
            accounts.forEach { store.upsertAccount(it) }
            cats.forEach { store.upsertCategory(it) }
        }
    }

    fun exportBackup(): String = Backup.encode(l)

    fun importBackup(json: String): Outcome {
        val data = runCatching { Backup.decode(json) }.getOrElse {
            return Outcome.Rejected(L("This file is not a Sojka backup.\nDetails: ", "Ovaj fajl nije Sojka rezervna kopija.\nDetalji: ") + it.message)
        }
        val problems = Backup.validate(data)
        if (problems.isNotEmpty()) return Outcome.Rejected(L("The backup was not restored:\n", "Rezervna kopija nije vraćena:\n") + problems.joinToString("\n") { "- $it" })
        // Starting names come back in the app's current language, as if it had been switched (names typed by hand stay).
        commit { store.replaceAll(Defaults.localize(data, I18n.lang)) }
        return Outcome.Done("BACKUP", L("Backup restored: ${data.accounts.size} account(s), ${data.categories.size} categories, " +
            "${data.transactions.size} transaction(s), ${data.transfers.size} transfer(s), ${data.budget.size} budget record(s).",
            "Rezervna kopija vraćena: računi ${data.accounts.size}, kategorije ${data.categories.size}, " +
            "transakcije ${data.transactions.size}, prenosi ${data.transfers.size}, stavke budžeta ${data.budget.size}."))
    }

    /** Deletes every record and starts again with the PFCS 1.0 starting data. */
    fun resetAll(confirmed: Set<Confirm> = emptySet()): Outcome {
        if (Confirm.Delete !in confirmed) {
            return Outcome.Ask(Confirm.Delete, L("Delete all data", "Obriši sve podatke"),
                L("Delete all accounts, categories, transactions, transfers and budgets and start again " +
                    "with the starting data?\n\nThis cannot be undone. Save a backup first if you may need the data.",
                    "Obrisati sve račune, kategorije, transakcije, prenose i budžete i početi ispočetka " +
                    "sa početnim podacima?\n\nOvo se ne može poništiti. Prvo sačuvaj rezervnu kopiju ako bi ti podaci mogli trebati."))
        }
        val fresh = initial()
        commit { store.replaceAll(fresh) }
        return Outcome.Done("RESET", L("All data deleted. The app starts again with the starting data.", "Svi podaci obrisani. Aplikacija počinje ispočetka sa početnim podacima."))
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
