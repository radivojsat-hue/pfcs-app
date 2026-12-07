package app.pfcs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pfcs.core.CategoryType
import app.pfcs.core.Confirm
import app.pfcs.core.DateStyle
import app.pfcs.core.Defaults
import app.pfcs.core.EntryType
import app.pfcs.core.Fmt
import app.pfcs.core.Ledger
import app.pfcs.core.NumberStyle
import app.pfcs.core.Outcome
import app.pfcs.core.Pfcs
import app.pfcs.core.Prefs
import app.pfcs.core.Reports
import app.pfcs.core.ThemeMode

/** Settings: how the app looks and behaves, the currency, security and the data on this phone. */
@Composable
fun SettingsScreen(
    pfcs: Pfcs,
    ledger: Ledger,
    runner: Runner,
    platform: Platform,
    prefs: Prefs,
    onPrefs: (Prefs) -> Unit,
    onHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var currency by remember(ledger.settings) { mutableStateOf<String?>(ledger.settings.baseCurrency) }
    var feeCat by remember(ledger.settings) { mutableStateOf<String?>(ledger.settings.transferFeeCategoryId) }

    ScreenColumn(modifier) {
        SectionCard("APPEARANCE") {
            Text("Theme", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = prefs.theme == t,
                        onClick = { onPrefs(prefs.copy(theme = t)) },
                        shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                    ) { Text(t.label, maxLines = 1) }
                }
            }
        }

        SectionCard("FORMATS") {
            Picker("Date format", DateStyle.entries.map { Choice(it.name, it.label) }, prefs.dateStyle.name,
                { it?.let { onPrefs(prefs.copy(dateStyle = DateStyle.valueOf(it))) } })
            Picker("Number format", NumberStyle.entries.map { Choice(it.name, it.label) }, prefs.numberStyle.name,
                { it?.let { onPrefs(prefs.copy(numberStyle = NumberStyle.valueOf(it))) } })
            Text("Example: ${Fmt.date(today())} · ${Fmt.money(123456, ledger.settings.baseCurrency)}",
                style = MaterialTheme.typography.bodySmall)
        }

        SectionCard("NEW ENTRIES") {
            Picker("Type to start with", EntryType.entries.map { Choice(it.name, it.name) }, prefs.defaultEntryType.name,
                { it?.let { onPrefs(prefs.copy(defaultEntryType = EntryType.valueOf(it))) } })
            Picker("Account to start with", ledger.accounts.filter { it.isActive }.map { Choice(it.id, it.name) },
                prefs.defaultAccountId?.takeIf { ledger.account(it)?.isActive == true },
                { onPrefs(prefs.copy(defaultAccountId = it)) }, emptyLabel = "First active account")
        }

        SectionCard("MONEY") {
            Picker("Base currency", Defaults.CURRENCIES.map { Choice(it.first, "${it.first} – ${it.second}") }, currency, { currency = it })
            if (ledger.hasFinancialData) {
                Text("The currency is locked because records already exist.", style = MaterialTheme.typography.bodySmall)
            }
            Picker("Category for transfer fees",
                Reports.sortedCategories(ledger).filter { it.type == CategoryType.Expense && it.isActive }.map { Choice(it.id, it.name) },
                feeCat, { feeCat = it })
            Button(onClick = { runner.run({ pfcs.saveSettings(currency ?: "", feeCat) }) }) { Text("Save") }
        }

        SectionCard("SECURITY") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lock the app", fontWeight = FontWeight.SemiBold)
                    Text("Ask for fingerprint, face or the phone PIN when the app opens. Theme System follows the phone.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = prefs.appLock,
                    onCheckedChange = { on ->
                        if (!on) {
                            onPrefs(prefs.copy(appLock = false))
                        } else if (!platform.canLock) {
                            runner.dialog = DialogState("Lock the app",
                                "This phone has no screen lock. Set a PIN, pattern or fingerprint in the phone's settings first.")
                        } else {
                            // Check once that it works, so nobody locks themselves out.
                            platform.authenticate { ok -> if (ok) onPrefs(prefs.copy(appLock = true)) }
                        }
                    },
                )
            }
        }

        SectionCard("DATA") {
            Text("All data is stored only on this phone. Save a backup to keep a copy or move to a new phone. " +
                "Restoring replaces everything in the app.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { platform.saveFile("PFCS-backup-${today()}.json", pfcs.exportBackup()) }, modifier = Modifier.weight(1f)) {
                    Text("Save backup")
                }
                OutlinedButton(onClick = {
                    platform.openFile { text ->
                        runner.run({ c ->
                            if (Confirm.Restore !in c) Outcome.Ask(Confirm.Restore, "Restore backup",
                                "Replace all data in the app with the data from this file?")
                            else pfcs.importBackup(text)
                        })
                    }
                }, modifier = Modifier.weight(1f)) { Text("Restore backup") }
            }
            OutlinedButton(
                onClick = { runner.run({ pfcs.resetAll(it) }) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseColor),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Delete all data") }
        }

        SectionCard("ABOUT") {
            Text("PFCS · Personal Finance Control System", fontWeight = FontWeight.SemiBold)
            Text("Version ${platform.appVersion}", style = MaterialTheme.typography.bodySmall)
            Text("Works offline. No account, no ads, no tracking.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onHelp) { Text("Open Help") }
        }
    }
}
