package app.pfcs.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import app.pfcs.core.AccountInput
import app.pfcs.core.EntryInput
import app.pfcs.core.EntryType
import app.pfcs.core.InMemoryStore
import app.pfcs.core.Pfcs
import app.pfcs.core.YearMonth
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import androidx.compose.foundation.layout.padding

/** Renders each screen with sample data to PNG files (build/screens), to check the layout without a phone. */
class ScreenshotTest {
    private val out = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }

    private fun sample(sr: Boolean = false): Pfcs {
        val p = Pfcs(InMemoryStore(), { LocalDateTime(2026, 1, 1, 9, 0) })
        fun d(day: Int, m: Int = 1) = LocalDate(2026, m, day)
        p.saveAccount(AccountInput(if (sr) app.pfcs.core.I18n.local("Tekući račun") else "Main Bank", "Bank", 250000, d(1), editId = "ACC-001"))
        p.saveAccount(AccountInput(if (sr) app.pfcs.core.I18n.local("Štednja") else "Savings", "Savings", 500000, d(1), editId = "ACC-003"))
        p.saveAccount(AccountInput(if (sr) app.pfcs.core.I18n.local("Gotovina") else "Cash", "Cash", 10000, d(1), editId = "ACC-002"))
        p.saveEntry(EntryInput(EntryType.Income, d(2), 300000, "ACC-001", categoryId = "CAT-INC-001", payee = "Employer"))
        p.saveEntry(EntryInput(EntryType.Expense, d(6), 23500, "ACC-001", categoryId = "CAT-EXP-004", payee = "Market"))
        p.saveEntry(EntryInput(EntryType.Expense, d(7), 1500, "ACC-002", categoryId = "CAT-EXP-008", description = "Bus ticket"))
        p.saveEntry(EntryInput(EntryType.Transfer, d(8), 10000, "ACC-001", "ACC-003", fee = 200))
        p.saveEntry(EntryInput(EntryType.Refund, d(9), 2000, "ACC-001", relatedExpenseId = "TX-000002"))
        p.saveEntry(EntryInput(EntryType.Income, d(2, 12), 280000, "ACC-001", categoryId = "CAT-INC-001").copy(date = LocalDate(2025, 12, 2)))
        p.saveBudget(YearMonth(2026, 1), mapOf("CAT-EXP-004" to 20000L, "CAT-EXP-008" to 5000L, "CAT-INC-001" to 300000L))
        p.saveRecurring(app.pfcs.core.RecurringInput(EntryType.Expense, 1, 45000, "ACC-001", categoryId = "CAT-EXP-001",
            payee = if (sr) "Stan" else "Rent", startDate = d(1)))
        p.saveRecurring(app.pfcs.core.RecurringInput(EntryType.Transfer, 15, 20000, "ACC-001", "ACC-003", startDate = d(1)))
        p.saveGoal(app.pfcs.core.GoalInput(if (sr) "More" else "Holiday", 150000, 30000, deadline = LocalDate(2026, 7, 31)))
        p.saveGoal(app.pfcs.core.GoalInput(if (sr) "Auto" else "Car", 1000000, accountId = "ACC-003"))
        return p
    }

    private fun shot(name: String, dark: Boolean = false, height: Int = 1500, content: @Composable (Runner) -> Unit) {
        ImageComposeScene(width = 412 * 2, height = height * 2, density = Density(2f)) {
            MaterialTheme(colorScheme = if (dark) DarkColors else LightColors) {
                val runner = rememberRunner(SnackbarHostState())
                Scaffold { content(runner) }
            }
        }.use { scene ->
            scene.render()
            // A few frames, so fades and image loading finish.
            listOf(200L, 400L, 600L, 800L).forEach { scene.render(it * 1_000_000L) }
            val img = scene.render(1_000_000_000L)
            File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
    }

    private val platform = object : Platform {
        override fun saveFile(fileName: String, text: String) {}
        override fun openFile(onText: (String) -> Unit) {}
        override val cloud: CloudBackup = object : CloudBackup {
            override suspend fun connect(): CloudResult<String> = CloudResult.Ok("tamara@example.com")
            override suspend fun disconnect() {}
            override suspend fun upload(json: String): CloudResult<String> = CloudResult.Ok("2026-12-16T14:20:00Z")
            override suspend fun latest(): CloudResult<CloudFile?> = CloudResult.Ok(null)
            override suspend fun download(file: CloudFile): CloudResult<String> = CloudResult.Failed("none")
        }
    }

    @Test fun screens() = screens("", false)

    /** Data started in English, then the app switches to Serbian: starting names follow. */
    @Test fun switchedToSerbian() {
        try {
            app.pfcs.core.I18n.lang = app.pfcs.core.Lang.English
            val p = sample(false)
            app.pfcs.core.I18n.lang = app.pfcs.core.Lang.Srpski
            p.localizeDefaults()
            shot("sr-switched-history") { HistoryScreen(p, p.ledger.value, it, {}) }
        } finally {
            app.pfcs.core.I18n.lang = app.pfcs.core.Lang.English
        }
    }

    @Test fun screensSerbian() = local("sr-", app.pfcs.core.Lang.Srpski)
    @Test fun screensCroatian() = local("hr-", app.pfcs.core.Lang.Hrvatski)
    @Test fun screensCyrillic() = local("cy-", app.pfcs.core.Lang.SrpskiCirilica)
    @Test fun screensBosnian() = local("bs-", app.pfcs.core.Lang.Bosanski)

    private fun local(prefix: String, lang: app.pfcs.core.Lang) {
        try {
            screens(prefix, true, lang)
        } finally {
            app.pfcs.core.I18n.lang = app.pfcs.core.Lang.English
            app.pfcs.core.Fmt.apply(app.pfcs.core.Prefs())
        }
    }

    private fun screens(prefix: String, sr: Boolean, lang: app.pfcs.core.Lang = app.pfcs.core.Lang.English) {
        val prefs = if (sr) app.pfcs.core.Prefs(language = app.pfcs.core.I18n.choiceFor(lang), numberStyle = app.pfcs.core.NumberStyle.DotComma)
        else app.pfcs.core.Prefs()
        app.pfcs.core.I18n.lang = lang
        app.pfcs.core.Fmt.apply(prefs)
        val p = sample(sr)
        val l = p.ledger.value
        val jan = YearMonth(2026, 1)
        shot(prefix + "1-dashboard") { DashboardScreen(l, jan, {}, pfcs = p, runner = it, today = LocalDate(2026, 1, 19)) }
        shot(prefix + "1b-dashboard-full", height = 3000) { DashboardScreen(l, jan, {}, pfcs = p, runner = it, today = LocalDate(2026, 1, 19)) }
        shot(prefix + "2-history") { HistoryScreen(p, l, it, {}) }
        shot(prefix + "2c-history-category") { HistoryScreen(p, l, it, {}, filter = CategoryFilter("CAT-EXP-004", jan.first(), jan.last())) }
        shot(prefix + "2b-history-expense-dark", dark = true) { HistoryScreen(p, l, it, {}, initialType = EntryType.Expense) }
        shot(prefix + "3-entry-new") { EntryScreen(p, l, it, null, {}) }
        shot(prefix + "4-entry-edit-transfer") { EntryScreen(p, l, it, "TR-000001", {}) }
        shot(prefix + "4b-entry-copy") { EntryScreen(p, l, it, null, {}, copyFrom = "TX-000002") }
        shot(prefix + "5-budget") { BudgetScreen(p, l, it, jan, {}) }
        shot(prefix + "6-setup") { SetupScreen(p, l, it, platform) }
        shot(prefix + "6b-setup-full", height = 2600) { SetupScreen(p, l, it, platform) }
        shot(prefix + "3b-entry-from-recurring") { EntryScreen(p, l, it, null, {}, fromRecurring = "RC-001" to LocalDate(2026, 1, 1)) }
        shot(prefix + "2d-history-search") { HistoryScreen(p, l, it, {}) }
        shot(prefix + "0-splash") { PfcsApp(p, platform, app.pfcs.core.InMemoryPrefs(prefs)) }
        shot(prefix + "0b-intro") { PfcsApp(p, platform, app.pfcs.core.InMemoryPrefs(prefs), showSplash = false) }
        shot(prefix + "7-app") { PfcsApp(p, platform, app.pfcs.core.InMemoryPrefs(prefs.copy(introSeen = true)), showSplash = false) }
        shot(prefix + "8-settings") { SettingsScreen(p, l, it, platform, prefs, {}, {}) }
        shot(prefix + "8c-settings-full", height = 3400) { SettingsScreen(p, l, it, platform, prefs, {}, {}) }
        // Months that start on payday (the 5th)
        val pay = l.copy(settings = l.settings.copy(monthStartDay = 5))
        shot(prefix + "8e-settings-payday", height = 3400) { SettingsScreen(p, pay, it, platform, prefs, {}, {}) }
        shot(prefix + "1c-dashboard-payday") { DashboardScreen(pay, jan, {}, pfcs = p, runner = it, today = LocalDate(2026, 1, 19)) }
        shot(prefix + "5b-budget-payday") { BudgetScreen(p, pay, it, jan, {}) }
        shot(prefix + "8d-licenses", height = 2000) { LicensesScreen() }
        shot(prefix + "8b-settings-google") {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(androidx.compose.ui.unit.Dp(16f))) {
                GoogleDriveCard(p, it, platform.cloud, prefs.copy(googleAccount = "tamara@example.com", lastCloudBackup = "2026-12-16T14:20:00Z")) {}
                GoogleDriveCard(p, it, platform.cloud, prefs) {}
            }
        }
        shot(prefix + "9-help") { HelpScreen() }
        // Empty screens, and the budget hint once its tip was closed.
        val empty = Pfcs(InMemoryStore(), { LocalDateTime(2026, 1, 1, 9, 0) })
        val e = empty.ledger.value
        shot(prefix + "10-empty-dashboard") { DashboardScreen(e, jan, {}) }
        shot(prefix + "10b-empty-history") { HistoryScreen(empty, e, it, {}) }
        shot(prefix + "10c-empty-budget") {
            androidx.compose.runtime.CompositionLocalProvider(LocalTips provides Tips(setOf("budget")) {}) { BudgetScreen(empty, e, it, YearMonth(2026, 2), {}) }
        }
        shot(prefix + "10d-history-no-match") { HistoryScreen(p, l, it, {}, filter = CategoryFilter("CAT-EXP-004", YearMonth(2026, 3).first(), YearMonth(2026, 3).last())) }
    }
}
