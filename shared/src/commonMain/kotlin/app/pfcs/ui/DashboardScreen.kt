package app.pfcs.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pfcs.core.L
import app.pfcs.core.accountTypeLabel
import app.pfcs.core.CategoryType
import app.pfcs.core.Fmt
import app.pfcs.core.Ledger
import app.pfcs.core.Reports
import app.pfcs.core.YearMonth
import kotlin.math.roundToInt

/** DASHBOARD: the chosen month at a glance. */
@Composable
fun DashboardScreen(
    ledger: Ledger, period: YearMonth, onPeriod: (YearMonth) -> Unit, modifier: Modifier = Modifier, onCategory: (String) -> Unit = {},
    /** With these, the Dashboard also shows due recurring entries and savings goals. */
    pfcs: app.pfcs.core.Pfcs? = null, runner: Runner? = null, today: kotlinx.datetime.LocalDate = today(),
    onRecurring: (String, kotlinx.datetime.LocalDate) -> Unit = { _, _ -> },
) {
    val cur = ledger.settings.baseCurrency
    val s = Reports.monthSummary(ledger, period)
    val balances = Reports.allBalances(ledger)
    val active = balances.filter { it.account.isActive }
    val total = balances.sumOf { it.balance }
    val inactiveTotal = balances.filterNot { it.account.isActive }.sumOf { it.balance }
    val rows = Reports.budgetRows(ledger, period)
    val planIncome = rows.filter { it.category.type == CategoryType.Income && it.planned != null }
    val planExpense = rows.filter { it.category.type == CategoryType.Expense && it.planned != null }

    val empty = ledger.transactions.isEmpty() && ledger.transfers.isEmpty()

    ScreenColumn(modifier) {
        if (empty) HintCard(L(
            "No entries yet. Tap “Add” at the bottom right to record your first income or expense. " +
                "Your balances, expenses by category and budget will show here.",
            "Još nemaš unosa. Dodirni „Dodaj“ dolje desno da uneseš prvi prihod ili trošak. " +
                "Ovdje ćeš onda vidjeti stanja, troškove po kategorijama i budžet."))
        else TipCard("dashboard", L(
            "Tap a category in the chart or in the budget to see its transactions. Change the month with the arrows.",
            "Dodirni kategoriju u grafikonu ili u budžetu da vidiš njene transakcije. Mjesec mijenjaš strelicama."))
        if (pfcs != null && runner != null) DueCard(pfcs, ledger, runner, today, onRecurring)
        MonthSelector(period, onPeriod, startDay = ledger.settings.monthStartDay)

        // Hero: total balance on a colour gradient.
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(HeroBrush).padding(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(L("TOTAL BALANCE", "UKUPNO STANJE") + " · $cur", style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.85f))
                Text(Fmt.money(total), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                    color = if (total < 0) Color(0xFFFFD1D1) else Color.White)
                Text(L("${active.size} active account(s)", "Aktivnih računa: ${active.size}") +
                    if (inactiveTotal != 0L) L(" · incl. ${Fmt.money(inactiveTotal)} in inactive", " · uklj. ${Fmt.money(inactiveTotal)} na neaktivnim") else "",
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(L("INCOME", "PRIHODI"), s.grossIncome, IncomeColor, Icons.AutoMirrored.Filled.TrendingUp, Modifier.weight(1f),
                if (planIncome.isEmpty()) L("Not budgeted", "Nije planirano") else L("Budget ", "Plan ") + Fmt.money(planIncome.sumOf { it.planned!! }))
            Tile(L("EXPENSES", "TROŠKOVI"), s.netExpenses, ExpenseColor, Icons.AutoMirrored.Filled.TrendingDown, Modifier.weight(1f),
                if (planExpense.isEmpty()) L("Not budgeted", "Nije planirano") else L("Budget ", "Plan ") + Fmt.money(planExpense.sumOf { it.planned!! }))
        }
        Tile(L("NET", "RAZLIKA"), s.netCashFlow, if (s.netCashFlow < 0) ExpenseColor else RefundColor, Icons.Filled.Savings, Modifier.fillMaxWidth(),
            if (s.grossIncome > 0) L("Kept ${(s.netCashFlow * 100.0 / s.grossIncome).roundToInt()}% of income", "Ostalo ${(s.netCashFlow * 100.0 / s.grossIncome).roundToInt()}% prihoda") else L("No income this month", "Nema prihoda ovog mjeseca"))
        if (s.refunds > 0) {
            Text(L("Expenses: ${Fmt.money(s.grossExpenses)} gross − ${Fmt.money(s.refunds)} refunds", "Troškovi: ${Fmt.money(s.grossExpenses)} bruto − ${Fmt.money(s.refunds)} povrati"), style = MaterialTheme.typography.bodySmall)
        }

        SectionCard(L("EXPENSES BY CATEGORY", "TROŠKOVI PO KATEGORIJAMA"), accent = Coral) {
            ExpensePie(ledger, period, onCategory)
        }

        SectionCard(L("ACCOUNTS", "RAČUNI"), accent = Color(0xFF4F7CFF)) {
            val shares = Reports.largestRemainder(active.map { it.balance })
            active.forEachIndexed { i, b ->
                val (icon, color) = accountLook(b.account.type)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBadge(icon, color)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row {
                            Text(b.account.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Fmt.money(b.balance), fontWeight = FontWeight.SemiBold, color = if (b.balance < 0) ExpenseColor else Color.Unspecified)
                        }
                        LinearProgressIndicator(
                            progress = { shares[i] / 100f }, color = color, trackColor = color.copy(alpha = 0.15f),
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        )
                        Text(accountTypeLabel(b.account.type) + " · ${shares[i]} %", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (pfcs != null && runner != null) GoalsCard(pfcs, ledger, runner, today)

        SectionCard(L("BUDGET", "BUDŽET") + " · ${period.toString().uppercase()}", accent = Amber) {
            val budgeted = rows.filter { it.category.type == CategoryType.Expense && (it.planned != null || it.actual != 0L) }
            if (budgeted.isEmpty()) Text(L("No expense budget or expenses this month.", "Ovog mjeseca nema plana ni troškova."), style = MaterialTheme.typography.bodySmall)
            budgeted.forEach { r ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onCategory(r.category.id) }.padding(vertical = 2.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(r.category.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (r.planned == null) "${Fmt.money(r.actual)} · " + L("Not budgeted", "Nije planirano")
                            else "${Fmt.money(r.actual)} / ${Fmt.money(r.planned)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (r.planned != null) {
                        val p = (r.percentOfPlan ?: 0.0).toFloat()
                        LinearProgressIndicator(
                            progress = { p.coerceIn(0f, 1f) },
                            color = if (p > 1f) ExpenseColor else if (p > 0.85f) Amber else IncomeColor,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Text(
                            if (r.variance!! >= 0) L("Remaining ", "Preostalo ") + Fmt.money(r.variance!!) else L("Over by ", "Prekoračeno za ") + Fmt.money(-r.variance!!),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }

        SectionCard(L("12 MONTHS", "12 MJESECI"), accent = TransferColor) {
            TwelveMonthChart(ledger, period)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend(L("Income", "Prihodi"), IncomeColor); Legend(L("Expenses (net)", "Troškovi (neto)"), ExpenseColor)
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: Long, color: Color, icon: ImageVector, modifier: Modifier, sub: String) {
    Card(
        modifier, shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.10f)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconBadge(icon, color, 30.dp)
                Text(label, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
            }
            Text(Fmt.money(value), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
            Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Expenses by category as a pie, like the DASHBOARD chart of the workbook. Up to 7 slices, the rest as Other. */
@Composable
private fun ExpensePie(ledger: Ledger, period: YearMonth, onCategory: (String) -> Unit) {
    val shares = Reports.expensesByCategory(ledger, period)
    if (shares.isEmpty()) {
        Text(L("No expenses this month.", "Nema troškova ovog mjeseca."), style = MaterialTheme.typography.bodySmall)
        return
    }
    // Each category keeps its colour from month to month.
    val order = Reports.sortedCategories(ledger).filter { it.type == CategoryType.Expense }.map { it.id }
    fun colorOf(id: String) = ChartColors[order.indexOf(id).coerceAtLeast(0) % (ChartColors.size - 1)]
    val top = shares.take(7)
    val rest = shares.drop(7)
    val slices = top.map { Triple(it.category.name, it.amount, colorOf(it.category.id)) } +
        (if (rest.isEmpty()) emptyList() else listOf(Triple(L("Other", "Ostalo"), rest.sumOf { it.amount }, ChartColors.last())))
    val ids = top.map { it.category.id }
    val pct = Reports.largestRemainder(slices.map { it.second })
    val total = slices.sumOf { it.second }.toFloat()
    val gap = MaterialTheme.colorScheme.surface

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(190.dp).padding(4.dp)) {
            var start = -90f
            slices.forEach { (_, amount, color) ->
                val sweep = 360f * amount / total
                drawArc(color, start, sweep, useCenter = true)
                start += sweep
            }
            // thin separators between slices
            start = -90f
            if (slices.size > 1) slices.forEach { (_, amount, _) ->
                drawArc(gap, start, 360f * amount / total, useCenter = true, style = Stroke(width = 3.dp.toPx()))
                start += 360f * amount / total
            }
        }
    }
    slices.forEachIndexed { i, (name, amount, color) ->
        val id = ids.getOrNull(i)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).then(if (id != null) Modifier.clickable { onCategory(id) } else Modifier)
            .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(12.dp).background(color, CircleShape))
            Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Fmt.money(amount), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text("${pct[i]} %", Modifier.width(44.dp), style = MaterialTheme.typography.bodySmall, color = color,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TwelveMonthChart(ledger: Ledger, last: YearMonth) {
    val months = Reports.last12Months(ledger, last)
    val max = months.maxOf { maxOf(it.grossIncome, it.netExpenses, 1L) }.toFloat()
    val axis = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(140.dp).padding(top = 4.dp)) {
        val slot = size.width / months.size
        val bar = slot * 0.36f
        drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), 2f)
        months.forEachIndexed { i, m ->
            val x = i * slot + slot * 0.12f
            val hi = size.height * (m.grossIncome / max)
            val he = size.height * (maxOf(m.netExpenses, 0L) / max)
            drawRoundRect(IncomeColor, Offset(x, size.height - hi), Size(bar, hi), CornerRadius(3.dp.toPx()))
            drawRoundRect(ExpenseColor, Offset(x + bar, size.height - he), Size(bar, he), CornerRadius(3.dp.toPx()))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        months.forEach { m ->
            Text(Fmt.MONTHS[m.period.month - 1].take(1), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center)
        }
    }
}
