package app.pfcs.core

import kotlinx.datetime.LocalDate
import kotlin.math.abs

/** Amount and date helpers, matching the workbook formats (#,##0.00 and dd.mm.yyyy). */
object Fmt {
    val MONTHS = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December",
    )

    fun money(cents: Long): String {
        val negative = cents < 0
        val c = abs(cents)
        val whole = (c / 100).toString().reversed().chunked(3).joinToString(",").reversed()
        val frac = (c % 100).toString().padStart(2, '0')
        return (if (negative) "-" else "") + whole + "." + frac
    }

    fun money(cents: Long, currency: String): String = money(cents) + " " + currency

    fun date(d: LocalDate): String =
        d.dayOfMonth.toString().padStart(2, '0') + "." +
            d.monthNumber.toString().padStart(2, '0') + "." + d.year

    fun month(year: Int, month: Int): String = MONTHS[month - 1] + " " + year

    /** Plain text for an amount field, without thousands separators: 1234.5 -> "1234.50". */
    fun amountInput(cents: Long): String = (cents / 100).toString() + "." + (cents % 100).toString().padStart(2, '0')
}

object Parse {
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
            lastDot >= 0 -> if (s.count { it == '.' } == 1) '.' else null
            lastComma >= 0 -> if (s.count { it == ',' } == 1) ',' else null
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

    /** Reads dd.mm.yyyy (also d.m.yyyy, with or without a trailing dot, or / and - as separators). */
    fun date(text: String?): LocalDate? {
        val s = text?.trim()?.trimEnd('.') ?: return null
        val p = s.split('.', '/', '-').map { it.trim() }
        if (p.size != 3) return null
        val d = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        val y = p[2].toIntOrNull() ?: return null
        if (y < 1900 || y > 2200) return null
        return runCatching { LocalDate(y, m, d) }.getOrNull()
    }
}
