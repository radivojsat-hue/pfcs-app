package app.pfcs.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pfcs.core.L
import app.pfcs.core.accountTypeLabel
import app.pfcs.core.label
import app.pfcs.core.AccountInput
import app.pfcs.core.CategoryInput
import app.pfcs.core.CategoryType
import app.pfcs.core.Defaults
import app.pfcs.core.Fmt
import app.pfcs.core.Ledger
import app.pfcs.core.Outcome
import app.pfcs.core.Parse
import app.pfcs.core.Pfcs
import app.pfcs.core.Reports

/** SETUP: General settings, Accounts, Categories, plus Backup. */
@Composable
fun SetupScreen(pfcs: Pfcs, ledger: Ledger, runner: Runner, platform: Platform, modifier: Modifier = Modifier) {
    // null = closed, "" = new, ID = edit
    var accountDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var newCategoryType by rememberSaveable { mutableStateOf(CategoryType.Expense) }
    val cur = ledger.settings.baseCurrency

    ScreenColumn(modifier) {
        TipCard("accounts", L(
            "Tap an account or a category to edit it. Use “Add account” and “Add category” for new ones.",
            "Dodirni račun ili kategoriju za izmjenu. Nove dodaješ sa „Dodaj račun“ i „Dodaj kategoriju“."))
        SectionCard(L("ACCOUNTS", "RAČUNI")) {
            Reports.allBalances(ledger).forEach { b ->
                Row(
                    Modifier.fillMaxWidth().clickable { accountDialog = b.account.id }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    accountLook(b.account.type).let { (icon, color) -> IconBadge(icon, color) }
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(b.account.name, fontWeight = FontWeight.SemiBold)
                            if (!b.account.isActive) Tag(L("Inactive", "Neaktivan"), MaterialTheme.colorScheme.outline)
                        }
                        Text("${b.account.id} · ${accountTypeLabel(b.account.type)} · " + L("opened ", "otvoren ") + b.account.openingDate.text(), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(Fmt.money(b.balance, cur), color = if (b.balance < 0) ExpenseColor else MaterialTheme.colorScheme.onSurface)
                }
                HorizontalDivider()
            }
            TextButton(onClick = { accountDialog = "" }) { Icon(Icons.Filled.Add, null); Text(L("Add account", "Dodaj račun")) }
        }

        SectionCard(L("CATEGORIES", "KATEGORIJE")) {
            listOf(CategoryType.Income, CategoryType.Expense).forEach { type ->
                Text(type.label(), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                Reports.sortedCategories(ledger).filter { it.type == type }.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { categoryDialog = c.id }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("${c.sortOrder}.", style = MaterialTheme.typography.bodySmall)
                        Text(c.name, Modifier.weight(1f))
                        if (c.id == ledger.settings.transferFeeCategoryId) Tag(L("Transfer fees", "Provizije"), TransferColor)
                        if (!c.isActive) Tag(L("Inactive", "Neaktivan"), MaterialTheme.colorScheme.outline)
                        Text(c.group, style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = { newCategoryType = type; categoryDialog = "" }) { Icon(Icons.Filled.Add, null); Text(L("Add ${type.name.lowercase()} category", "Dodaj kategoriju (${type.label().lowercase()})")) }
            }
        }

        RecurringSection(pfcs, ledger, runner)

        Text(L("Currency, backup and other options are in Settings (gear icon at the top).", "Valuta, rezervna kopija i ostale opcije su u Postavkama (zupčanik gore)."),
            style = MaterialTheme.typography.bodySmall)
    }

    accountDialog?.let { id -> AccountDialog(pfcs, ledger, runner, id.ifEmpty { null }) { accountDialog = null } }
    categoryDialog?.let { id -> CategoryDialog(pfcs, ledger, runner, id.ifEmpty { null }, newCategoryType) { categoryDialog = null } }
}

@Composable
private fun AccountDialog(pfcs: Pfcs, ledger: Ledger, runner: Runner, editId: String?, onClose: () -> Unit) {
    val a = ledger.account(editId)
    var name by rememberSaveable { mutableStateOf(a?.name ?: "") }
    var type by rememberSaveable { mutableStateOf(a?.type ?: "Bank") }
    var opening by rememberSaveable { mutableStateOf(a?.openingBalance?.let { Fmt.amountInput(it) } ?: "0") }
    var date by rememberSaveable { mutableStateOf((a?.openingDate ?: today()).text()) }
    var institution by rememberSaveable { mutableStateOf(a?.institution ?: "") }
    var notes by rememberSaveable { mutableStateOf(a?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (a == null) L("Add account", "Dodaj račun") else "${a.name} (${a.id})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(L("Name", "Naziv")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Picker(L("Type", "Vrsta"), (Defaults.ACCOUNT_TYPES + listOfNotNull(a?.type)).distinct().map { Choice(it, accountTypeLabel(it)) }, type, { type = it ?: "" })
                AmountField(L("Opening balance", "Početno stanje"), opening, { opening = it })
                DateField(L("Opening balance date", "Datum početnog stanja"), date, { date = it })
                OutlinedTextField(institution, { institution = it }, label = { Text(L("Institution", "Banka ili institucija")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text(L("Notes", "Napomena")) }, modifier = Modifier.fillMaxWidth())
                if (a != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { runner.run({ pfcs.toggleAccountActive(a.id, it) }) { onClose() } }) {
                            Text(if (a.isActive) L("Deactivate", "Deaktiviraj") else L("Activate", "Aktiviraj"))
                        }
                        OutlinedButton(onClick = { runner.run({ pfcs.deleteAccount(a.id, it) }) { onClose() } }) { Text(L("Delete", "Obriši")) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val input = AccountInput(name, type, if (opening.isBlank()) 0 else Parse.amount(opening) ?: -1, Parse.date(date),
                    institution, notes, editId)
                runner.run({ pfcs.saveAccount(input) }) { onClose() }
            }) { Text(L("Save account", "Sačuvaj račun")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(L("Cancel", "Otkaži")) } },
    )
}

@Composable
private fun CategoryDialog(pfcs: Pfcs, ledger: Ledger, runner: Runner, editId: String?, newType: CategoryType, onClose: () -> Unit) {
    val c = ledger.category(editId)
    var name by rememberSaveable { mutableStateOf(c?.name ?: "") }
    var type by rememberSaveable { mutableStateOf<String?>((c?.type ?: newType).name) }
    var group by rememberSaveable { mutableStateOf(c?.group ?: "") }
    var sort by rememberSaveable { mutableStateOf(c?.sortOrder?.toString() ?: "") }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (c == null) L("Add category", "Dodaj kategoriju") else "${c.name} (${c.id})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(L("Name", "Naziv")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Picker(L("Type", "Vrsta"), CategoryType.entries.map { Choice(it.name, it.label()) }, type, { type = it })
                OutlinedTextField(group, { group = it }, label = { Text(L("Group", "Grupa")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(sort, { sort = it.filter { ch -> ch.isDigit() } }, label = { Text(L("Sort order (empty = last)", "Redoslijed (prazno = posljednja)")) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (c != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { runner.run({ pfcs.toggleCategoryActive(c.id, it) }) { onClose() } }) {
                            Text(if (c.isActive) L("Deactivate", "Deaktiviraj") else L("Activate", "Aktiviraj"))
                        }
                        OutlinedButton(onClick = { runner.run({ pfcs.deleteCategory(c.id, it) }) { onClose() } }) { Text(L("Delete", "Obriši")) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val input = CategoryInput(name, type?.let { CategoryType.valueOf(it) }, group, sort.toIntOrNull() ?: if (sort.isBlank()) null else 0, editId)
                runner.run({ pfcs.saveCategory(input) }) { onClose() }
            }) { Text(L("Save category", "Sačuvaj kategoriju")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(L("Cancel", "Otkaži")) } },
    )
}
