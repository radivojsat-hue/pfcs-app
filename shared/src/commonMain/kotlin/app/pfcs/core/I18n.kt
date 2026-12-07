package app.pfcs.core

import kotlinx.serialization.Serializable

/** Languages of the app. English is the fallback for every phone language that is not listed. */
enum class Lang { English, Srpski }

/** Language choice in Settings. System follows the phone (or the Android 13+ per-app language). */
@Serializable
enum class AppLanguage { System, English, Srpski }

object I18n {
    /** Set from the preferences at start and whenever the choice changes. */
    var lang: Lang = Lang.English

    /** Phone languages that get the Serbian translation (Serbian, Bosnian, Croatian, Montenegrin, Serbo-Croatian). */
    private val SERBIAN = setOf("sr", "bs", "hr", "me", "cnr", "sh")

    fun resolve(choice: AppLanguage, phoneLanguage: String): Lang = when (choice) {
        AppLanguage.English -> Lang.English
        AppLanguage.Srpski -> Lang.Srpski
        AppLanguage.System -> if (phoneLanguage.lowercase().substringBefore('-').substringBefore('_') in SERBIAN) Lang.Srpski else Lang.English
    }
}

/** The text for the current language: English or Serbian (ijekavian, Latin script). */
fun L(en: String, sr: String): String = if (I18n.lang == Lang.Srpski) sr else en

fun EntryType.label() = when (this) {
    EntryType.Income -> L("Income", "Prihod")
    EntryType.Expense -> L("Expense", "Trošak")
    EntryType.Refund -> L("Refund", "Povrat")
    EntryType.Transfer -> L("Transfer", "Prenos")
}

fun TxType.label() = EntryType.valueOf(name).label()

fun CategoryType.label() = when (this) {
    CategoryType.Income -> L("Income", "Prihod")
    CategoryType.Expense -> L("Expense", "Trošak")
}

fun BudgetStatus.label() = when (this) {
    BudgetStatus.NotBudgeted -> L("Not budgeted", "Nije planirano")
    BudgetStatus.WithinBudget -> L("Within budget", "U okviru plana")
    BudgetStatus.OverBudget -> L("Over budget", "Preko plana")
    BudgetStatus.OnOrAbovePlan -> L("On or above plan", "Prema planu ili više")
    BudgetStatus.BelowPlan -> L("Below plan", "Ispod plana")
}

fun ThemeMode.label() = when (this) {
    ThemeMode.System -> L("System", "Sistem")
    ThemeMode.Light -> L("Light", "Svijetla")
    ThemeMode.Dark -> L("Dark", "Tamna")
}

fun AppLanguage.label() = when (this) {
    AppLanguage.System -> L("Phone language", "Jezik telefona")
    AppLanguage.English -> "English"
    AppLanguage.Srpski -> "Srpski"
}

/** Account types stored as text; the English value is stored, the label is shown. */
fun accountTypeLabel(type: String) = when (type) {
    "Bank" -> L("Bank", "Banka")
    "Cash" -> L("Cash", "Gotovina")
    "Savings" -> L("Savings", "Štednja")
    "Credit card" -> L("Credit card", "Kreditna kartica")
    "Investment" -> L("Investment", "Investicije")
    "Other" -> L("Other", "Ostalo")
    else -> type
}

/** "is" / "are" free count words: 1 zapis, 2 zapisa, 5 zapisa. */
fun srCount(n: Int, one: String, few: String, many: String): String {
    val d = n % 10
    val dd = n % 100
    return "$n " + when {
        d == 1 && dd != 11 -> one
        d in 2..4 && dd !in 12..14 -> few
        else -> many
    }
}
