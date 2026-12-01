package app.pfcs.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import app.pfcs.core.CategoryType
import app.pfcs.core.Fmt
import app.pfcs.core.Ledger
import app.pfcs.core.Reports
import app.pfcs.core.YearMonth
import kotlin.math.roundToInt

/** DASHBOARD: the chosen month at a glance. */
@Composable
fun DashboardScreen(ledger: Ledger, period: YearMonth, onPeriod: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    val cur = ledger.settings.baseCurrency
    val s = Reports.monthSummary(ledger, period)
    val balances = Reports.allBalances(ledger)
    val active = balances.filter { it.account.isActive }
    val total = balances.sumOf { it.balance }
    val inactiveTotal = balances.filterNot { it.account.isActive }.sumOf { it.balance }
    val rows = Reports.budgetRows(ledger, period)
    val planIncome = rows.filter { it.category.type == CategoryType.Income && it.planned != null }
    val planExpense = rows.filter { it.category.type == CategoryType.Expense && it.planned != null }

    ScreenColumn(modifier) {
        MonthSelector(period, onPeriod)

        SectionCard(null) {
            Text("TOTAL BALANCE · $cur", style = MaterialTheme.typography.labelMedium)
            Text(Fmt.money(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                color = if (total < 0) ExpenseColor else MaterialTheme.colorScheme.onSurface)
            Text("${active.size} active account(s)" + if (inactiveTotal != 0L) " · incl. ${Fmt.money(inactiveTotal)} in inactive" else "",
                style = MaterialTheme.typography.bodySmall)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("INCOME", s.grossIncome, IncomeColor, Modifier.weight(1f),
                if (planIncome.isEmpty()) "Not budgeted" else "Budget ${Fmt.money(planIncome.sumOf { it.planned!! })}")
            Tile("EXPENSES", s.netExpenses, ExpenseColor, Modifier.weight(1f),
                if (planExpense.isEmpty()) "Not budgeted" else "Budget ${Fmt.money(planExpense.sumOf { it.planned!! })}")
        }
        Tile("NET", s.netCashFlow, if (s.netCashFlow < 0) ExpenseColor else IncomeColor, Modifier.fillMaxWidth(),
            if (s.grossIncome > 0) "Kept ${(s.netCashFlow * 100.0 / s.grossIncome).roundToInt()}% of income" else "No income this month")
        if (s.refunds > 0) {
            Text("Expenses: ${Fmt.money(s.grossExpenses)} gross − ${Fmt.money(s.refunds)} refunds", style = MaterialTheme.typography.bodySmall)
        }

        SectionCard("ACCOUNTS") {
            val shares = Reports.largestRemainder(active.map { it.balance })
            active.forEachIndexed { i, b ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(b.account.name, fontWeight = FontWeight.SemiBold)
                        Text(b.account.type, style = MaterialTheme.typography.bodySmall)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Fmt.money(b.balance), fontWeight = FontWeight.SemiBold, color = if (b.balance < 0) ExpenseColor else Color.Unspecified)
                        Text("${shares[i]} %", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        SectionCard("BUDGET · ${period.toString().uppercase()}") {
            val budgeted = rows.filter { it.category.type == CategoryType.Expense && (it.planned != null || it.actual != 0L) }
            if (budgeted.isEmpty()) Text("No expense budget or expenses this month.", style = MaterialTheme.typography.bodySmall)
            budgeted.forEach { r ->
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        Text(r.category.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (r.planned == null) "${Fmt.money(r.actual)} · Not budgeted"
                            else "${Fmt.money(r.actual)} / ${Fmt.money(r.planned)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (r.planned != null) {
                        val p = (r.percentOfPlan ?: 0.0).toFloat()
                        LinearProgressIndicator(
                            progress = { p.coerceIn(0f, 1f) },
                            color = if (p > 1f) ExpenseColor else IncomeColor,
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                        )
                        Text(
                            if (r.variance!! >= 0) "Remaining ${Fmt.money(r.variance!!)}" else "Over by ${Fmt.money(-r.variance!!)}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }

        SectionCard("EXPENSES BY CATEGORY") {
            val shares = Reports.expensesByCategory(ledger, period)
            if (shares.isEmpty()) Text("No expenses this month.", style = MaterialTheme.typography.bodySmall)
            shares.forEach { c ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(c.category.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.weight(1f).height(10.dp)) {
                        Box(Modifier.fillMaxWidth(c.percent / 100f).fillMaxHeight().background(ExpenseColor.copy(alpha = 0.7f), RoundedCornerShape(4.dp)))
                    }
                    Text("${Fmt.money(c.amount)} · ${c.percent} %", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        SectionCard("12 MONTHS") {
            TwelveMonthChart(ledger, period)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend("Income", IncomeColor); Legend("Expenses (net)", ExpenseColor)
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: Long, color: Color, modifier: Modifier, sub: String) {
    SectionCard(null, modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(Fmt.money(value), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
        Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            drawRect(IncomeColor, Offset(x, size.height - hi), Size(bar, hi))
            drawRect(ExpenseColor, Offset(x + bar, size.height - he), Size(bar, he))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        months.forEach { m ->
            Text(Fmt.MONTHS[m.period.month - 1].take(1), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
