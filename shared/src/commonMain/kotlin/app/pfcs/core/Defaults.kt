package app.pfcs.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The starting data of PFCS 1.0: EUR, three accounts at 0 and 25 categories. */
object Defaults {
    val ACCOUNT_TYPES = listOf("Bank", "Cash", "Savings", "Credit card", "Investment", "Other")

    val CURRENCIES = listOf(
        "EUR" to "Euro", "BAM" to "Convertible mark", "RSD" to "Serbian dinar",
        "MKD" to "Macedonian denar", "CHF" to "Swiss franc", "GBP" to "British pound", "USD" to "US dollar",
        "HUF" to "Hungarian forint", "PLN" to "Polish zloty", "CZK" to "Czech koruna", "SEK" to "Swedish krona",
        "NOK" to "Norwegian krone", "DKK" to "Danish krone", "RON" to "Romanian leu", "BGN" to "Bulgarian lev",
        "TRY" to "Turkish lira", "CAD" to "Canadian dollar", "AUD" to "Australian dollar", "JPY" to "Japanese yen",
    )

    /** No longer offered (Croatia uses the euro since 2023), but still named if a ledger already uses it. */
    private val RETIRED = listOf("HRK" to "Croatian kuna")

    private val CURRENCY_SR = mapOf(
        "EUR" to "Evro", "BAM" to "Konvertibilna marka", "RSD" to "Srpski dinar", "HRK" to "Hrvatska kuna",
        "MKD" to "Makedonski denar", "CHF" to "Švajcarski franak", "GBP" to "Britanska funta", "USD" to "Američki dolar",
        "HUF" to "Mađarska forinta", "PLN" to "Poljski zlot", "CZK" to "Češka kruna", "SEK" to "Švedska kruna",
        "NOK" to "Norveška kruna", "DKK" to "Danska kruna", "RON" to "Rumunski lej", "BGN" to "Bugarski lev",
        "TRY" to "Turska lira", "CAD" to "Kanadski dolar", "AUD" to "Australijski dolar", "JPY" to "Japanski jen",
    )

    fun currencyName(code: String): String =
        (if (I18n.lang.local) CURRENCY_SR[code]?.let { I18n.local(it) } else null) ?: (CURRENCIES + RETIRED).firstOrNull { it.first == code }?.second ?: code

    private val INCOME_SR = listOf(
        "Plata" to "Posao", "Bonus" to "Posao", "Dodatni prihod" to "Posao",
        "Kamate i dividende" to "Finansije", "Primljeni pokloni" to "Ostalo", "Ostali prihodi" to "Ostalo",
    )
    private val EXPENSE_SR = listOf(
        "Stanarina ili kredit za stan" to "Dom", "Režije" to "Dom", "Telefon i internet" to "Dom",
        "Namirnice" to "Svakodnevno", "Restorani i kafići" to "Svakodnevno", "Odjeća i obuća" to "Svakodnevno",
        "Lična njega" to "Svakodnevno", "Prevoz" to "Prevoz", "Automobil" to "Prevoz", "Zdravlje" to "Zdravlje",
        "Osiguranje" to "Finansije", "Djeca" to "Porodica", "Obrazovanje" to "Porodica", "Zabava" to "Slobodno vrijeme",
        "Putovanja" to "Slobodno vrijeme", "Pretplate" to "Slobodno vrijeme", "Pokloni i donacije" to "Ostalo",
        "Ostali troškovi" to "Ostalo", "Provizije za prenos" to "Finansije",
    )

    /** Starting currency from the phone's country; EUR when unknown. */
    fun currencyFor(country: String): String = when (country.uppercase()) {
        "BA" -> "BAM"
        "RS" -> "RSD"
        "MK" -> "MKD"
        "CH" -> "CHF"
        "GB" -> "GBP"
        "US" -> "USD"
        else -> "EUR"
    }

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

    private val ACCOUNTS = listOf("Main Bank", "Cash", "Savings")
    private val ACCOUNTS_SR = listOf("Tekući račun", "Gotovina", "Štednja")

    private fun idx(id: String, prefix: String): Int? = id.removePrefix(prefix).takeIf { id.startsWith(prefix) }?.toIntOrNull()?.minus(1)

    /**
     * The starting accounts and categories in the given language. Only records that still carry a starting
     * name (in either language) are renamed, so names the person typed are never touched.
     */
    fun localize(l: Ledger, lang: Lang): Ledger {
        fun pick(en: String, srName: String) = if (lang.local) I18n.local(srName, lang) else en
        // A starting name in any of the app's languages.
        // Also the forms earlier versions stored: the ijekavian base text and its Cyrillic (version 0.7).
        fun known(name: String, en: String, srName: String) = name == en || name == srName || name == Cyrillic.of(srName) ||
            Lang.entries.any { it.local && I18n.local(srName, it) == name }
        val accounts = l.accounts.map { a ->
            val i = idx(a.id, "ACC-") ?: return@map a
            val en = ACCOUNTS.getOrNull(i) ?: return@map a
            val s = ACCOUNTS_SR[i]
            val want = pick(en, s)
            val taken = l.accounts.any { it.id != a.id && it.name.equals(want, ignoreCase = true) }
            if (known(a.name, en, s) && !taken) a.copy(name = want) else a
        }
        val categories = l.categories.map { c ->
            val (enList, srList, prefix) = if (c.type == CategoryType.Income) Triple(INCOME, INCOME_SR, "CAT-INC-")
                else Triple(EXPENSE, EXPENSE_SR, "CAT-EXP-")
            val i = idx(c.id, prefix) ?: return@map c
            val (en, enGroup) = enList.getOrNull(i) ?: return@map c
            val (s, srGroup) = srList[i]
            var out = c
            val want = pick(en, s)
            val taken = l.categories.any { it.id != c.id && it.type == c.type && it.name.equals(want, ignoreCase = true) }
            if (known(c.name, en, s) && !taken) out = out.copy(name = want)
            if (known(c.group, enGroup, srGroup)) out = out.copy(group = pick(enGroup, srGroup))
            out
        }
        return l.copy(accounts = accounts, categories = categories)
    }

    /** Accounts open on the first day of the current month, so entries can start right away. */
    fun ledger(now: LocalDateTime, currency: String = "EUR"): Ledger {
        val sr = I18n.lang.local
        val opening = LocalDate(now.year, now.monthNumber, 1)
        val accounts = (if (sr) listOf("Tekući račun" to "Bank", "Gotovina" to "Cash", "Štednja" to "Savings")
            else listOf("Main Bank" to "Bank", "Cash" to "Cash", "Savings" to "Savings")).mapIndexed { i, (n, t) ->
            Account("ACC-" + (i + 1).toString().padStart(3, '0'), I18n.local(n), t, 0, opening, createdAt = now, updatedAt = now)
        }
        val cats = (if (sr) INCOME_SR else INCOME).mapIndexed { i, (n, g) ->
            Category("CAT-INC-" + (i + 1).toString().padStart(3, '0'), I18n.local(n), CategoryType.Income, I18n.local(g), i + 1, true, now)
        } + (if (sr) EXPENSE_SR else EXPENSE).mapIndexed { i, (n, g) ->
            Category("CAT-EXP-" + (i + 1).toString().padStart(3, '0'), I18n.local(n), CategoryType.Expense, I18n.local(g), i + 1, true, now)
        }
        return Ledger(accounts = accounts, categories = cats, settings = Settings(currency, "CAT-EXP-019"))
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
        dupes("Recurring", l.recurring.map { it.id })
        dupes("Goal", l.goals.map { it.id })
        for (r in l.recurring) {
            if (r.accountId !in acc) p += "${r.id}: unknown account ${r.accountId}"
            if (r.toAccountId != null && r.toAccountId !in acc) p += "${r.id}: unknown account ${r.toAccountId}"
            if (r.categoryId != null && r.categoryId !in cat) p += "${r.id}: unknown category ${r.categoryId}"
        }
        for (g in l.goals) if (g.accountId != null && g.accountId !in acc) p += "${g.id}: unknown account ${g.accountId}"
        if (cat[l.settings.transferFeeCategoryId]?.type != CategoryType.Expense) p += "Transfer fee category must be an Expense category"
        if (l.settings.monthStartDay !in 1..28) p += "Month start day must be 1 to 28"
        return p.take(20)
    }
}
