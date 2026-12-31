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
import app.pfcs.core.L
import app.pfcs.core.AppLanguage
import app.pfcs.core.CategoryType
import app.pfcs.core.label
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
import app.pfcs.core.YearMonth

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
    update: PrefsUpdate = { f -> onPrefs(f(prefs)) },
    onLicenses: () -> Unit = {},
) {
    var currency by remember(ledger.settings) { mutableStateOf<String?>(ledger.settings.baseCurrency) }
    var feeCat by remember(ledger.settings) { mutableStateOf<String?>(ledger.settings.transferFeeCategoryId) }
    var startDay by remember(ledger.settings) { mutableStateOf(ledger.settings.monthStartDay) }

    ScreenColumn(modifier) {
        SectionCard(L("APPEARANCE", "IZGLED")) {
            Picker(L("Language", "Jezik"), AppLanguage.entries.map { Choice(it.name, it.label()) }, prefs.language.name, { v ->
                v?.let { val c = AppLanguage.valueOf(it); onPrefs(prefs.copy(language = c)); platform.setAppLanguage(c) }
            })
            Text(L("Theme", "Tema"), style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = prefs.theme == t,
                        onClick = { onPrefs(prefs.copy(theme = t)) },
                        shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                    ) { Text(t.label(), maxLines = 1) }
                }
            }
        }

        SectionCard(L("FORMATS", "FORMATI")) {
            Picker(L("Date format", "Format datuma"), DateStyle.entries.map { Choice(it.name, it.label) }, prefs.dateStyle.name,
                { it?.let { onPrefs(prefs.copy(dateStyle = DateStyle.valueOf(it))) } })
            Picker(L("Number format", "Format brojeva"), NumberStyle.entries.map { Choice(it.name, it.label) }, prefs.numberStyle.name,
                { it?.let { onPrefs(prefs.copy(numberStyle = NumberStyle.valueOf(it))) } })
            Text(L("Example: ", "Primjer: ") + "${Fmt.date(today())} · ${Fmt.money(123456, ledger.settings.baseCurrency)}",
                style = MaterialTheme.typography.bodySmall)
        }

        SectionCard(L("NEW ENTRIES", "NOVI UNOSI")) {
            Picker(L("Type to start with", "Početni tip unosa"), EntryType.entries.map { Choice(it.name, it.label()) }, prefs.defaultEntryType.name,
                { it?.let { onPrefs(prefs.copy(defaultEntryType = EntryType.valueOf(it))) } })
            Picker(L("Account to start with", "Početni račun"), ledger.accounts.filter { it.isActive }.map { Choice(it.id, it.name) },
                prefs.defaultAccountId?.takeIf { ledger.account(it)?.isActive == true },
                { onPrefs(prefs.copy(defaultAccountId = it)) }, emptyLabel = L("First active account", "Prvi aktivni račun"))
        }

        SectionCard(L("MONEY", "NOVAC")) {
            // The saved currency stays in the list even if it is no longer offered (HRK).
            Picker(L("Base currency", "Osnovna valuta"), (Defaults.CURRENCIES.map { it.first } + ledger.settings.baseCurrency).distinct()
                .map { Choice(it, "$it – ${Defaults.currencyName(it)}") }, currency, { currency = it })
            if (ledger.hasFinancialData) {
                Text(L("The currency is locked because records already exist.", "Valuta je zaključana jer već postoje zapisi."), style = MaterialTheme.typography.bodySmall)
            }
            Picker(L("Category for transfer fees", "Kategorija za provizije"),
                Reports.sortedCategories(ledger).filter { it.type == CategoryType.Expense && it.isActive }.map { Choice(it.id, it.name) },
                feeCat, { feeCat = it })
            Picker(L("Month starts on day", "Mjesec počinje od dana"), (1..28).map { Choice(it.toString(), it.toString()) }, startDay.toString(),
                { v -> v?.toIntOrNull()?.let { startDay = it } })
            Text(L("For example 5 if you get paid on the 5th. Budget, overview and analysis then count each month from that day to the day before it in the next month.",
                "Npr. 5 ako platu dobijaš 5. u mjesecu. Budžet, pregled i analiza tada računaju svaki mjesec od tog dana do dana prije njega u sljedećem mjesecu."),
                style = MaterialTheme.typography.bodySmall)
            val now = YearMonth.of(today(), startDay)
            Text(L("This month: ", "Tekući mjesec: ") + now + " (" + periodDays(now, startDay) + ")", style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold)
            Button(onClick = { runner.run({ pfcs.saveSettings(currency ?: "", feeCat, startDay) }) }) { Text(L("Save", "Sačuvaj")) }
        }

        SectionCard(L("SECURITY", "SIGURNOST")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(L("Lock the app", "Zaključavanje aplikacije"), fontWeight = FontWeight.SemiBold)
                    Text(L("Ask for fingerprint, face or the phone PIN when the app opens.", "Traži otisak prsta, lice ili PIN telefona pri otvaranju aplikacije."), style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = prefs.appLock,
                    onCheckedChange = { on ->
                        if (!on) {
                            onPrefs(prefs.copy(appLock = false))
                        } else if (!platform.canLock) {
                            runner.dialog = DialogState(L("Lock the app", "Zaključavanje aplikacije"),
                                L("This phone has no screen lock. Set a PIN, pattern or fingerprint in the phone's settings first.", "Telefon nema zaključavanje ekrana. Prvo postavi PIN, uzorak ili otisak u postavkama telefona."))
                        } else {
                            // Check once that it works, so nobody locks themselves out.
                            platform.authenticate { ok -> if (ok) onPrefs(prefs.copy(appLock = true)) }
                        }
                    },
                )
            }
        }

        platform.cloud?.let { GoogleDriveCard(pfcs, runner, it, prefs, update) }

        SectionCard(L("DATA", "PODACI")) {
            Text(L("Your data is stored on this phone. You can also save a backup file yourself, for example to send it to yourself by e-mail. " +
                "Restoring replaces everything in the app.",
                "Podaci se čuvaju na ovom telefonu. Rezervnu kopiju možeš sačuvati i kao fajl, npr. da je pošalješ sebi mejlom. " +
                "Vraćanje kopije zamjenjuje sve u aplikaciji."), style = MaterialTheme.typography.bodySmall)
            Text(L("Backup file", "Kopija u fajlu"), fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { platform.saveFile("Sojka-backup-${today()}.json", pfcs.exportBackup()) }, modifier = Modifier.weight(1f)) {
                    Text(L("Save backup", "Sačuvaj kopiju"))
                }
                OutlinedButton(onClick = {
                    platform.openFile { text ->
                        runner.run({ c ->
                            if (Confirm.Restore !in c) Outcome.Ask(Confirm.Restore, L("Restore backup", "Vrati kopiju"),
                                L("Replace all data in the app with the data from this file?", "Zamijeniti sve podatke u aplikaciji podacima iz ovog fajla?"))
                            else pfcs.importBackup(text)
                        })
                    }
                }, modifier = Modifier.weight(1f)) { Text(L("Restore backup", "Vrati kopiju")) }
            }
            OutlinedButton(
                onClick = { runner.run({ pfcs.resetAll(it) }) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseColor),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(L("Delete all data", "Obriši sve podatke")) }
        }

        SectionCard(L("ABOUT", "O APLIKACIJI")) {
            Text("Sojka · " + L("Personal finance", "Lične finansije"), fontWeight = FontWeight.SemiBold)
            Text(L("Version ", "Verzija ") + platform.appVersion, style = MaterialTheme.typography.bodySmall)
            Text(L("Works offline. A Google account is only needed for Drive backup.", "Radi bez interneta. Google nalog je potreban samo za kopiju na Drive-u."), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onHelp) { Text(L("Open Help", "Otvori pomoć")) }
            OutlinedButton(onClick = onLicenses) { Text(L("Open-source licences", "Licence otvorenog koda")) }
        }
    }
}
