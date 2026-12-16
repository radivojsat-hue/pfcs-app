package app.pfcs.core

import kotlinx.datetime.LocalDate
import kotlin.math.abs

/** Amount and date helpers, matching the workbook formats (#,##0.00 and dd.mm.yyyy). */
object Fmt {
    /** Set from the app preferences; every screen and message follows them. */
    var dateStyle: DateStyle = DateStyle.DayMonthYearDot
    var numberStyle: NumberStyle = NumberStyle.CommaDot

    fun apply(p: Prefs) {
        dateStyle = p.dateStyle
        numberStyle = p.numberStyle
    }

    private val MONTHS_EN = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December",
    )
    private val MONTHS_SR = listOf(
        "Januar", "Februar", "Mart", "April", "Maj", "Jun",
        "Jul", "Avgust", "Septembar", "Oktobar", "Novembar", "Decembar",
    )
    val MONTHS: List<String> get() = if (I18n.lang.local) MONTHS_SR.map { I18n.local(it) } else MONTHS_EN

    fun money(cents: Long): String {
        val negative = cents < 0
        val c = abs(cents)
        val g = numberStyle.group
        val whole = (c / 100).toString().reversed().chunked(3).joinToString(g.reversed()).reversed()
        val frac = (c % 100).toString().padStart(2, '0')
        return (if (negative) "-" else "") + whole + numberStyle.decimal + frac
    }

    fun money(cents: Long, currency: String): String = money(cents) + " " + currency

    fun date(d: LocalDate): String {
        val dd = d.dayOfMonth.toString().padStart(2, '0')
        val mm = d.monthNumber.toString().padStart(2, '0')
        val yy = d.year.toString()
        val sep = dateStyle.sep.toString()
        return when (dateStyle.order) {
            "ymd" -> listOf(yy, mm, dd)
            "mdy" -> listOf(mm, dd, yy)
            else -> listOf(dd, mm, yy)
        }.joinToString(sep)
    }

    /** Example of the chosen date format, for placeholders. */
    val datePattern: String
        get() = when (dateStyle.order) {
            "ymd" -> "yyyy-mm-dd"
            "mdy" -> "mm/dd/yyyy"
            else -> "dd${dateStyle.sep}mm${dateStyle.sep}yyyy"
        }

    fun month(year: Int, month: Int): String = MONTHS[month - 1] + " " + year

    /** Plain text for an amount field, without thousands separators: 1234.5 -> "1234.50". */
    fun amountInput(cents: Long): String =
        (cents / 100).toString() + numberStyle.decimal + (cents % 100).toString().padStart(2, '0')
}

object Parse {
    /** "1.234" is a thousand in the 1.234,56 style; "1,234" in the 1,234.56 style. */
    private fun looksLikeThousands(s: String, sep: Char) =
        sep != Fmt.numberStyle.decimal && s.substringAfter(sep).length == 3

    /**
     * Reads an amount typed by a person: "12", "12.5", "12,50", "1.234,56", "1,234.56".
     * Returns cents, or null when the text is not a number with at most two decimals.
     */
    fun amount(text: String?): Long? {
        var s = text?.trim()?.replace(" ", "")?.replace(" ", "") ?: return null
        if (s.isEmpty()) return null
        if (s.startsWith("-")) return null
        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')
        val decimalSep: Char? = when {
            lastDot >= 0 && lastComma >= 0 -> if (lastDot > lastComma) '.' else ','
            lastDot >= 0 -> if (s.count { it == '.' } == 1 && !looksLikeThousands(s, '.')) '.' else null
            lastComma >= 0 -> if (s.count { it == ',' } == 1 && !looksLikeThousands(s, ',')) ',' else null
            else -> null
        }
        val thousandsSep = when (decimalSep) {
            '.' -> ','
            ',' -> '.'
            else -> if (lastDot >= 0) '.' else ','
        }
        s = s.replace(thousandsSep.toString(), "")
        val parts = if (decimalSep != null) s.split(decimalSep) else listOf(s)
        if (parts.size > 2) return null
        val whole = parts[0].ifEmpty { "0" }
        val frac = if (parts.size == 2) parts[1] else ""
        if (!whole.all { it.isDigit() } || !frac.all { it.isDigit() }) return null
        if (frac.length > 2) return null
        if (whole.length > 13) return null
        return whole.toLong() * 100 + frac.padEnd(2, '0').ifEmpty { "00" }.toLong()
    }

    /**
     * Reads a date in the order of the chosen date format (day-month-year by default),
     * with . / or - as separators, one- or two-digit day and month, and an optional trailing dot.
     * A four-digit first part is always read as year-month-day.
     */
    fun date(text: String?): LocalDate? {
        val s = text?.trim()?.trimEnd('.') ?: return null
        val p = s.split('.', '/', '-').map { it.trim() }
        if (p.size != 3) return null
        val n = p.map { it.toIntOrNull() ?: return null }
        val order = if (p[0].length == 4) "ymd" else if (Fmt.dateStyle.order == "ymd") "dmy" else Fmt.dateStyle.order
        val (d, m, y) = when (order) {
            "ymd" -> Triple(n[2], n[1], n[0])
            "mdy" -> Triple(n[1], n[0], n[2])
            else -> Triple(n[0], n[1], n[2])
        }
        if (y < 1900 || y > 2200) return null
        return runCatching { LocalDate(y, m, d) }.getOrNull()
    }
}
