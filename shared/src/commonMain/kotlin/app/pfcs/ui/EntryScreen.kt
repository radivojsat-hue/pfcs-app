package app.pfcs.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pfcs.core.CategoryType
import app.pfcs.core.EntryInput
import app.pfcs.core.EntryType
import app.pfcs.core.Fmt
import app.pfcs.core.Ledger
import app.pfcs.core.Parse
import app.pfcs.core.Pfcs
import app.pfcs.core.Prefs
import app.pfcs.core.Reports

/** The TRANSACTIONS entry form: type tiles, then the fields that type needs. */
@Composable
fun EntryScreen(
    pfcs: Pfcs, ledger: Ledger, runner: Runner, editId: String?, onClose: () -> Unit, modifier: Modifier = Modifier,
    prefs: Prefs = Prefs(),
) {
    val tx = ledger.transaction(editId)
    val tr = ledger.transfer(editId)
    val cur = ledger.settings.baseCurrency

    var type by rememberSaveable { mutableStateOf(tx?.let { EntryType.valueOf(it.type.name) } ?: if (tr != null) EntryType.Transfer else prefs.defaultEntryType) }
    var date by rememberSaveable { mutableStateOf((tx?.date ?: tr?.date ?: today()).text()) }
    var amount by rememberSaveable { mutableStateOf((tx?.amount ?: tr?.amount)?.let { Fmt.amountInput(it) } ?: "") }
    var account by rememberSaveable {
        mutableStateOf(
            tx?.accountId ?: tr?.fromAccountId
                ?: ledger.account(prefs.defaultAccountId)?.takeIf { it.isActive }?.id
                ?: ledger.accounts.firstOrNull { it.isActive }?.id,
        )
    }
    var toAccount by rememberSaveable { mutableStateOf(tr?.toAccountId) }
    var category by rememberSaveable { mutableStateOf(tx?.categoryId ?: tr?.feeCategoryId) }
    var related by rememberSaveable { mutableStateOf(tx?.relatedId) }
    var fee by rememberSaveable { mutableStateOf(tr?.fee?.takeIf { it > 0 }?.let { Fmt.amountInput(it) } ?: "") }
    var payee by rememberSaveable { mutableStateOf(tx?.payee ?: tr?.payee ?: "") }
    var descr by rememberSaveable { mutableStateOf(tx?.description ?: tr?.description ?: "") }
    var notes by rememberSaveable { mutableStateOf(tx?.notes ?: tr?.notes ?: "") }

    // Accounts: active ones, plus the one already on the record being edited.
    val accounts = ledger.accounts.filter { it.isActive || it.id == account || it.id == toAccount }
        .map { Choice(it.id, it.name + if (it.isActive) "" else " (inactive)") }
    val feeId = ledger.settings.transferFeeCategoryId
    val catType = if (type == EntryType.Income) CategoryType.Income else CategoryType.Expense
    val categories = Reports.sortedCategories(ledger).filter {
        it.type == catType && (it.isActive || it.id == category) &&
            (type == EntryType.Transfer || type == EntryType.Refund || it.id != feeId || it.id == category)
    }.map { Choice(it.id, it.name) }
    val refundable = pfcs.refundableExpenses(editId).map { (e, left) ->
        Choice(e.id, "${e.id} · ${e.date.text()} · ${ledger.category(e.categoryId)?.name ?: ""} · left ${Fmt.money(left)}")
    }

    ScreenColumn(modifier) {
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
                ) { Text(t.name, maxLines = 1) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateField("Date", date, { date = it }, Modifier.weight(1f))
            AmountField("Amount ($cur)", amount, { amount = it }, Modifier.weight(1f))
        }

        if (type == EntryType.Transfer) {
            Picker("From account", accounts, account, { account = it })
            Picker("To account", accounts, toAccount, { toAccount = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AmountField("Fee (optional)", fee, { fee = it }, Modifier.weight(1f))
                InfoTip("Transfer fee", Help.FEE)
                if (Parse.amount(fee)?.let { it > 0 } == true) {
                    Picker("Fee category", categories, category, { category = it }, Modifier.weight(1f),
                        emptyLabel = "Default: ${ledger.category(feeId)?.name}")
                }
            }
        } else {
            Picker("Account", accounts, account, { account = it })
            if (type == EntryType.Refund) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Picker("Refund of expense (optional)", refundable, related, { related = it }, Modifier.weight(1f), emptyLabel = "No link")
                    InfoTip("Linked refund", Help.REFUND)
                }
            }
            if (type != EntryType.Refund || related == null) {
                Picker(if (type == EntryType.Income) "Income category" else "Expense category", categories, category, { category = it })
            } else {
                Text("A linked refund uses the category of the original expense.", style = MaterialTheme.typography.bodySmall)
            }
        }

        OutlinedTextField(payee, { payee = it }, label = { Text("Payee") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(descr, { descr = it }, label = { Text("Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f).height(52.dp)) { Text("Cancel") }
            Button(
                onClick = {
                    val input = EntryInput(
                        type = type, date = Parse.date(date), amount = Parse.amount(amount), accountId = account,
                        toAccountId = toAccount, categoryId = category, relatedExpenseId = related,
                        fee = if (fee.isBlank()) 0 else Parse.amount(fee) ?: -1,
                        payee = payee, description = descr, notes = notes, editId = editId,
                    )
                    runner.run({ pfcs.saveEntry(input, it) }) { onClose() }
                },
                colors = ButtonDefaults.buttonColors(containerColor = typeColor(type)),
                modifier = Modifier.weight(2f).height(52.dp),
            ) { Text(if (editId != null) "Update ${type.name}" else "Save ${type.name}", fontWeight = FontWeight.SemiBold) }
        }
    }
}
