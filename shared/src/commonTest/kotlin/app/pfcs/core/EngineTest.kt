package app.pfcs.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Acceptance tests of the workbook (TEST CASES sheet, AT-xx), run against the app engine. */
class EngineTest {
    private val now = LocalDateTime(2026, 1, 1, 9, 0)
    private fun d(day: Int, month: Int = 1, year: Int = 2026) = LocalDate(year, month, day)
    private fun eur(v: Int) = v * 100L

    private fun engine(): Pfcs {
        val p = Pfcs(InMemoryStore(), { now })
        // accounts open on 01.01.2026 (seeded from "now")
        return p
    }

    private val bank = "ACC-001"
    private val cash = "ACC-002"
    private val savings = "ACC-003"
    private val salary = "CAT-INC-001"
    private val groceries = "CAT-EXP-004"
    private val transport = "CAT-EXP-008"
    private val health = "CAT-EXP-010"
    private val fees = "CAT-EXP-019"

    private fun Pfcs.entry(
        type: EntryType, amount: Long, account: String = bank, category: String? = null, date: LocalDate = d(5),
        to: String? = null, fee: Long? = null, related: String? = null, descr: String = "", edit: String? = null,
        confirm: Set<Confirm> = emptySet(),
    ) = saveEntry(EntryInput(type, date, amount, account, to, category, related, fee, "", descr, "", edit), confirm)

    private fun Outcome.id() = assertIs<Outcome.Done>(this, (this as? Outcome.Rejected)?.message ?: toString()).id
    private fun Pfcs.bal(id: String) = Reports.balance(ledger.value, id)

    @Test fun defaultsMatchRelease() {
        val l = engine().ledger.value
        assertEquals(3, l.accounts.size)
        assertEquals(25, l.categories.size)
        assertEquals("EUR", l.settings.baseCurrency)
        assertEquals("Transfer fees", l.category(l.settings.transferFeeCategoryId)?.name)
    }

    @Test fun at02_at03_incomeAndExpense() {
        val p = engine()
        assertEquals("TX-000001", p.entry(EntryType.Income, eur(100), category = salary).id())
        assertEquals(eur(100), p.bal(bank))
        assertEquals("TX-000002", p.entry(EntryType.Expense, eur(40), category = groceries).id())
        assertEquals(eur(60), p.bal(bank))
        val s = Reports.monthSummary(p.ledger.value, YearMonth(2026, 1))
        assertEquals(eur(100), s.grossIncome); assertEquals(eur(40), s.grossExpenses)
    }

    @Test fun at04_refundCountsInReceiptMonth() {
        val p = engine()
        val exp = p.entry(EntryType.Expense, eur(100), category = groceries, date = d(10)).id()
        p.entry(EntryType.Refund, eur(30), related = exp, date = d(3, 2)).id()
        val jan = Reports.monthSummary(p.ledger.value, YearMonth(2026, 1))
        val feb = Reports.monthSummary(p.ledger.value, YearMonth(2026, 2))
        assertEquals(eur(100), jan.netExpenses)
        assertEquals(-eur(30), feb.netExpenses)
        assertEquals(-eur(30), Reports.actual(p.ledger.value, p.ledger.value.category(groceries)!!, YearMonth(2026, 2)))
    }

    @Test fun at05_refundCap() {
        val p = engine()
        val exp = p.entry(EntryType.Expense, eur(100), category = groceries).id()
        p.entry(EntryType.Refund, eur(70), related = exp).id()
        val r = p.entry(EntryType.Refund, eur(31), related = exp)
        assertIs<Outcome.Rejected>(r); assertEquals(Field.Amount, r.field)
        p.entry(EntryType.Refund, eur(30), related = exp, descr = "rest").id()
    }

    @Test fun at06_at07_transferAndFee() {
        val p = engine()
        p.entry(EntryType.Income, eur(1000), category = salary).id()
        assertEquals("TR-000001", p.entry(EntryType.Transfer, eur(100), to = savings, fee = eur(2)).id())
        assertEquals(eur(898), p.bal(bank)); assertEquals(eur(100), p.bal(savings))
        val s = Reports.monthSummary(p.ledger.value, YearMonth(2026, 1))
        assertEquals(eur(2), s.grossExpenses)
        assertEquals(eur(2), Reports.actual(p.ledger.value, p.ledger.value.category(fees)!!, YearMonth(2026, 1)))
    }

    @Test fun at08_at09_at32_budget() {
        val p = engine()
        val jan = YearMonth(2026, 1)
        p.saveBudget(jan, mapOf(groceries to eur(200), transport to 0L)).id()
        p.saveBudget(jan, mapOf(groceries to eur(250))).id()
        val l = p.ledger.value
        assertEquals(2, l.budget.size)
        assertEquals(eur(250), Reports.planned(l, groceries, jan))
        assertEquals(0L, Reports.planned(l, transport, jan))
        assertNull(Reports.planned(l, health, jan))
        assertEquals(BudgetStatus.NotBudgeted, Reports.budgetRows(l, jan).first { it.category.id == health }.status)
        p.saveBudget(jan, mapOf(transport to null)).id()
        assertEquals(1, p.ledger.value.budget.size)
    }

    @Test fun at31_copyPreviousMonth() {
        val p = engine()
        p.saveBudget(YearMonth(2026, 1), mapOf(groceries to eur(200))).id()
        assertEquals(mapOf(groceries to eur(200)), p.previousMonthBudget(YearMonth(2026, 2)))
    }

    @Test fun at10_inactiveCategory() {
        val p = engine()
        p.entry(EntryType.Expense, eur(10), category = health).id()
        assertIs<Outcome.Ask>(p.toggleCategoryActive(health))
        p.toggleCategoryActive(health, setOf(Confirm.Deactivate)).id()
        assertEquals(1, p.ledger.value.transactions.size)
        assertIs<Outcome.Rejected>(p.entry(EntryType.Expense, eur(10), category = health, descr = "x"))
    }

    @Test fun at11_at55_currencyLock() {
        val p = engine()
        p.saveSettings("BAM", fees).id()
        assertEquals("BAM", p.ledger.value.settings.baseCurrency)
        p.saveSettings("EUR", fees).id()
        p.entry(EntryType.Income, eur(1), category = salary).id()
        assertIs<Outcome.Rejected>(p.saveSettings("RSD", fees))
        assertEquals("EUR", p.ledger.value.settings.baseCurrency)
    }

    @Test fun at12_at28_voidAndRestore() {
        val p = engine()
        val id = p.entry(EntryType.Expense, eur(40), category = groceries).id()
        assertIs<Outcome.Ask>(p.void(id))
        p.void(id, setOf(Confirm.Void)).id()
        assertEquals(0L, p.bal(bank))
        p.restore(id, setOf(Confirm.Restore)).id()
        assertEquals(-eur(40), p.bal(bank))
    }

    @Test fun at13_openingBoundary() {
        val p = engine()
        val r = p.entry(EntryType.Income, eur(1), category = salary, date = d(31, 12, 2025))
        assertIs<Outcome.Rejected>(r); assertEquals(Field.Date, r.field)
    }

    @Test fun at14_negativeBalanceKeptWithWarning() {
        val p = engine()
        val r = p.entry(EntryType.Expense, eur(5), category = groceries)
        assertIs<Outcome.Done>(r); assertNotNull(r.warning)
        assertEquals(-eur(5), p.bal(bank))
    }

    @Test fun at16_duplicateAsks() {
        val p = engine()
        p.entry(EntryType.Expense, eur(5), category = groceries).id()
        val r = p.entry(EntryType.Expense, eur(5), category = groceries)
        assertIs<Outcome.Ask>(r); assertEquals(Confirm.Duplicate, r.confirm)
        p.entry(EntryType.Expense, eur(5), category = groceries, confirm = setOf(Confirm.Duplicate)).id()
        assertEquals(2, p.ledger.value.transactions.size)
    }

    @Test fun at19_linkedRefundUsesExpenseCategory() {
        val p = engine()
        val exp = p.entry(EntryType.Expense, eur(50), category = groceries).id()
        assertIs<Outcome.Ask>(p.entry(EntryType.Refund, eur(10), related = exp, category = health))
        val id = p.entry(EntryType.Refund, eur(10), related = exp, category = health, confirm = setOf(Confirm.RefundCategory)).id()
        assertEquals(groceries, p.ledger.value.transaction(id)!!.categoryId)
        val id2 = p.entry(EntryType.Refund, eur(10), related = exp, descr = "no category").id()
        assertEquals(groceries, p.ledger.value.transaction(id2)!!.categoryId)
    }

    @Test fun at20_refundDate() {
        val p = engine()
        val exp = p.entry(EntryType.Expense, eur(50), category = groceries, date = d(10)).id()
        assertIs<Outcome.Rejected>(p.entry(EntryType.Refund, eur(10), related = exp, date = d(9)))
    }

    @Test fun at21_transferSameAccount() {
        val p = engine()
        assertIs<Outcome.Rejected>(p.entry(EntryType.Transfer, eur(10), to = bank))
    }

    @Test fun at22_at40_defaultAndCustomFeeCategory() {
        val p = engine()
        val a = p.entry(EntryType.Transfer, eur(10), to = cash, fee = eur(1)).id()
        assertEquals(fees, p.ledger.value.transfer(a)!!.feeCategoryId)
        p.saveSettings("EUR", health).id()
        val b = p.entry(EntryType.Transfer, eur(10), to = cash, fee = eur(1), descr = "b").id()
        assertEquals(health, p.ledger.value.transfer(b)!!.feeCategoryId)
    }

    @Test fun at24_feeCategoryNotAnExpense() {
        val p = engine()
        assertIs<Outcome.Rejected>(p.entry(EntryType.Expense, eur(1), category = fees))
    }

    @Test fun at25_refundWithoutLink() {
        val p = engine()
        assertIs<Outcome.Rejected>(p.entry(EntryType.Refund, eur(5)))
        p.entry(EntryType.Refund, eur(5), category = groceries).id()
        assertIs<Outcome.Rejected>(p.entry(EntryType.Refund, eur(5), category = salary, descr = "x"))
    }

    @Test fun at27_editKeepsIdAndType() {
        val p = engine()
        val id = p.entry(EntryType.Expense, eur(5), category = groceries).id()
        assertEquals(id, p.entry(EntryType.Expense, eur(7), category = groceries, edit = id).id())
        assertEquals(eur(7), p.ledger.value.transaction(id)!!.amount)
        assertIs<Outcome.Rejected>(p.entry(EntryType.Income, eur(7), category = salary, edit = id))
    }

    @Test fun at29_at30_expenseWithRefunds() {
        val p = engine()
        val exp = p.entry(EntryType.Expense, eur(100), category = groceries, date = d(5)).id()
        val ref = p.entry(EntryType.Refund, eur(40), related = exp, date = d(8)).id()
        assertIs<Outcome.Rejected>(p.void(exp, setOf(Confirm.Void)))
        assertIs<Outcome.Rejected>(p.entry(EntryType.Expense, eur(30), category = groceries, edit = exp))
        assertIs<Outcome.Rejected>(p.entry(EntryType.Expense, eur(100), category = health, edit = exp))
        assertIs<Outcome.Rejected>(p.entry(EntryType.Expense, eur(100), category = groceries, date = d(9), edit = exp))
        p.void(ref, setOf(Confirm.Void)).id()
        p.void(exp, setOf(Confirm.Void)).id()
        // restoring the refund while the expense is voided is blocked
        assertIs<Outcome.Rejected>(p.restore(ref, setOf(Confirm.Restore)))
    }

    @Test fun at34_at35_at39_accounts() {
        val p = engine()
        val id = p.saveAccount(AccountInput("Test Bank", "Bank", 0, d(1, 11, 2025))).id()
        assertEquals("ACC-004", id)
        assertIs<Outcome.Rejected>(p.saveAccount(AccountInput("cash", "Cash", 0, d(1))))
        p.deleteAccount(id, setOf(Confirm.Delete)).id()
        p.entry(EntryType.Expense, eur(5), account = cash, category = groceries).id()
        assertIs<Outcome.Rejected>(p.deleteAccount(cash, setOf(Confirm.Delete)))
        p.saveAccount(AccountInput("Wallet", "Cash", 0, d(1), editId = cash)).id()
        assertEquals("Wallet", p.ledger.value.account(cash)!!.name)
    }

    @Test fun at36_openingDateChange() {
        val p = engine()
        p.entry(EntryType.Income, eur(5), category = salary, date = d(5)).id()
        assertIs<Outcome.Rejected>(p.saveAccount(AccountInput("Main Bank", "Bank", 0, d(10), editId = bank)))
        p.saveAccount(AccountInput("Main Bank", "Bank", eur(1000), d(1), editId = bank)).id()
        assertEquals(eur(1005), p.bal(bank))
    }

    @Test fun at17_inactiveAccountBlocked() {
        val p = engine()
        p.toggleAccountActive(cash, setOf(Confirm.Deactivate)).id()
        assertIs<Outcome.Rejected>(p.entry(EntryType.Expense, eur(5), account = cash, category = groceries))
    }

    @Test fun at37_at38_categories() {
        val p = engine()
        val id = p.saveCategory(CategoryInput("Pets", CategoryType.Expense, "Personal")).id()
        assertEquals("CAT-EXP-020", id)
        assertEquals(20, p.ledger.value.category(id)!!.sortOrder)
        assertIs<Outcome.Rejected>(p.toggleCategoryActive(fees, setOf(Confirm.Deactivate)))
        p.entry(EntryType.Expense, eur(5), category = groceries).id()
        assertIs<Outcome.Rejected>(p.deleteCategory(groceries, setOf(Confirm.Delete)))
        p.deleteCategory(id, setOf(Confirm.Delete)).id()
        // unused category changing type gets a new ID with the matching prefix
        val pets = p.saveCategory(CategoryInput("Pets", CategoryType.Expense)).id()
        assertEquals("CAT-INC-007", p.saveCategory(CategoryInput("Pets", CategoryType.Income, editId = pets)).id())
    }

    @Test fun at48_sharesAddUpTo100() {
        assertEquals(listOf(48, 1, 51), Reports.largestRemainder(listOf(499300, 8500, 520000)))
        assertEquals(100, Reports.largestRemainder(listOf(1, 1, 1)).sum())
    }

    @Test fun at42_at57_dashboardSample() {
        val p = engine()
        p.saveAccount(AccountInput("Main Bank", "Bank", eur(2500), d(1), editId = bank)).id()
        p.entry(EntryType.Income, eur(3000), category = salary, date = d(2)).id()
        p.entry(EntryType.Expense, eur(235), category = groceries, date = d(6)).id()
        p.entry(EntryType.Expense, eur(15), category = transport, date = d(7)).id()
        p.entry(EntryType.Transfer, eur(100), to = savings, fee = eur(2), date = d(8)).id()
        val l = p.ledger.value
        val s = Reports.monthSummary(l, YearMonth(2026, 1))
        assertEquals(eur(3000), s.grossIncome); assertEquals(eur(252), s.grossExpenses); assertEquals(eur(2748), s.netCashFlow)
        val shares = Reports.expensesByCategory(l, YearMonth(2026, 1))
        assertEquals(listOf("Groceries", "Transport", "Transfer fees"), shares.map { it.category.name })
        assertEquals(listOf(93, 6, 1), shares.map { it.percent })
        assertEquals(12, Reports.last12Months(l, YearMonth(2026, 1)).size)
    }

    @Test fun backupRoundTrip() {
        val p = engine()
        p.entry(EntryType.Income, eur(100), category = salary).id()
        val json = p.exportBackup()
        val q = engine()
        q.importBackup(json).id()
        assertEquals(p.ledger.value, q.ledger.value)
        assertIs<Outcome.Rejected>(q.importBackup("{}"))
    }

    @Test fun parsing() {
        assertEquals(123456L, Parse.amount("1.234,56"))
        assertEquals(123456L, Parse.amount("1,234.56"))
        assertEquals(1250L, Parse.amount("12,5"))
        assertEquals(1200L, Parse.amount("12"))
        assertEquals(100000000L, Parse.amount("1.000.000"))
        assertNull(Parse.amount("12.345,678"))
        assertNull(Parse.amount("abc"))
        assertNull(Parse.amount("-5"))
        assertEquals(LocalDate(2026, 3, 15), Parse.date("15.03.2026"))
        assertEquals(LocalDate(2026, 1, 20), Parse.date("20.1.2026."))
        assertNull(Parse.date("31.02.2026"))
        assertEquals("1,234.56", Fmt.money(123456))
        assertEquals("-0.05", Fmt.money(-5))
        assertTrue(Fmt.date(LocalDate(2026, 3, 5)) == "05.03.2026")
    }
}

class PrefsTest {
    @Test fun formatsFollowPrefs() {
        try {
            Fmt.apply(Prefs(dateStyle = DateStyle.YearMonthDay, numberStyle = NumberStyle.DotComma))
            assertEquals("2026-03-05", Fmt.date(LocalDate(2026, 3, 5)))
            assertEquals("1.234,56", Fmt.money(123456))
            assertEquals(LocalDate(2026, 3, 5), Parse.date("2026-03-05"))
            assertEquals(LocalDate(2026, 3, 5), Parse.date("05.03.2026"))
            assertEquals(123400L, Parse.amount("1.234"))
            assertEquals("12,50", Fmt.amountInput(1250))
            Fmt.apply(Prefs(dateStyle = DateStyle.MonthDayYear))
            assertEquals("03/05/2026", Fmt.date(LocalDate(2026, 3, 5)))
            assertEquals(LocalDate(2026, 3, 5), Parse.date("3/5/2026"))
            assertEquals(123400L, Parse.amount("1,234"))
            assertEquals(1250L, Parse.amount("12,5"))
        } finally {
            Fmt.apply(Prefs())
        }
    }

    @Test fun prefsRoundTripAndBadText() {
        val p = Prefs(theme = ThemeMode.Dark, appLock = true, defaultAccountId = "ACC-002", defaultEntryType = EntryType.Income)
        assertEquals(p, Prefs.decode(p.encode()))
        assertEquals(Prefs(), Prefs.decode("not json"))
        assertEquals(Prefs(), Prefs.decode(null))
    }

    @Test fun resetAllData() {
        val p = Pfcs(InMemoryStore(), { LocalDateTime(2026, 1, 1, 9, 0) })
        p.saveEntry(EntryInput(EntryType.Income, LocalDate(2026, 1, 2), 100, "ACC-001", categoryId = "CAT-INC-001"))
        assertIs<Outcome.Ask>(p.resetAll())
        assertIs<Outcome.Done>(p.resetAll(setOf(Confirm.Delete)))
        assertEquals(0, p.ledger.value.transactions.size)
        assertEquals(25, p.ledger.value.categories.size)
    }
}

class I18nTest {
    @Test fun phoneLanguageDecides() {
        assertEquals(Lang.Bosanski, I18n.resolve(AppLanguage.System, "bs-BA"))
        assertEquals(Lang.Hrvatski, I18n.resolve(AppLanguage.System, "hr"))
        assertEquals(Lang.Srpski, I18n.resolve(AppLanguage.System, "sr-Latn"))
        assertEquals(Lang.Srpski, I18n.resolve(AppLanguage.System, "sr-Latn-RS"))
        assertEquals(Lang.SrpskiCirilica, I18n.resolve(AppLanguage.System, "sr-RS"))
        assertEquals(Lang.SrpskiCirilica, I18n.resolve(AppLanguage.System, "sr-Cyrl-BA"))
        assertEquals(Lang.Srpski, I18n.resolve(AppLanguage.System, "me"))
        assertEquals(Lang.English, I18n.resolve(AppLanguage.System, "de"))
        assertEquals(Lang.English, I18n.resolve(AppLanguage.English, "sr"))
        assertEquals(Lang.Srpski, I18n.resolve(AppLanguage.Srpski, "en"))
    }

    @Test fun serbianStartingData() {
        try {
            I18n.lang = Lang.Srpski
            val l = Defaults.ledger(LocalDateTime(2026, 1, 1, 9, 0), Defaults.currencyFor("BA"))
            assertEquals("BAM", l.settings.baseCurrency)
            assertEquals("Tekući račun", l.accounts[0].name)
            assertEquals("Provizije za prenos", l.category(l.settings.transferFeeCategoryId)?.name)
            assertEquals(25, l.categories.size)
            assertEquals("Januar 2026", YearMonth(2026, 1).toString())
        } finally {
            I18n.lang = Lang.English
        }
    }

    @Test fun variantsOfTheBaseText() {
        assertEquals("Sačuvaj budžet", I18n.local("Sačuvaj budžet", Lang.Bosanski))
        assertEquals("Historija", I18n.local("Istorija", Lang.Bosanski))
        assertEquals("Spremi budžet", I18n.local("Sačuvaj budžet", Lang.Hrvatski))
        assertEquals("PRIJENOS", I18n.local("PRENOS", Lang.Hrvatski))
        assertEquals("Siječanj 2026", I18n.local("Januar 2026", Lang.Hrvatski))
        assertEquals("Текући рачун · Љубљана, Џеп, њега", I18n.local("Tekući račun · Ljubljana, Džep, njega", Lang.SrpskiCirilica))
        assertEquals("Износи у EUR, TX-000002, PIN", I18n.local("Iznosi u EUR, TX-000002, PIN", Lang.SrpskiCirilica))
        assertEquals("ПРИХОДИ", I18n.local("PRIHODI", Lang.SrpskiCirilica))
        assertEquals("Mesec, pre, svetla", I18n.local("Mjesec, prije, svijetla", Lang.Srpski))
        assertEquals("Месец", I18n.local("Mjesec", Lang.SrpskiCirilica))
        assertEquals("Mjesec", I18n.local("Mjesec", Lang.Bosanski))
        assertEquals("Realizirano", I18n.local("Realizovano", Lang.Hrvatski))
        assertEquals("GOOGLE DRIVE · На Google Drive-у · Gmail", I18n.local("GOOGLE DRIVE · Na Google Drive-u · Gmail", Lang.SrpskiCirilica))
        assertEquals("са Google Drive-а", I18n.local("sa Google Drive-a", Lang.SrpskiCirilica))
        assertEquals("na Google Drive-u", I18n.local("na Google Drive-u", Lang.Srpski))
        assertEquals("Лична нега, а њега не", I18n.local("Lična njega, a njega ne", Lang.SrpskiCirilica))
        assertEquals("Lična njega", I18n.local("Lična njega", Lang.Bosanski))
        assertEquals("Podešavanja · u Podešavanjima · PODEŠAVANJA", I18n.local("Postavke · u Postavkama · POSTAVKE", Lang.Srpski))
        assertEquals("Подешавања", I18n.local("Postavke", Lang.SrpskiCirilica))
        assertEquals("Postavke", I18n.local("Postavke", Lang.Hrvatski))
        assertEquals("Postavke", I18n.local("Postavke", Lang.Bosanski))
        assertEquals("spremiti i kao datoteku; upisuje sve u datoteku. Ova datoteka", I18n.local("sačuvati i kao fajl; upisuje sve u fajl. Ovaj fajl", Lang.Hrvatski))
        assertEquals("podacima iz ove datoteke", I18n.local("podacima iz ovog fajla", Lang.Hrvatski))
        assertEquals("Otkaži · u skrivenom folderu · budžetu", I18n.local("Otkaži · u skrivenom folderu · budžetu", Lang.Hrvatski))
        assertEquals("na Google Drive-u", I18n.local("na Google Drive-u", Lang.Hrvatski))
        assertEquals("Стање рачуна Shopping Mjesec", I18n.local("Stanje računa " + raw("Shopping Mjesec"), Lang.SrpskiCirilica))
        assertEquals("Balance Shopping", run { I18n.lang = Lang.English; L("Balance " + raw("Shopping"), "x") })
    }

    @Test fun croatianAndCyrillicStartingData() {
        try {
            I18n.lang = Lang.Hrvatski
            var l = Defaults.ledger(LocalDateTime(2026, 1, 1, 9, 0))
            assertEquals("Naknade za prijenos", l.category(l.settings.transferFeeCategoryId)?.name)
            assertEquals("Plaća", l.category("CAT-INC-001")?.name)
            assertEquals("Financije", l.category("CAT-INC-004")?.group)
            I18n.lang = Lang.SrpskiCirilica
            l = Defaults.localize(l, Lang.SrpskiCirilica)
            assertEquals("Плата", l.category("CAT-INC-001")?.name)
            assertEquals("Текући рачун", l.accounts[0].name)
            // Names stored by version 0.7 (ijekavian Cyrillic) are still recognised and become ekavian.
            l = l.copy(categories = l.categories.map { if (it.id == "CAT-EXP-012") it.copy(name = "Дјеца") else it })
            l = Defaults.localize(l, Lang.SrpskiCirilica)
            assertEquals("Деца", l.category("CAT-EXP-012")?.name)
            assertEquals("Лична нега", l.category("CAT-EXP-007")?.name)
            l = Defaults.localize(l, Lang.English)
            assertEquals("Salary", l.category("CAT-INC-001")?.name)
        } finally {
            I18n.lang = Lang.English
        }
    }
}

class LocalizeTest {
    @Test
    fun startingNamesFollowLanguageButCustomNamesStay() {
        I18n.lang = Lang.English
        val now = kotlinx.datetime.LocalDateTime(2026, 12, 8, 10, 0)
        var l = Defaults.ledger(now)
        l = l.copy(categories = l.categories.map { if (it.id == "CAT-EXP-002") it.copy(name = "Struja") else it })
        val sr = Defaults.localize(l, Lang.Srpski)
        kotlin.test.assertEquals("Tekući račun", sr.account("ACC-001")!!.name)
        kotlin.test.assertEquals("Namirnice", sr.categories.first { it.id == "CAT-EXP-004" }.name)
        kotlin.test.assertEquals("Svakodnevno", sr.categories.first { it.id == "CAT-EXP-004" }.group)
        kotlin.test.assertEquals("Struja", sr.categories.first { it.id == "CAT-EXP-002" }.name)
        val back = Defaults.localize(sr, Lang.English)
        kotlin.test.assertEquals("Main Bank", back.account("ACC-001")!!.name)
        kotlin.test.assertEquals("Groceries", back.categories.first { it.id == "CAT-EXP-004" }.name)
    }

    /** A backup saved while the app was in Croatian, restored with the app in English. */
    @Test
    fun restoredBackupFollowsTheAppLanguage() {
        I18n.lang = Lang.English
        val now = kotlinx.datetime.LocalDateTime(2026, 12, 8, 10, 0)
        val p = Pfcs(InMemoryStore(), { now })
        val hr = Defaults.localize(p.ledger.value, Lang.Hrvatski)
        kotlin.test.assertEquals("Naknade za prijenos", hr.category("CAT-EXP-019")!!.name)
        val custom = hr.copy(categories = hr.categories.map { if (it.id == "CAT-EXP-002") it.copy(name = "Struja") else it })
        kotlin.test.assertIs<Outcome.Done>(p.importBackup(Backup.encode(custom)))
        kotlin.test.assertEquals("Transfer fees", p.ledger.value.category("CAT-EXP-019")!!.name)
        kotlin.test.assertEquals("Main Bank", p.ledger.value.account("ACC-001")!!.name)
        kotlin.test.assertEquals("Struja", p.ledger.value.category("CAT-EXP-002")!!.name)
    }
}

class AllocationTest {
    @Test
    fun allocationUsesPlannedIncomeOrIncomeReceived() {
        I18n.lang = Lang.English
        val p = Pfcs(InMemoryStore(), { LocalDateTime(2026, 1, 1, 9, 0) })
        val jan = YearMonth(2026, 1)
        p.saveEntry(EntryInput(EntryType.Income, LocalDate(2026, 1, 2), 250000, "ACC-001", categoryId = "CAT-INC-001"))
        p.saveBudget(jan, mapOf("CAT-EXP-004" to 40000L, "CAT-EXP-001" to 80000L))
        var a = Reports.allocation(Reports.budgetRows(p.ledger.value, jan))
        assertEquals(250000, a.income); assertEquals(false, a.incomeFromPlan)
        assertEquals(120000, a.allocated); assertEquals(130000, a.remaining)
        p.saveBudget(jan, mapOf("CAT-INC-001" to 300000L))
        a = Reports.allocation(Reports.budgetRows(p.ledger.value, jan))
        assertEquals(300000, a.income); assertEquals(true, a.incomeFromPlan); assertEquals(180000, a.remaining)
    }
}

class PlansTest {
    private val now = LocalDateTime(2026, 1, 1, 9, 0)
    private fun d(day: Int, month: Int = 1, year: Int = 2026) = LocalDate(year, month, day)
    private fun Outcome.done() = assertIs<Outcome.Done>(this, (this as? Outcome.Rejected)?.message ?: toString())

    private fun rent(p: Pfcs, day: Int = 31, start: LocalDate = d(1), doneOn: LocalDate? = null) =
        p.saveRecurring(RecurringInput(EntryType.Expense, day, 45000, "ACC-001", categoryId = "CAT-EXP-001", payee = "Stan",
            startDate = start, doneOn = doneOn)).done().id

    @Test fun recurringOccurrencesUseTheMonthsLastDay() {
        val p = Pfcs(InMemoryStore(), { now })
        val id = rent(p)
        val r = p.ledger.value.recurring(id)!!
        assertEquals(d(31), p.nextOccurrence(r))
        assertTrue(p.dueRecurring(d(30)).isEmpty())
        assertEquals(listOf(id to d(31)), p.dueRecurring(d(31)).map { it.first.id to it.second })
        p.enterRecurring(id, d(31)).done()
        assertEquals(1, p.ledger.value.transactions.size)
        assertEquals(45000, p.ledger.value.transactions.single().amount)
        // February has 28 days in 2026
        assertEquals(d(28, 2), p.nextOccurrence(p.ledger.value.recurring(id)!!))
        p.skipRecurring(id, d(28, 2)).done()
        assertEquals(d(31, 3), p.nextOccurrence(p.ledger.value.recurring(id)!!))
        assertEquals(1, p.ledger.value.transactions.size)
    }

    @Test fun recurringFromAnEntryStartsNextMonth() {
        val p = Pfcs(InMemoryStore(), { now })
        val id = rent(p, day = 5, start = d(5), doneOn = d(5))
        assertTrue(p.dueRecurring(d(20)).isEmpty())
        assertEquals(d(5, 2), p.dueRecurring(d(6, 2)).single().second)
        // Months not opened in the app come one at a time, oldest first.
        assertEquals(d(5, 2), p.dueRecurring(d(10, 4)).single().second)
        p.markRecurringDone(id, d(5, 2))
        assertEquals(d(5, 3), p.dueRecurring(d(10, 4)).single().second)
    }

    @Test fun recurringChecksAndPause() {
        val p = Pfcs(InMemoryStore(), { now })
        assertIs<Outcome.Rejected>(p.saveRecurring(RecurringInput(EntryType.Expense, 5, 100, "ACC-001", categoryId = "CAT-INC-001", startDate = d(1))))
        assertIs<Outcome.Rejected>(p.saveRecurring(RecurringInput(EntryType.Expense, 32, 100, "ACC-001", categoryId = "CAT-EXP-001", startDate = d(1))))
        assertIs<Outcome.Rejected>(p.saveRecurring(RecurringInput(EntryType.Transfer, 5, 100, "ACC-001", "ACC-001", startDate = d(1))))
        val tr = p.saveRecurring(RecurringInput(EntryType.Transfer, 10, 20000, "ACC-001", "ACC-003", startDate = d(1))).done().id
        p.toggleRecurring(tr, d(2)).done()
        assertTrue(p.dueRecurring(d(1, 3)).isEmpty())
        // Resuming does not bring back the months in between.
        p.toggleRecurring(tr, d(20, 3)).done()
        assertEquals(d(10, 4), p.dueRecurring(d(10, 4)).single().second)
        p.enterRecurring(tr, d(10, 4)).done()
        assertEquals(1, p.ledger.value.transfers.size)
        // An account used by a recurring entry cannot be deleted
        val acc = p.saveAccount(AccountInput("Extra", "Bank", 0, d(1))).done().id
        p.saveRecurring(RecurringInput(EntryType.Income, 1, 100, acc, categoryId = "CAT-INC-001", startDate = d(1))).done()
        assertIs<Outcome.Rejected>(p.deleteAccount(acc, setOf(Confirm.Delete)))
        assertIs<Outcome.Ask>(p.deleteRecurring(tr))
        p.deleteRecurring(tr, setOf(Confirm.Delete)).done()
        assertEquals(1, p.ledger.value.recurring.size)
    }

    @Test fun goals() {
        val p = Pfcs(InMemoryStore(), { now })
        assertIs<Outcome.Rejected>(p.saveGoal(GoalInput("", 1000)))
        val sea = p.saveGoal(GoalInput("More", 150000, deadline = d(31, 7))).done().id
        p.addToGoal(sea, 30000).done()
        val g = p.ledger.value.goal(sea)!!
        assertEquals(30000, Reports.goalProgress(p.ledger.value, g))
        // Jan..Jul = 7 months for 1200 EUR left
        assertEquals(17143, Reports.goalMonthly(p.ledger.value, g, d(19)))
        assertIs<Outcome.Rejected>(p.addToGoal(sea, -40000))
        // A goal that follows an account
        val car = p.saveGoal(GoalInput("Auto", 500000, accountId = "ACC-003")).done().id
        p.saveEntry(EntryInput(EntryType.Transfer, d(5), 100000, "ACC-001", "ACC-003")).let { assertIs<Outcome.Done>(it) }
        assertEquals(100000, Reports.goalProgress(p.ledger.value, p.ledger.value.goal(car)!!))
        assertIs<Outcome.Rejected>(p.addToGoal(car, 100))
        p.deleteGoal(car, setOf(Confirm.Delete)).done()
        assertEquals(listOf(sea), p.ledger.value.goals.map { it.id })
        // in the backup
        val back = Backup.decode(Backup.encode(p.ledger.value))
        assertEquals(p.ledger.value.goals, back.goals)
        assertTrue(Backup.validate(back).isEmpty())
        // an old backup without the new lists still loads
        val old = Backup.encode(p.ledger.value.copy(goals = emptyList())).replace("\"goals\": [],", "").replace("\"recurring\": [],", "")
        assertEquals(emptyList(), Backup.decode(old).goals)
    }

    @Test fun payeeHintsAndSearch() {
        val p = Pfcs(InMemoryStore(), { now })
        p.saveEntry(EntryInput(EntryType.Expense, d(3), 2000, "ACC-001", categoryId = "CAT-EXP-008", payee = "Konzum")).let { assertIs<Outcome.Done>(it) }
        p.saveEntry(EntryInput(EntryType.Expense, d(4), 2350, "ACC-001", categoryId = "CAT-EXP-004", payee = "konzum ", notes = "mlijeko")).let { assertIs<Outcome.Done>(it) }
        p.saveEntry(EntryInput(EntryType.Income, d(4), 100000, "ACC-001", categoryId = "CAT-INC-001", payee = "Firma")).let { assertIs<Outcome.Done>(it) }
        val hints = Reports.payeeHints(p.ledger.value, EntryType.Expense)
        assertEquals(listOf(PayeeHint("konzum", "CAT-EXP-004")), hints)
        assertEquals(listOf("Firma"), Reports.payeeHints(p.ledger.value, EntryType.Income).map { it.name })
    }
}

/** A budget month that starts on another day than the 1st (Settings.monthStartDay, e.g. payday). */
class MonthStartTest {
    private val now = LocalDateTime(2026, 1, 1, 9, 0)
    private fun d(day: Int, month: Int = 1, year: Int = 2027) = LocalDate(year, month, day)
    private fun Outcome.done() = assertIs<Outcome.Done>(this, (this as? Outcome.Rejected)?.message ?: toString())

    @Test fun periodDays() {
        val jan = YearMonth(2027, 1)
        assertEquals(d(1)..d(31), jan.range(1))
        assertEquals(d(5)..d(4, 2), jan.range(5))
        assertEquals(d(28, 12, 2026)..d(27), YearMonth(2026, 12).range(28))
        assertEquals(LocalDate(2028, 2, 29), YearMonth(2028, 2).last(1))
        assertEquals(LocalDate(2028, 3, 9), YearMonth(2028, 2).last(10))
        assertEquals(jan, YearMonth.of(d(5), 5))
        assertEquals(jan, YearMonth.of(d(4, 2), 5))
        assertEquals(YearMonth(2026, 12), YearMonth.of(d(4), 5))
        assertEquals(jan, YearMonth.of(d(1), 1))
    }

    @Test fun reportsCountByTheBudgetMonth() {
        val p = Pfcs(InMemoryStore(), { now })
        p.saveSettings("EUR", "CAT-EXP-019", 5).done()
        assertEquals(5, p.ledger.value.settings.monthStartDay)
        fun add(type: EntryType, day: LocalDate, amount: Long, cat: String? = null, to: String? = null, fee: Long? = null) =
            p.saveEntry(EntryInput(type, day, amount, "ACC-001", to, cat, null, fee)).done()
        add(EntryType.Income, d(4), 100000, "CAT-INC-001")     // still December
        add(EntryType.Income, d(5), 200000, "CAT-INC-001")     // payday: January
        add(EntryType.Expense, d(4, 2), 5000, "CAT-EXP-004")   // last day of January
        add(EntryType.Expense, d(5, 2), 7000, "CAT-EXP-004")   // February
        add(EntryType.Transfer, d(20), 10000, to = "ACC-003", fee = 100)
        val l = p.ledger.value
        val jan = Reports.monthSummary(l, YearMonth(2027, 1))
        assertEquals(200000, jan.grossIncome)
        assertEquals(5100, jan.grossExpenses)
        assertEquals(100000, Reports.monthSummary(l, YearMonth(2026, 12)).grossIncome)
        assertEquals(5000, Reports.actual(l, l.category("CAT-EXP-004")!!, YearMonth(2027, 1)))
        assertEquals(100, Reports.actual(l, l.category("CAT-EXP-019")!!, YearMonth(2027, 1)))
        assertEquals(7000, Reports.actual(l, l.category("CAT-EXP-004")!!, YearMonth(2027, 2)))
        assertEquals(YearMonth(2026, 12), l.periodOf(d(4)))
        // Back to the 1st: calendar months again
        p.saveSettings("EUR", "CAT-EXP-019", 1).done()
        assertEquals(300000, Reports.monthSummary(p.ledger.value, YearMonth(2027, 1)).grossIncome)
    }

    @Test fun settingChecksAndBackup() {
        val p = Pfcs(InMemoryStore(), { now })
        assertIs<Outcome.Rejected>(p.saveSettings("EUR", "CAT-EXP-019", 0))
        assertIs<Outcome.Rejected>(p.saveSettings("EUR", "CAT-EXP-019", 29))
        val done = p.saveSettings("EUR", "CAT-EXP-019", 5).done()
        assertTrue("1 -> 5" in done.message)
        assertIs<Outcome.Rejected>(p.saveSettings("EUR", "CAT-EXP-019", 5)) // no changes
        // keeps the day when only another setting changes
        p.saveSettings("BAM", "CAT-EXP-019").done()
        assertEquals(5, p.ledger.value.settings.monthStartDay)
        val back = Backup.decode(Backup.encode(p.ledger.value))
        assertEquals(5, back.settings.monthStartDay)
        assertTrue(Backup.validate(back).isEmpty())
        // an old backup without the field starts months on the 1st
        val old = Backup.encode(p.ledger.value).replace(Regex(",\\s*\"monthStartDay\": 5"), "")
        assertEquals(1, Backup.decode(old).settings.monthStartDay)
    }

    @Test fun goalMonthsFollowTheBudgetMonth() {
        val p = Pfcs(InMemoryStore(), { now })
        p.saveSettings("EUR", "CAT-EXP-019", 5).done()
        val id = p.saveGoal(GoalInput("More", 120000, deadline = d(31, 3))).done().id
        val g = p.ledger.value.goal(id)!!
        // 2 Jan is still December's budget month: Dec, Jan, Feb, Mar = 4 months
        assertEquals(30000, Reports.goalMonthly(p.ledger.value, g, d(2)))
        assertEquals(40000, Reports.goalMonthly(p.ledger.value, g, d(10)))
    }
}
