package app.pfcs.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ThemeMode { System, Light, Dark }

@Serializable
enum class DateStyle(val label: String, val sep: Char, val order: String) {
    DayMonthYearDot("31.12.2026", '.', "dmy"),
    DayMonthYearSlash("31/12/2026", '/', "dmy"),
    YearMonthDay("2026-12-31", '-', "ymd"),
    MonthDayYear("12/31/2026", '/', "mdy"),
}

@Serializable
enum class NumberStyle(val label: String, val group: String, val decimal: Char) {
    CommaDot("1,234.56", ",", '.'),
    DotComma("1.234,56", ".", ','),
    SpaceComma("1 234,56", " ", ','),
}

/**
 * Personal app preferences. They change how things look, never the data,
 * so they are kept apart from the ledger and its backup.
 */
@Serializable
data class Prefs(
    val theme: ThemeMode = ThemeMode.System,
    val dateStyle: DateStyle = DateStyle.DayMonthYearDot,
    val numberStyle: NumberStyle = NumberStyle.CommaDot,
    /** Account preselected on a new entry; null = first active account. */
    val defaultAccountId: String? = null,
    val defaultEntryType: EntryType = EntryType.Expense,
    /** Ask for fingerprint, face or the phone PIN when the app opens. */
    val appLock: Boolean = false,
    val language: AppLanguage = AppLanguage.System,
    /** The intro pages were shown (or skipped). */
    val introSeen: Boolean = false,
    /** E-mail of the connected Google account; null = not connected. */
    val googleAccount: String? = null,
    /** Back up to Google Drive by itself after changes. */
    val cloudAuto: Boolean = true,
    /** Time of the last Google Drive backup (ISO 8601) and a fingerprint of the data it holds. */
    val lastCloudBackup: String? = null,
    val lastCloudHash: Int? = null,
    /** Tips the person closed; each shows once at the top of its screen. */
    val tipsSeen: Set<String> = emptySet(),
) {
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** Unknown or broken text gives the defaults, so a bad value never stops the app. */
        fun decode(text: String?): Prefs =
            text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() } ?: Prefs()
    }
}

interface PrefsStore {
    fun load(): Prefs
    fun save(p: Prefs)
}

class InMemoryPrefs(private var p: Prefs = Prefs()) : PrefsStore {
    override fun load() = p
    override fun save(p: Prefs) { this.p = p }
}
