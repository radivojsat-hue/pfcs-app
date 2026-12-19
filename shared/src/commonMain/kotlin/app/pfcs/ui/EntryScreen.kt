package app.pfcs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pfcs.core.L
import app.pfcs.core.label
import app.pfcs.core.CategoryType
import app.pfcs.core.EntryInput
import app.pfcs.core.EntryType
import app.pfcs.core.Fmt
import app.pfcs.core.Ledger
import app.pfcs.core.Parse
import app.pfcs.core.Pfcs
import app.pfcs.core.Prefs
import app.pfcs.core.Reports
import app.pfcs.core.RecurringInput
import kotlinx.datetime.LocalDate

/** The TRANSACTIONS entry form: type tiles, then the fields that type needs. */
@Composable
fun EntryScreen(
    pfcs: Pfcs, ledger: Ledger, runner: Runner, editId: String?, onClose: () -> Unit, modifier: Modifier = Modifier,
    prefs: Prefs = Prefs(),
    copyFrom: String? = null,
    /** A due recurring entry (ID and date) opened to change it before it is entered. */
    fromRecurring: Pair<String, LocalDate>? = null,
) {
    // A copy starts from another record's values, dated today, and saves as a new record.
    val src = editId ?: copyFrom
    val tx = ledger.transaction(src)
    val tr = ledger.transfer(src)
    val rec = fromRecurring?.let { ledger.recurring(it.first) }
    val cur = ledger.settings.baseCurrency

    var type by rememberSaveable { mutableStateOf(rec?.type ?: tx?.let { EntryType.valueOf(it.type.name) } ?: if (tr != null) EntryType.Transfer else prefs.defaultEntryType) }
    var date by rememberSaveable { mutableStateOf((fromRecurring?.second ?: if (copyFrom != null) today() else tx?.date ?: tr?.date ?: today()).text()) }
    var amount by rememberSaveable { mutableStateOf((rec?.amount ?: tx?.amount ?: tr?.amount)?.let { Fmt.amountInput(it) } ?: "") }
    var account by rememberSaveable {
        mutableStateOf(
            rec?.accountId ?: tx?.accountId ?: tr?.fromAccountId
                ?: ledger.account(prefs.defaultAccountId)?.takeIf { it.isActive }?.id
                ?: ledger.accounts.firstOrNull { it.isActive }?.id,
        )
    }
    var toAccount by rememberSaveable { mutableStateOf(rec?.toAccountId ?: tr?.toAccountId) }
    var category by rememberSaveable { mutableStateOf(rec?.categoryId ?: tx?.categoryId ?: tr?.feeCategoryId) }
    var related by rememberSaveable { mutableStateOf(tx?.relatedId) }
    var fee by rememberSaveable { mutableStateOf((rec?.fee ?: tr?.fee)?.takeIf { it > 0 }?.let { Fmt.amountInput(it) } ?: "") }
    var payee by rememberSaveable { mutableStateOf(rec?.payee ?: tx?.payee ?: tr?.payee ?: "") }
    var descr by rememberSaveable { mutableStateOf(rec?.description ?: tx?.description ?: tr?.description ?: "") }
    var repeat by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf(tx?.notes ?: tr?.notes ?: "") }

    // Accounts: active ones, plus the one already on the record being edited.
    val accounts = ledger.accounts.filter { it.isActive || it.id == account || it.id == toAccount }
        .map { Choice(it.id, it.name + if (it.isActive) "" else L(" (inactive)", " (neaktivan)")) }
    val feeId = ledger.settings.transferFeeCategoryId
    val catType = if (type == EntryType.Income) CategoryType.Income else CategoryType.Expense
    val categories = Reports.sortedCategories(ledger).filter {
        it.type == catType && (it.isActive || it.id == category) &&
            (type == EntryType.Transfer || type == EntryType.Refund || it.id != feeId || it.id == category)
    }.map { Choice(it.id, it.name) }
    val refundable = pfcs.refundableExpenses(editId).map { (e, left) ->
        Choice(e.id, "${e.id} · ${e.date.text()} · ${ledger.category(e.categoryId)?.name ?: ""} · " + L("left ", "preostalo ") + Fmt.money(left))
    }

    ScreenColumn(modifier) {
        if (editId == null && rec == null) TipCard("entry", L(
            "Choose the type at the top: income, expense, refund or transfer. An (i) next to a field explains it.",
            "Izaberi tip na vrhu: prihod, trošak, povrat ili prenos. Ikonica (i) pored polja objašnjava to polje."))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            EntryType.entries.forEachIndexed { i, t ->
                SegmentedButton(
                    selected = type == t,
                    onClick = {
                        if (type != t) { type = t; category = null; related = null }
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, EntryType.entries.size),
                    enabled = editId == null || type == t,
                    colors = SegmentedButtonDefaults.colors(activeContainerColor = typeColor(t).copy(alpha = 0.18f), activeContentColor = typeColor(t)),
                ) { Text(t.label(), maxLines = 1) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateField(L("Date", "Datum"), date, { date = it }, Modifier.weight(1f))
            AmountField(L("Amount", "Iznos") + " ($cur)", amount, { amount = it }, Modifier.weight(1f))
        }

        if (type == EntryType.Transfer) {
            Picker(L("From account", "Sa računa"), accounts, account, { account = it })
            Picker(L("To account", "Na račun"), accounts, toAccount, { toAccount = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AmountField(L("Fee (optional)", "Provizija (opciono)"), fee, { fee = it }, Modifier.weight(1f))
                InfoTip(L("Transfer fee", "Provizija za prenos"), Help.FEE)
                if (Parse.amount(fee)?.let { it > 0 } == true) {
                    Picker(L("Fee category", "Kategorija provizije"), categories, category, { category = it }, Modifier.weight(1f),
                        emptyLabel = L("Default: ", "Podrazumijevano: ") + ledger.category(feeId)?.name)
                }
            }
        } else {
            Picker(L("Account", "Račun"), accounts, account, { account = it })
            if (type == EntryType.Refund) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Picker(L("Refund of expense (optional)", "Povrat troška (opciono)"), refundable, related, { related = it }, Modifier.weight(1f), emptyLabel = L("No link", "Bez veze"))
                    InfoTip(L("Linked refund", "Povezani povrat"), Help.REFUND)
                }
            }
            if (type != EntryType.Refund || related == null) {
                Picker(if (type == EntryType.Income) L("Income category", "Kategorija prihoda") else L("Expense category", "Kategorija troška"), categories, category, { category = it })
            } else {
                Text(L("A linked refund uses the category of the original expense.", "Povezani povrat koristi kategoriju originalnog troška."), style = MaterialTheme.typography.bodySmall)
            }
        }

        val hints = remember(ledger, type) { Reports.payeeHints(ledger, if (type == EntryType.Refund) EntryType.Expense else type) }
        PayeeField(payee, { payee = it }, hints, { h ->
            payee = h.name
            // The category used last time for this payee, if it fits this entry.
            if (type != EntryType.Transfer && (type != EntryType.Refund || related == null) && categories.any { it.id == h.categoryId }) category = h.categoryId
        })
        OutlinedTextField(descr, { descr = it }, label = { Text(L("Description", "Opis")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(notes, { notes = it }, label = { Text(L("Notes", "Napomena")) }, modifier = Modifier.fillMaxWidth())

        if (editId == null && rec == null && type != EntryType.Refund) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(L("Repeat every month", "Ponavljaj svaki mjesec"), fontWeight = FontWeight.SemiBold)
                    val d = Parse.date(date)?.dayOfMonth
                    Text(if (d == null) L("Sojka offers it again every month.", "Sojka će ga nuditi svaki mjesec.")
                        else L("Sojka offers it again on day $d of each month.", "Sojka će ga nuditi svakog $d. u mjesecu."),
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(repeat, { repeat = it })
            }
        } else if (rec != null) {
            Text(L("Recurring entry: ", "Ponavljajući unos: ") + pfcs.recurringTitle(rec) + ". " +
                L("Saving enters this month's occurrence.", "Čuvanjem se unosi za ovaj mjesec."), style = MaterialTheme.typography.bodySmall)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f).height(52.dp)) { Text(L("Cancel", "Otkaži")) }
            Button(
                onClick = {
                    val input = EntryInput(
                        type = type, date = Parse.date(date), amount = Parse.amount(amount), accountId = account,
                        toAccountId = toAccount, categoryId = category, relatedExpenseId = related,
                        fee = if (fee.isBlank()) 0 else Parse.amount(fee) ?: -1,
                        payee = payee, description = descr, notes = notes, editId = editId,
                    )
                    runner.run({ pfcs.saveEntry(input, it) }) {
                        val d = input.date
                        if (fromRecurring != null) pfcs.markRecurringDone(fromRecurring.first, fromRecurring.second)
                        if (repeat && d != null && editId == null && rec == null && type != EntryType.Refund) {
                            runner.run({
                                pfcs.saveRecurring(RecurringInput(type, d.dayOfMonth, input.amount, account, toAccount, category, input.fee,
                                    payee, descr, startDate = d, doneOn = d))
                            })
                        }
                        onClose()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = typeColor(type)),
                modifier = Modifier.weight(2f).height(52.dp),
            ) { Text(if (editId != null) L("Update ${type.label()}", "Izmijeni ${type.label().lowercase()}") else L("Save ${type.label()}", "Sačuvaj ${type.label().lowercase()}"), fontWeight = FontWeight.SemiBold) }
        }
    }
}
