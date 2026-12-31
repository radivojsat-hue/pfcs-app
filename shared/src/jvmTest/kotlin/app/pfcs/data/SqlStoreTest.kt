package app.pfcs.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.pfcs.core.Confirm
import app.pfcs.core.EntryInput
import app.pfcs.core.EntryType
import app.pfcs.core.Outcome
import app.pfcs.core.Pfcs
import app.pfcs.core.YearMonth
import app.pfcs.db.PfcsDatabase
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SqlStoreTest {
    @Test fun savesAndReloads() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        PfcsDatabase.Schema.create(driver)
        val now = LocalDateTime(2026, 1, 1, 9, 0)
        val p = Pfcs(SqlStore(driver), { now })
        val d = LocalDate(2026, 1, 5)
        assertIs<Outcome.Done>(p.saveEntry(EntryInput(EntryType.Income, d, 100000, "ACC-001", categoryId = "CAT-INC-001")))
        val exp = p.saveEntry(EntryInput(EntryType.Expense, d, 5000, "ACC-001", categoryId = "CAT-EXP-004")) as Outcome.Done
        assertIs<Outcome.Done>(p.saveEntry(EntryInput(EntryType.Refund, d, 1000, "ACC-001", relatedExpenseId = exp.id)))
        assertIs<Outcome.Done>(p.saveEntry(EntryInput(EntryType.Transfer, d, 2000, "ACC-001", "ACC-003", fee = 100)))
        assertIs<Outcome.Done>(p.saveBudget(YearMonth(2026, 1), mapOf("CAT-EXP-004" to 20000L)))
        assertIs<Outcome.Done>(p.void(exp.id, setOf(Confirm.Void)).let { if (it is Outcome.Rejected) p.saveBudget(YearMonth(2026,2), mapOf("CAT-EXP-004" to 1L)) else it })
        assertIs<Outcome.Done>(p.saveRecurring(app.pfcs.core.RecurringInput(EntryType.Expense, 31, 45000, "ACC-001", categoryId = "CAT-EXP-001",
            payee = "Stan", startDate = d)))
        assertIs<Outcome.Done>(p.saveGoal(app.pfcs.core.GoalInput("More", 150000, 2000, deadline = LocalDate(2026, 7, 31))))
        assertIs<Outcome.Done>(p.saveSettings("EUR", "CAT-EXP-019", monthStartDay = 5))
        val reloaded = Pfcs(SqlStore(driver), { now })
        assertEquals(p.ledger.value, reloaded.ledger.value)
        assertEquals(5, reloaded.ledger.value.settings.monthStartDay)
    }

    /** A phone with the database of version 0.8 (no recurring or goal tables) gets them added and keeps its data. */
    @Test fun upgradesOldDatabase() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        PfcsDatabase.Schema.create(driver)
        val now = LocalDateTime(2026, 1, 1, 9, 0)
        val before = Pfcs(SqlStore(driver), { now })
        assertIs<Outcome.Done>(before.saveEntry(EntryInput(EntryType.Income, LocalDate(2026, 1, 5), 100000, "ACC-001", categoryId = "CAT-INC-001")))
        driver.execute(null, "DROP TABLE recurring", 0)
        driver.execute(null, "DROP TABLE goal", 0)
        assertEquals(2L, PfcsDatabase.Schema.version)
        PfcsDatabase.Schema.migrate(driver, 1, 2)
        val p = Pfcs(SqlStore(driver), { now })
        assertEquals(before.ledger.value, p.ledger.value)
        assertIs<Outcome.Done>(p.saveGoal(app.pfcs.core.GoalInput("More", 150000)))
        assertEquals(1, Pfcs(SqlStore(driver), { now }).ledger.value.goals.size)
    }
}
