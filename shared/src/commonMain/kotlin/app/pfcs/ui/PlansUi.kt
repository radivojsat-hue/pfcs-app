package app.pfcs.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Park
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pfcs.core.CategoryType
import app.pfcs.core.EntryType
import app.pfcs.core.Fmt
import app.pfcs.core.GoalInput
import app.pfcs.core.L
import app.pfcs.core.Ledger
import app.pfcs.core.Parse
import app.pfcs.core.Pfcs
import app.pfcs.core.Recurring
import app.pfcs.core.RecurringInput
import app.pfcs.core.Reports
import app.pfcs.core.label
import kotlinx.datetime.LocalDate

// ---------------------------------------------------------------- recurring entries

private fun everyMonth(day: Int) = L("Every month on day $day", "Svakog $day. u mjesecu")

/** Dashboard card with the recurring entries whose day has come. Hidden when nothing is due. */
@Composable
fun DueCard(pfcs: Pfcs, ledger: Ledger, runner: Runner, today: LocalDate, onEdit: (String, LocalDate) -> Unit) {
    val due = remember(ledger, today) { pfcs.dueRecurring(today) }
    if (due.isEmpty()) return
    var open by remember { mutableStateOf<Pair<Recurring, LocalDate>?>(null) }
    SectionCard(L("DUE FOR ENTRY", "ZA UNOS") + " · ${due.size}", accent = Amber) {
        Text(L("Recurring entries whose day has come. Nothing is saved until you tap “Enter”.",
            "Ponavljajući unosi kojima je došao dan. Ništa se ne čuva dok ne dodirneš „Unesi“."), style = MaterialTheme.typography.bodySmall)
        due.forEach { (r, date) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open = r to date }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconBadge(typeIcon(r.type), typeColor(r.type), 36.dp)
                Column(Modifier.weight(1f)) {
                    Text(pfcs.recurringTitle(r), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(date.text() + " · " + Fmt.money(r.amount), style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { runner.run({ pfcs.enterRecurring(r.id, date, it) }) }) { Text(L("Enter", "Unesi")) }
            }
        }
    }
    open?.let { (r, date) ->
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(pfcs.recurringTitle(r)) },
            text = { Text(recurringDetails(ledger, r) + "\n\n" + L("Date: ", "Datum: ") + date.text()) },
            confirmButton = {
                TextButton(onClick = { open = null; runner.run({ pfcs.enterRecurring(r.id, date, it) }) }) { Text(L("Enter", "Unesi")) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { open = null; runner.run({ pfcs.skipRecurring(r.id, date) }) }) { Text(L("Skip", "Preskoči")) }
                    TextButton(onClick = { open = null; onEdit(r.id, date) }) { Text(L("Change first", "Izmijeni prvo")) }
                }
            },
        )
    }
}

private fun recurringDetails(ledger: Ledger, r: Recurring): String {
    fun acc(id: String?) = ledger.account(id)?.name ?: id.orEmpty()
    val where = if (r.type == EntryType.Transfer) acc(r.accountId) + " → " + acc(r.toAccountId)
    else acc(r.accountId) + " · " + (ledger.category(r.categoryId)?.name ?: "")
    val fee = if (r.type == EntryType.Transfer && r.fee > 0) " · " + L("fee ", "provizija ") + Fmt.money(r.fee) else ""
    return r.type.label() + " · " + Fmt.money(r.amount) + " " + ledger.settings.baseCurrency + fee + "\n" + where + "\n" + everyMonth(r.day)
}

/** List of recurring entries, on the Accounts tab. */
@Composable
fun RecurringSection(pfcs: Pfcs, ledger: Ledger, runner: Runner) {
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    SectionCard(L("RECURRING ENTRIES", "PONAVLJAJUĆI UNOSI"), accent = TransferColor) {
        if (ledger.recurring.isEmpty()) {
            Text(L("Rent, salary, subscriptions: add them once and Sojka offers them every month. " +
                "You can also switch on “Repeat every month” when you save an entry.",
                "Kirija, plata, pretplate: dodaj ih jednom i Sojka će ih nuditi svaki mjesec. " +
                    "Možeš i uključiti „Ponavljaj svaki mjesec“ kad čuvaš unos."), style = MaterialTheme.typography.bodySmall)
        }
        ledger.recurring.sortedWith(compareBy<Recurring> { !it.isActive }.thenBy { it.day }).forEach { r ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { edit = r.id }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconBadge(typeIcon(r.type), if (r.isActive) typeColor(r.type) else MaterialTheme.colorScheme.outline)
                Column(Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(pfcs.recurringTitle(r), Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!r.isActive) Tag(L("Paused", "Pauzirano"), MaterialTheme.colorScheme.outline)
                    }
                    Text(
                        everyMonth(r.day) + if (r.isActive) " · " + L("next ", "sljedeći put ") + pfcs.nextOccurrence(r).text() else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(Fmt.money(r.amount), color = typeColor(r.type), fontWeight = FontWeight.SemiBold)
            }
        }
        TextButton(onClick = { edit = "" }) { Icon(Icons.Filled.Add, null); Text(L("Add recurring entry", "Dodaj ponavljajući unos")) }
    }
    edit?.let { id -> RecurringDialog(pfcs, ledger, runner, id.ifEmpty { null }) { edit = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecurringDialog(pfcs: Pfcs, ledger: Ledger, runner: Runner, editId: String?, onClose: () -> Unit) {
    val r = ledger.recurring(editId)
    val types = listOf(EntryType.Expense, EntryType.Income, EntryType.Transfer)
    var type by rememberSaveable { mutableStateOf(r?.type ?: EntryType.Expense) }
    var amount by rememberSaveable { mutableStateOf(r?.amount?.let { Fmt.amountInput(it) } ?: "") }
    var day by rememberSaveable { mutableStateOf((r?.day ?: today().dayOfMonth).toString()) }
    var account by rememberSaveable { mutableStateOf(r?.accountId ?: ledger.accounts.firstOrNull { it.isActive }?.id) }
    var toAccount by rememberSaveable { mutableStateOf(r?.toAccountId) }
    var category by rememberSaveable { mutableStateOf(r?.categoryId) }
    var fee by rememberSaveable { mutableStateOf(r?.fee?.takeIf { it > 0 }?.let { Fmt.amountInput(it) } ?: "") }
    var payee by rememberSaveable { mutableStateOf(r?.payee ?: "") }
    var descr by rememberSaveable { mutableStateOf(r?.description ?: "") }

    val accounts = ledger.accounts.filter { it.isActive || it.id == account || it.id == toAccount }.map { Choice(it.id, it.name) }
    val catType = if (type == EntryType.Income) CategoryType.Income else CategoryType.Expense
    val categories = Reports.sortedCategories(ledger)
        .filter { it.type == catType && (it.isActive || it.id == category) && it.id != ledger.settings.transferFeeCategoryId }
        .map { Choice(it.id, it.name) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (r == null) L("Add recurring entry", "Dodaj ponavljajući unos") else pfcs.recurringTitle(r)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r == null) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        types.forEachIndexed { i, t ->
                            SegmentedButton(
                                selected = type == t, onClick = { if (type != t) { type = t; category = null } },
                                shape = SegmentedButtonDefaults.itemShape(i, types.size),
                                colors = SegmentedButtonDefaults.colors(activeContainerColor = typeColor(t).copy(alpha = 0.18f), activeContentColor = typeColor(t)),
                            ) { Text(t.label(), maxLines = 1) }
                        }
                    }
                } else {
                    Text(r.type.label() + " · " + r.id, style = MaterialTheme.typography.labelMedium, color = typeColor(r.type))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AmountField(L("Amount", "Iznos") + " (${ledger.settings.baseCurrency})", amount, { amount = it }, Modifier.weight(1.4f))
                    OutlinedTextField(day, { v -> day = v.filter { it.isDigit() }.take(2) }, label = { Text(L("Day", "Dan")) },
                        supportingText = { Text("1–31") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                if (type == EntryType.Transfer) {
                    Picker(L("From account", "Sa računa"), accounts, account, { account = it })
                    Picker(L("To account", "Na račun"), accounts, toAccount, { toAccount = it })
                    AmountField(L("Fee (optional)", "Provizija (opciono)"), fee, { fee = it })
                } else {
                    Picker(L("Account", "Račun"), accounts, account, { account = it })
                    Picker(if (type == EntryType.Income) L("Income category", "Kategorija prihoda") else L("Expense category", "Kategorija troška"), categories, category, { category = it })
                }
                OutlinedTextField(payee, { payee = it }, label = { Text(L("Payee", "Primalac")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(descr, { descr = it }, label = { Text(L("Description", "Opis")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (r != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { runner.run({ pfcs.toggleRecurring(r.id, today()) }) { onClose() } }) {
                            Text(if (r.isActive) L("Pause", "Pauziraj") else L("Resume", "Nastavi"))
                        }
                        OutlinedButton(onClick = { runner.run({ pfcs.deleteRecurring(r.id, it) }) { onClose() } }) { Text(L("Delete", "Obriši")) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val input = RecurringInput(
                    type = type, day = day.toIntOrNull() ?: 0, amount = Parse.amount(amount), accountId = account,
                    toAccountId = toAccount, categoryId = if (type == EntryType.Transfer) r?.categoryId else category,
                    fee = if (fee.isBlank()) 0 else Parse.amount(fee) ?: -1,
                    payee = payee, description = descr, startDate = today(), editId = editId,
                )
                runner.run({ pfcs.saveRecurring(input) }) { onClose() }
            }) { Text(L("Save", "Sačuvaj")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(L("Cancel", "Otkaži")) } },
    )
}

// ---------------------------------------------------------------- savings goals

/** Dashboard card with the savings goals and their progress. */
@Composable
fun GoalsCard(pfcs: Pfcs, ledger: Ledger, runner: Runner, today: LocalDate) {
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    var add by rememberSaveable { mutableStateOf<String?>(null) }
    val cur = ledger.settings.baseCurrency
    SectionCard(L("SAVINGS GOALS", "CILJEVI ŠTEDNJE"), accent = IncomeColor) {
        if (ledger.goals.isEmpty()) {
            Text(L("Like the jay with its acorns: set a goal, for example a holiday or a new phone, and watch it grow.",
                "Kao sojka sa žirevima: postavi cilj, npr. more ili novi telefon, i prati kako raste."), style = MaterialTheme.typography.bodySmall)
        }
        ledger.goals.sortedWith(compareBy({ it.deadline == null }, { it.deadline }, { it.name.lowercase() })).forEach { g ->
            val have = Reports.goalProgress(ledger, g)
            val reached = have >= g.target
            val share = (have.toDouble() / g.target).coerceIn(0.0, 1.0)
            val monthly = Reports.goalMonthly(ledger, g, today)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { edit = g.id }.padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Park, null, tint = IncomeColor, modifier = Modifier.size(20.dp))
                    Text(g.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${(share * 100).toInt()} %", fontWeight = FontWeight.SemiBold, color = if (reached) IncomeColor else Teal)
                }
                LinearProgressIndicator(
                    progress = { share.toFloat() }, color = if (reached) IncomeColor else Teal, trackColor = Teal.copy(alpha = 0.15f),
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                Text("${Fmt.money(have)} / ${Fmt.money(g.target)} $cur" + (g.deadline?.let { " · " + L("by ", "rok ") + it.text() } ?: ""),
                    style = MaterialTheme.typography.bodySmall)
                val note = when {
                    reached -> L("Goal reached!", "Cilj ostvaren!")
                    monthly != null -> L("Put aside ${Fmt.money(monthly)} a month to get there in time.", "Odvajaj ${Fmt.money(monthly)} mjesečno da stigneš na vrijeme.")
                    g.deadline != null && g.deadline < today -> L("The deadline has passed.", "Rok je prošao.")
                    else -> null
                }
                if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = if (reached) IncomeColor else MaterialTheme.colorScheme.onSurfaceVariant)
                if (g.accountId != null) {
                    Text(L("Follows the balance of ", "Prati stanje računa ") + (ledger.account(g.accountId)?.name ?: g.accountId), style = MaterialTheme.typography.labelSmall)
                } else if (!reached) {
                    TextButton(onClick = { add = g.id }, modifier = Modifier.height(36.dp)) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Text(L("Put money aside", "Dodaj ušteđevinu")) }
                }
            }
        }
        TextButton(onClick = { edit = "" }) { Icon(Icons.Filled.Add, null); Text(L("New goal", "Novi cilj")) }
    }
    edit?.let { id -> GoalDialog(pfcs, ledger, runner, id.ifEmpty { null }) { edit = null } }
    add?.let { id -> AddToGoalDialog(pfcs, ledger, runner, id) { add = null } }
}

@Composable
private fun GoalDialog(pfcs: Pfcs, ledger: Ledger, runner: Runner, editId: String?, onClose: () -> Unit) {
    val g = ledger.goal(editId)
    var name by rememberSaveable { mutableStateOf(g?.name ?: "") }
    var target by rememberSaveable { mutableStateOf(g?.target?.let { Fmt.amountInput(it) } ?: "") }
    var account by rememberSaveable { mutableStateOf(g?.accountId) }
    var saved by rememberSaveable { mutableStateOf(g?.saved?.takeIf { it > 0 }?.let { Fmt.amountInput(it) } ?: "") }
    var deadline by rememberSaveable { mutableStateOf(g?.deadline?.text() ?: "") }
    val cur = ledger.settings.baseCurrency
    val accounts = ledger.accounts.filter { it.isActive || it.id == account }.map { Choice(it.id, it.name) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (g == null) L("New goal", "Novi cilj") else g.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(L("Name, e.g. Holiday", "Naziv, npr. More")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountField(L("Target amount", "Ciljani iznos") + " ($cur)", target, { target = it })
                DateField(L("Deadline (optional)", "Rok (opciono)"), deadline, { deadline = it }, clearable = true)
                Picker(L("Follow an account", "Prati račun"), accounts, account, { account = it }, emptyLabel = L("No, I enter amounts myself", "Ne, iznose unosim ručno"))
                if (account == null) {
                    AmountField(L("Already saved", "Već skupljeno") + " ($cur)", saved, { saved = it })
                } else {
                    Text(L("Progress is the balance of this account, for example a savings account kept for this goal.",
                        "Napredak je stanje ovog računa, npr. štednje koju imaš za ovaj cilj."), style = MaterialTheme.typography.bodySmall)
                }
                if (g != null) {
                    OutlinedButton(onClick = { runner.run({ pfcs.deleteGoal(g.id, it) }) { onClose() } }) { Text(L("Delete goal", "Obriši cilj")) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val input = GoalInput(name, Parse.amount(target), if (saved.isBlank()) 0 else Parse.amount(saved) ?: -1, account,
                    Parse.date(deadline), editId)
                runner.run({ pfcs.saveGoal(input) }) { onClose() }
            }) { Text(L("Save goal", "Sačuvaj cilj")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(L("Cancel", "Otkaži")) } },
    )
}

@Composable
private fun AddToGoalDialog(pfcs: Pfcs, ledger: Ledger, runner: Runner, id: String, onClose: () -> Unit) {
    val g = ledger.goal(id) ?: return
    var amount by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(g.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L("How much do you want to add? The goal counts it; your accounts do not change.",
                    "Koliko želiš dodati? Iznos se dodaje cilju; računi se ne mijenjaju."), style = MaterialTheme.typography.bodySmall)
                AmountField(L("Amount", "Iznos") + " (${ledger.settings.baseCurrency})", amount, { amount = it })
            }
        },
        confirmButton = {
            TextButton(onClick = { runner.run({ pfcs.addToGoal(g.id, Parse.amount(amount)) }) { onClose() } }) { Text(L("Add", "Dodaj")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(L("Cancel", "Otkaži")) } },
    )
}
