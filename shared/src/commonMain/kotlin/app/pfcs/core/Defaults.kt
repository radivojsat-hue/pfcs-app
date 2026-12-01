package app.pfcs.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The starting data of PFCS 1.0: EUR, three accounts at 0 and 25 categories. */
object Defaults {
    val ACCOUNT_TYPES = listOf("Bank", "Cash", "Savings", "Credit card", "Investment", "Other")

    val CURRENCIES = listOf(
        "EUR" to "Euro", "BAM" to "Convertible mark", "RSD" to "Serbian dinar", "HRK" to "Croatian kuna",
        "MKD" to "Macedonian denar", "CHF" to "Swiss franc", "GBP" to "British pound", "USD" to "US dollar",
        "HUF" to "Hungarian forint", "PLN" to "Polish zloty", "CZK" to "Czech koruna", "SEK" to "Swedish krona",
        "NOK" to "Norwegian krone", "DKK" to "Danish krone", "RON" to "Romanian leu", "BGN" to "Bulgarian lev",
        "TRY" to "Turkish lira", "CAD" to "Canadian dollar", "AUD" to "Australian dollar", "JPY" to "Japanese yen",
    )

    private val INCOME = listOf(
        "Salary" to "Work", "Bonus" to "Work", "Side income" to "Work",
        "Interest and dividends" to "Finance", "Gifts received" to "Other", "Other income" to "Other",
    )
    private val EXPENSE = listOf(
        "Rent or mortgage" to "Home", "Utilities" to "Home", "Phone and internet" to "Home",
        "Groceries" to "Living", "Eating out" to "Living", "Clothing" to "Living", "Personal care" to "Living",
        "Transport" to "Transport", "Car" to "Transport", "Health" to "Health", "Insurance" to "Finance",
        "Children" to "Family", "Education" to "Family", "Entertainment" to "Leisure", "Travel" to "Leisure",
        "Subscriptions" to "Leisure", "Gifts and donations" to "Other", "Other expenses" to "Other",
        "Transfer fees" to "Finance",
    )

    /** Accounts open on the first day of the current month, so entries can start right away. */
    fun ledger(now: LocalDateTime): Ledger {
        val opening = LocalDate(now.year, now.monthNumber, 1)
        val accounts = listOf("Main Bank" to "Bank", "Cash" to "Cash", "Savings" to "Savings").mapIndexed { i, (n, t) ->
            Account("ACC-" + (i + 1).toString().padStart(3, '0'), n, t, 0, opening, createdAt = now, updatedAt = now)
        }
        val cats = INCOME.mapIndexed { i, (n, g) ->
            Category("CAT-INC-" + (i + 1).toString().padStart(3, '0'), n, CategoryType.Income, g, i + 1, true, now)
        } + EXPENSE.mapIndexed { i, (n, g) ->
            Category("CAT-EXP-" + (i + 1).toString().padStart(3, '0'), n, CategoryType.Expense, g, i + 1, true, now)
        }
        return Ledger(accounts = accounts, categories = cats, settings = Settings("EUR", "CAT-EXP-019"))
    }
}

/** Backup file: the whole ledger as JSON, with a format marker and version. */
object Backup {
    @Serializable
    private data class File(val format: String = FORMAT, val version: Int = 1, val ledger: Ledger)

    private const val FORMAT = "PFCS backup"
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(ledger: Ledger): String = json.encodeToString(File.serializer(), File(ledger = ledger))

    fun decode(text: String): Ledger {
        val f = json.decodeFromString(File.serializer(), text)
        require(f.format == FORMAT) { "unknown format '${f.format}'" }
        return f.ledger
    }

    /** Checks that every reference points to an existing record, so a broken file is never restored. */
    fun validate(l: Ledger): List<String> {
        val p = mutableListOf<String>()
        fun dupes(name: String, ids: List<String>) {
            ids.groupBy { it.uppercase() }.filter { it.value.size > 1 }.keys.forEach { p += "$name ID $it appears more than once" }
        }
        dupes("Account", l.accounts.map { it.id })
        dupes("Category", l.categories.map { it.id })
        dupes("Transaction", l.transactions.map { it.id })
        dupes("Transfer", l.transfers.map { it.id })
        dupes("Budget", l.budget.map { it.id })
        val acc = l.accounts.map { it.id }.toSet()
        val cat = l.categories.associateBy { it.id }
        for (t in l.transactions) {
            if (t.accountId !in acc) p += "${t.id}: unknown account ${t.accountId}"
            if (t.categoryId !in cat) p += "${t.id}: unknown category ${t.categoryId}"
            if (t.amount <= 0) p += "${t.id}: amount must be greater than zero"
            if (t.relatedId != null && l.transaction(t.relatedId)?.type != TxType.Expense) p += "${t.id}: related expense ${t.relatedId} not found"
        }
        for (t in l.transfers) {
            if (t.fromAccountId !in acc) p += "${t.id}: unknown account ${t.fromAccountId}"
            if (t.toAccountId !in acc) p += "${t.id}: unknown account ${t.toAccountId}"
            if (t.amount <= 0) p += "${t.id}: amount must be greater than zero"
            if (t.fee > 0 && t.feeCategoryId !in cat) p += "${t.id}: unknown fee category ${t.feeCategoryId}"
        }
        for (b in l.budget) if (b.categoryId !in cat) p += "${b.id}: unknown category ${b.categoryId}"
        if (cat[l.settings.transferFeeCategoryId]?.type != CategoryType.Expense) p += "Transfer fee category must be an Expense category"
        return p.take(20)
    }
}
