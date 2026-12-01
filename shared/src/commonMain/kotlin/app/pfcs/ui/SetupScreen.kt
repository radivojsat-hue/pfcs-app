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
    var currency by remember(ledger.settings) { mutableStateOf<String?>(ledger.settings.baseCurrency) }
    var feeCat by remember(ledger.settings) { mutableStateOf<String?>(ledger.settings.transferFeeCategoryId) }
    // null = closed, "" = new, ID = edit
    var accountDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var newCategoryType by rememberSaveable { mutableStateOf(CategoryType.Expense) }
    val cur = ledger.settings.baseCurrency

    ScreenColumn(modifier) {
        SectionCard("GENERAL") {
            Picker("Base currency", Defaults.CURRENCIES.map { Choice(it.first, "${it.first} – ${it.second}") }, currency, { currency = it })
            if (ledger.hasFinancialData) {
                Text("The currency is locked because records already exist.", style = MaterialTheme.typography.bodySmall)
            }
            Picker("Category for transfer fees",
                Reports.sortedCategories(ledger).filter { it.type == CategoryType.Expense && it.isActive }.map { Choice(it.id, it.name) },
                feeCat, { feeCat = it })
            Button(onClick = { runner.run({ pfcs.saveSettings(currency ?: "", feeCat) }) }) { Text("Save settings") }
        }

        SectionCard("ACCOUNTS") {
            Reports.allBalances(ledger).forEach { b ->
                Row(
                    Modifier.fillMaxWidth().clickable { accountDialog = b.account.id }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(b.account.name, fontWeight = FontWeight.SemiBold)
                            if (!b.account.isActive) Tag("Inactive", MaterialTheme.colorScheme.outline)
                        }
                        Text("${b.account.id} · ${b.account.type} · opened ${b.account.openingDate.text()}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(Fmt.money(b.balance, cur), color = if (b.balance < 0) ExpenseColor else MaterialTheme.colorScheme.onSurface)
                }
                HorizontalDivider()
            }
            TextButton(onClick = { accountDialog = "" }) { Icon(Icons.Filled.Add, null); Text("Add account") }
        }

        SectionCard("CATEGORIES") {
            listOf(CategoryType.Income, CategoryType.Expense).forEach { type ->
                Text(type.name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                Reports.sortedCategories(ledger).filter { it.type == type }.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { categoryDialog = c.id }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("${c.sortOrder}.", style = MaterialTheme.typography.bodySmall)
                        Text(c.name, Modifier.weight(1f))
                        if (c.id == ledger.settings.transferFeeCategoryId) Tag("Transfer fees", TransferColor)
                        if (!c.isActive) Tag("Inactive", MaterialTheme.colorScheme.outline)
                        Text(c.group, style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = { newCategoryType = type; categoryDialog = "" }) { Icon(Icons.Filled.Add, null); Text("Add ${type.name.lowercase()} category") }
            }
        }

        SectionCard("BACKUP") {
            Text("Save all data to a file (for a new phone or as a safety copy), or restore it from such a file. " +
                "Restoring replaces everything in the app.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { platform.saveFile("PFCS-backup-${today()}.json", pfcs.exportBackup()) }, modifier = Modifier.weight(1f)) {
                    Text("Save backup")
                }
                OutlinedButton(onClick = {
                    platform.openFile { text ->
                        runner.run({ c ->
                            if (app.pfcs.core.Confirm.Restore !in c) Outcome.Ask(app.pfcs.core.Confirm.Restore, "Restore backup",
                                "Replace all data in the app with the data from this file?")
                            else pfcs.importBackup(text)
                        })
                    }
                }, modifier = Modifier.weight(1f)) { Text("Restore backup") }
            }
        }
        Text("PFCS for Android · version 0.1", style = MaterialTheme.typography.labelSmall)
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
        title = { Text(if (a == null) "Add account" else "${a.name} (${a.id})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Picker("Type", (Defaults.ACCOUNT_TYPES + listOfNotNull(a?.type)).distinct().map { Choice(it, it) }, type, { type = it ?: "" })
                AmountField("Opening balance", opening, { opening = it })
                DateField("Opening balance date", date, { date = it })
                OutlinedTextField(institution, { institution = it }, label = { Text("Institution") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                if (a != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { runner.run({ pfcs.toggleAccountActive(a.id, it) }) { onClose() } }) {
                            Text(if (a.isActive) "Deactivate" else "Activate")
                        }
                        OutlinedButton(onClick = { runner.run({ pfcs.deleteAccount(a.id, it) }) { onClose() } }) { Text("Delete") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val input = AccountInput(name, type, if (opening.isBlank()) 0 else Parse.amount(opening) ?: -1, Parse.date(date),
                    institution, notes, editId)
                runner.run({ pfcs.saveAccount(input) }) { onClose() }
            }) { Text("Save account") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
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
        title = { Text(if (c == null) "Add category" else "${c.name} (${c.id})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Picker("Type", CategoryType.entries.map { Choice(it.name, it.name) }, type, { type = it })
                OutlinedTextField(group, { group = it }, label = { Text("Group") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(sort, { sort = it.filter { ch -> ch.isDigit() } }, label = { Text("Sort order (empty = last)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (c != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { runner.run({ pfcs.toggleCategoryActive(c.id, it) }) { onClose() } }) {
                            Text(if (c.isActive) "Deactivate" else "Activate")
                        }
                        OutlinedButton(onClick = { runner.run({ pfcs.deleteCategory(c.id, it) }) { onClose() } }) { Text("Delete") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val input = CategoryInput(name, type?.let { CategoryType.valueOf(it) }, group, sort.toIntOrNull() ?: if (sort.isBlank()) null else 0, editId)
                runner.run({ pfcs.saveCategory(input) }) { onClose() }
            }) { Text("Save category") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
