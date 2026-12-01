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
        val reloaded = Pfcs(SqlStore(driver), { now })
        assertEquals(p.ledger.value, reloaded.ledger.value)
    }
}
