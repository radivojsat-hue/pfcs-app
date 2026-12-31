package app.pfcs.core

import kotlinx.serialization.Serializable

/**
 * Languages of the app. English is the fallback for every phone language that is not listed.
 * The local languages share one base text (Serbian, ijekavian, Latin script); Bosnian and Croatian
 * change the words that differ, and Serbian Cyrillic is the Latin text transliterated.
 */
enum class Lang {
    English, Srpski, SrpskiCirilica, Bosanski, Hrvatski;

    /** Any of the local languages (not English). */
    val local: Boolean get() = this != English
}

/** Language choice in Settings. System follows the phone (or the Android 13+ per-app language). */
@Serializable
enum class AppLanguage { System, English, Bosanski, Hrvatski, Srpski, SrpskiCirilica }

object I18n {
    /** Set from the preferences at start and whenever the choice changes. */
    var lang: Lang = Lang.English

    /**
     * [phoneLanguage] is a language tag such as "bs", "hr-HR", "sr-Latn-RS" or "sr-RS".
     * A Serbian phone without the Latin script gets Cyrillic, as Android shows it.
     */
    fun resolve(choice: AppLanguage, phoneLanguage: String): Lang = when (choice) {
        AppLanguage.English -> Lang.English
        AppLanguage.Srpski -> Lang.Srpski
        AppLanguage.SrpskiCirilica -> Lang.SrpskiCirilica
        AppLanguage.Bosanski -> Lang.Bosanski
        AppLanguage.Hrvatski -> Lang.Hrvatski
        AppLanguage.System -> {
            val parts = phoneLanguage.lowercase().replace('_', '-').split('-', '#').filter { it.isNotEmpty() }
            when (parts.firstOrNull()) {
                "bs" -> Lang.Bosanski
                "hr" -> Lang.Hrvatski
                "sr" -> if ("latn" in parts) Lang.Srpski else Lang.SrpskiCirilica
                "me", "cnr", "sh" -> Lang.Srpski
                else -> Lang.English
            }
        }
    }

    /** The choice in Settings that matches a resolved language. */
    fun choiceFor(lang: Lang): AppLanguage = when (lang) {
        Lang.English -> AppLanguage.English
        Lang.Srpski -> AppLanguage.Srpski
        Lang.SrpskiCirilica -> AppLanguage.SrpskiCirilica
        Lang.Bosanski -> AppLanguage.Bosanski
        Lang.Hrvatski -> AppLanguage.Hrvatski
    }

    private val cache = HashMap<Pair<Lang, String>, String>()

    /** The base local text (Serbian Latin) in [lang]. Parts marked with [raw] stay exactly as written. */
    fun local(sr: String, lang: Lang = this.lang): String {
        if (RAW_START !in sr) return localPlain(sr, lang)
        val out = StringBuilder()
        var i = 0
        while (i < sr.length) {
            val start = sr.indexOf(RAW_START, i)
            if (start < 0) { out.append(localPlain(sr.substring(i), lang)); break }
            out.append(localPlain(sr.substring(i, start), lang))
            val end = sr.indexOf(RAW_END, start + 1).let { if (it < 0) sr.length else it }
            out.append(sr, start + 1, end)
            i = end + 1
        }
        return out.toString()
    }

    private fun localPlain(sr: String, lang: Lang): String = when (lang) {
        Lang.English -> sr
        else -> {
            if (cache.size > 4000) cache.clear()
            cache.getOrPut(lang to sr) {
                when (lang) {
                    Lang.Bosanski -> Words.replace(sr, Words.BOSNIAN)
                    Lang.Hrvatski -> Words.croatian(sr)
                    Lang.Srpski -> Words.ekavian(sr)
                    else -> Cyrillic.of(Words.ekavian(sr))
                }
            }
        }
    }
}

/** The text for the current language: English, or the local base text (Serbian ijekavian, Latin script). */
fun L(en: String, sr: String): String = if (I18n.lang.local) I18n.local(sr) else stripRaw(en)

internal const val RAW_START = '\uE000'
internal const val RAW_END = '\uE001'

/** Marks a name the person typed (an account, a category), so it is never translated or written in Cyrillic. */
fun raw(text: String): String = "$RAW_START$text$RAW_END"

internal fun stripRaw(text: String): String =
    if (RAW_START in text) text.replace(RAW_START.toString(), "").replace(RAW_END.toString(), "") else text

/** Word swaps from the Serbian base text; capitals are kept as written. */
internal object Words {
    private val WORD = Regex("[\\p{L}]+")

    fun replace(text: String, dict: Map<String, String>): String = WORD.replace(text) { m ->
        val w = m.value
        val to = dict[w.lowercase()] ?: return@replace w
        when {
            w.length > 1 && w == w.uppercase() -> to.uppercase()
            w[0].isUpperCase() -> to.replaceFirstChar { it.uppercase() }
            else -> to
        }
    }

    val BOSNIAN = mapOf(
        "istorija" to "historija", "istorije" to "historije", "istoriji" to "historiji", "istoriju" to "historiju",
        "švajcarski" to "švicarski", "jun" to "juni", "jul" to "juli", "avgust" to "august",
        "opciono" to "opcionalno", "evro" to "euro",
    )

    /** Phrases where a word changes only together with its neighbour ("njega" alone is the pronoun). */
    private val EKAVIAN_PHRASES = listOf(Regex("(?i)\\b(lična|lićna) (n)(j)(ega)\\b"))

    fun ekavian(text: String): String {
        var t = text
        for (r in EKAVIAN_PHRASES) t = r.replace(t) { m -> m.groupValues[1] + " " + m.groupValues[2] + m.groupValues[4] }
        return replace(t, EKAVIAN)
    }

    /** Serbian is written in ekavian; the base text is ijekavian. */
    val EKAVIAN = mapOf(
        "mjesec" to "mesec", "mjeseca" to "meseca", "mjesecu" to "mesecu", "mjeseci" to "meseci", "mjesece" to "mesece",
        "mjesecima" to "mesecima", "mjesečni" to "mesečni", "mjesečno" to "mesečno",
        "izmijeni" to "izmeni", "izmijenjena" to "izmenjena", "izmijenjeno" to "izmenjeno", "izmijenjen" to "izmenjen",
        "izmjena" to "izmena", "izmjene" to "izmene", "izmjenu" to "izmenu",
        "promijeni" to "promeni", "promijenim" to "promenim", "promijeniti" to "promeniti", "promijeniš" to "promeniš",
        "mijenjaš" to "menjaš", "mijenja" to "menja", "mijenjati" to "menjati",
        "zamijeniti" to "zameniti", "zamjenjuje" to "zamenjuje", "podrazumijevano" to "podrazumevano",
        "raspodijeljeno" to "raspodeljeno", "neraspodijeljeno" to "neraspodeljeno", "raspodjela" to "raspodela",
        "raspodjelu" to "raspodelu", "raspodijeli" to "raspodeli",
        "prije" to "pre", "poslije" to "posle", "posljednja" to "poslednja", "posljednjih" to "poslednjih", "posljednji" to "poslednji",
        "sljedeći" to "sledeći", "sljedeća" to "sledeća", "sljedećem" to "sledećem", "sljedećeg" to "sledećeg", "redoslijed" to "redosled", "ovdje" to "ovde", "gdje" to "gde",
        "umjesto" to "umesto", "vrijeme" to "vreme", "vremena" to "vremena", "primjer" to "primer", "primjerak" to "primerak",
        "provjeri" to "proveri", "provjeriš" to "proveriš", "provjeriti" to "proveriti", "podsjetnik" to "podsetnik",
        "svijetla" to "svetla", "cijeli" to "ceo", "djeca" to "deca", "odjeća" to "odeća", "dijete" to "dete",
        "lijevo" to "levo", "lijepo" to "lepo", "vidjeti" to "videti", "htjeti" to "hteti", "sjećaš" to "sećaš",
        "zaboravi" to "zaboravi", "uvijek" to "uvek", "nikad" to "nikad", "mjesto" to "mesto", "mjestu" to "mestu",
        "bijela" to "bela", "bijeloj" to "beloj", "vjerovatno" to "verovatno", "dio" to "deo", "dijela" to "dela", "dijelova" to "delova", "dijelovi" to "delovi",
        "nedjelja" to "nedelja", "sjeti" to "seti", "rijeka" to "reka", "vrijedi" to "vredi", "vrijednost" to "vrednost",
        "unijela" to "unela", "unio" to "uneo", "uzet" to "uzet", "dijeli" to "deli", "dijeljenje" to "deljenje",
        "pripremljen" to "pripremljen", "sigurnije" to "sigurnije", "zasjeda" to "zaseda", "pjesma" to "pesma",
        "hrastovi" to "hrastovi", "lijek" to "lek", "lijekovi" to "lekovi", "snijeg" to "sneg", "vjeverica" to "veverica",
        "unaprijed" to "unapred", "izmijeniš" to "izmeniš", "zamijenim" to "zamenim", "bezbjedni" to "bezbedni",
        "bezbjedno" to "bezbedno", "dolje" to "dole",
        "korišten" to "korišćen", "korištena" to "korišćena", "korišteno" to "korišćeno", "korištene" to "korišćene",
        // Serbian says "podešavanja" where Bosnian and Croatian say "postavke"
        "postavke" to "podešavanja", "postavki" to "podešavanja", "postavkama" to "podešavanjima",
    )

    /** "Datoteka" is feminine and declines differently from "fajl", so these phrases change as a whole. */
    private val CROATIAN_PHRASES = listOf(
        "kao fajl" to "kao datoteku", "u fajl" to "u datoteku", "na fajl" to "na datoteku",
        "ovaj fajl" to "ova datoteka", "ovog fajla" to "ove datoteke", "ovom fajlu" to "ovoj datoteci",
    ).map { (from, to) -> Regex("\\b" + from + "\\b", RegexOption.IGNORE_CASE) to to }

    fun croatian(text: String): String {
        var t = text
        for ((r, to) in CROATIAN_PHRASES) t = r.replace(t) { m -> if (m.value[0].isUpperCase()) to.replaceFirstChar { it.uppercase() } else to }
        return replace(t, CROATIAN)
    }

    val CROATIAN = mapOf(
        "realizovano" to "realizirano", "realizovani" to "realizirani", "realizovana" to "realizirana",
        // months
        "januar" to "siječanj", "februar" to "veljača", "mart" to "ožujak", "april" to "travanj", "maj" to "svibanj",
        "jun" to "lipanj", "jul" to "srpanj", "avgust" to "kolovoz", "septembar" to "rujan", "oktobar" to "listopad",
        "novembar" to "studeni", "decembar" to "prosinac",
        // transfer
        "prenos" to "prijenos", "prenosa" to "prijenosa", "prenosu" to "prijenosu", "prenose" to "prijenose",
        "prenosi" to "prijenosi", "prenosom" to "prijenosom", "prevoz" to "prijevoz",
        // fee
        "provizija" to "naknada", "provizije" to "naknade", "proviziju" to "naknadu", "provizijom" to "naknadom",
        "proviziji" to "naknadi",
        // save
        "sačuvaj" to "spremi", "sačuvan" to "spremljen", "sačuvana" to "spremljena", "sačuvane" to "spremljene",
        "sačuvani" to "spremljeni", "sačuvanih" to "spremljenih", "sačuvano" to "spremljeno", "sačuvati" to "spremiti",
        "sačuvaš" to "spremiš", "nesačuvane" to "nespremljene", "nesačuvanih" to "nespremljenih", "nesačuvano" to "nespremljeno",
        "čuva" to "sprema", "čuvaj" to "spremaj", "čuvanje" to "spremanje", "čuvaju" to "spremaju",
        // other words
        "istorija" to "povijest", "istorije" to "povijesti", "istoriji" to "povijesti", "istoriju" to "povijest",
        "fajl" to "datoteka", "fajla" to "datoteke", "fajlu" to "datoteci", "fajlove" to "datoteke",
        "ekran" to "zaslon", "ekrana" to "zaslona", "ekranu" to "zaslonu",
        "sistem" to "sustav", "plata" to "plaća", "platu" to "plaću", "plate" to "plaće", "dobijaš" to "dobivaš", "porodica" to "obitelj", "finansije" to "financije",
        "lična" to "osobna", "lični" to "osobni", "primalac" to "primatelj", "primaoca" to "primatelja", "primaocem" to "primateljem",
        "nazad" to "natrag", "šta" to "što", "ponovo" to "ponovno", "opciono" to "neobavezno",
        "dozvoljava" to "dopušta", "švajcarski" to "švicarski", "investicije" to "ulaganja", "hiljada" to "tisuća",
        "sedmica" to "tjedan", "kirija" to "stanarina", "kiriju" to "stanarinu", "kirije" to "stanarine", "tačno" to "točno", "uslov" to "uvjet", "uslove" to "uvjete", "uslovi" to "uvjeti", "evro" to "euro", "mejlom" to "e-poštom", "porediš" to "usporediš", "porediti" to "usporediti", "poređenje" to "usporedba",
    )
}

/** Serbian Latin to Serbian Cyrillic. Codes, IDs and foreign words (with q, w, x or y) stay in Latin. */
internal object Cyrillic {
    private val TOKEN = Regex("[\\p{L}\\p{N}_-]+")
    /** Codes and abbreviations, kept as written. */
    private val KEEP = setOf("PFCS", "PIN", "JSON", "OK", "EUR", "BAM", "RSD", "HRK", "MKD", "CHF", "GBP", "USD", "HUF", "PLN",
        "CZK", "SEK", "NOK", "DKK", "RON", "BGN", "TRY", "CAD", "AUD", "JPY", "PDF", "SMS", "QR", "ID", "IBAN")

    /** Names of products and services stay in Latin in any case and with any ending (Google Drive-u, GOOGLE DRIVE). */
    private val BRANDS = listOf("google", "gmail", "drive", "android", "excel", "play", "samsung", "iphone", "apple", "microsoft")
    private val ONE = mapOf(
        'a' to "а", 'b' to "б", 'c' to "ц", 'č' to "ч", 'ć' to "ћ", 'd' to "д", 'đ' to "ђ", 'e' to "е", 'f' to "ф",
        'g' to "г", 'h' to "х", 'i' to "и", 'j' to "ј", 'k' to "к", 'l' to "л", 'm' to "м", 'n' to "н", 'o' to "о",
        'p' to "п", 'r' to "р", 's' to "с", 'š' to "ш", 't' to "т", 'u' to "у", 'v' to "в", 'z' to "з", 'ž' to "ж",
    )

    fun of(text: String): String = TOKEN.replace(text) { m -> word(m.value) }

    private fun word(w: String): String {
        val lower = w.lowercase()
        // A case ending on a Latin name goes after a hyphen, in Cyrillic: Drive-u -> Drive-у.
        BRANDS.firstOrNull { lower.startsWith(it) }?.let { brand ->
            val stem = w.substring(0, brand.length)
            val ending = w.substring(brand.length).trimStart('-')
            return if (ending.isEmpty() || ending.any { it.isUpperCase() } && ending == ending.uppercase() && ending.length > 2) w
                else "$stem-" + word(ending)
        }
        if (w.uppercase() in KEEP && (w == w.uppercase() || w.length <= 2) ||
            w.any { it.isDigit() || it.lowercaseChar() in "qwxy" }) return w
        val out = StringBuilder()
        var i = 0
        while (i < w.length) {
            val c = w[i]
            val next = w.getOrNull(i + 1)?.lowercaseChar()
            val pair = when {
                c.lowercaseChar() == 'l' && next == 'j' -> "љ"
                c.lowercaseChar() == 'n' && next == 'j' -> "њ"
                c.lowercaseChar() == 'd' && next == 'ž' -> "џ"
                else -> null
            }
            val cyr = pair ?: ONE[c.lowercaseChar()]
            if (cyr == null) out.append(c) else out.append(if (c.isUpperCase()) cyr.uppercase() else cyr)
            i += if (pair != null) 2 else 1
        }
        return out.toString()
    }
}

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
    AppLanguage.Bosanski -> "Bosanski"
    AppLanguage.Hrvatski -> "Hrvatski"
    AppLanguage.Srpski -> "Srpski (latinica)"
    AppLanguage.SrpskiCirilica -> "Српски (ћирилица)"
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
