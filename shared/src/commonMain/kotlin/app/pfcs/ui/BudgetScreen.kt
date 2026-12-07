package app.pfcs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pfcs.core.BudgetStatus
import app.pfcs.core.CategoryType
import app.pfcs.core.Confirm
import app.pfcs.core.Fmt
import app.pfcs.core.Ledger
import app.pfcs.core.Outcome
import app.pfcs.core.Parse
import app.pfcs.core.Pfcs
import app.pfcs.core.Reports
import app.pfcs.core.YearMonth

/**
 * MONTHLY BUDGET: one amount per category and month. Typed amounts are unsaved (yellow)
 * until Save budget. Empty = Not budgeted; 0 = a budget of zero.
 */
@Composable
fun BudgetScreen(pfcs: Pfcs, ledger: Ledger, runner: Runner, period: YearMonth, onPeriod: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    val drafts = remember(period) { mutableStateMapOf<String, String>() }
    val rows = Reports.budgetRows(ledger, period)
    val cur = ledger.settings.baseCurrency
    val expenseRows = rows.filter { it.category.type == CategoryType.Expense }
    val planned = expenseRows.sumOf { it.planned ?: 0 }
    val actual = expenseRows.sumOf { it.actual }

    fun savedText(id: String) = Reports.planned(ledger, id, period)?.let { Fmt.amountInput(it) } ?: ""
    val changes = drafts.filter { (id, text) -> text.trim() != savedText(id) }

    ScreenColumn(modifier) {
        MonthSelector(period, { if (changes.isEmpty()) onPeriod(it) else runner.dialog = DialogState("Unsaved changes", "Save budget or Discard changes first.") })
        SectionCard(null) {
            Row(Modifier.fillMaxWidth()) {
                Stat("PLANNED EXPENSES", planned, Modifier.weight(1f))
                Stat("ACTUAL", actual, Modifier.weight(1f))
                Stat("LEFT", planned - actual, Modifier.weight(1f), if (planned - actual < 0) ExpenseColor else IncomeColor)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Amounts in $cur. Empty = Not budgeted, 0 = budget of zero.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                InfoTip("Budget", Help.BUDGET)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val prev = pfcs.previousMonthBudget(period)
                val savedNow = rows.count { it.planned != null }
                runner.run({ confirmed ->
                    if (prev.isEmpty()) return@run Outcome.Rejected("No budget was found for ${period.previous()}.")
                    if ((savedNow > 0 || changes.isNotEmpty()) && Confirm.CopyBudget !in confirmed) {
                        return@run Outcome.Ask(Confirm.CopyBudget, "Copy previous month",
                            "$period already has $savedNow saved amount(s) and ${changes.size} unsaved change(s).\n" +
                                "Copying replaces the amounts on screen for categories that had a budget in ${period.previous()}. " +
                                "Nothing is stored until you tap Save budget.\n\nContinue?")
                    }
                    prev.forEach { (id, v) -> drafts[id] = Fmt.amountInput(v) }
                    Outcome.Done("COPY", "${prev.size} amount(s) copied from ${period.previous()}. Review them and tap Save budget.")
                })
            }, modifier = Modifier.weight(1f)) { Text("Copy previous") }
            OutlinedButton(onClick = { drafts.clear() }, enabled = changes.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Discard") }
        }
        Button(
            onClick = {
                val bad = changes.filter { (_, t) -> t.isNotBlank() && Parse.amount(t) == null }
                if (bad.isNotEmpty()) {
                    runner.dialog = DialogState("Please check", "Nothing was saved. These amounts are not valid (use 0 or more):\n" +
                        bad.keys.joinToString("\n") { "- " + (ledger.category(it)?.name ?: it) })
                    return@Button
                }
                val map = changes.mapValues { (_, t) -> if (t.isBlank()) null else Parse.amount(t) }
                runner.run({ pfcs.saveBudget(period, map) }) { drafts.clear() }
            },
            enabled = changes.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (changes.isEmpty()) "Save budget" else "Save budget (${changes.size} change(s))") }

        listOf(CategoryType.Income, CategoryType.Expense).forEach { type ->
            SectionCard(type.name.uppercase()) {
                rows.filter { it.category.type == type }.forEach { r ->
                    val id = r.category.id
                    val text = drafts[id] ?: savedText(id)
                    val unsaved = id in changes
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(r.category.name + if (!r.category.isActive) " (inactive)" else "", fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Actual ${Fmt.money(r.actual)}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (unsaved) "Not saved" else r.status.label + (r.variance?.let { " · ${Fmt.money(it)}" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    unsaved -> MaterialTheme.colorScheme.onSurfaceVariant
                                    r.status == BudgetStatus.OverBudget || r.status == BudgetStatus.BelowPlan -> ExpenseColor
                                    r.status == BudgetStatus.NotBudgeted -> MaterialTheme.colorScheme.outline
                                    else -> IncomeColor
                                },
                            )
                        }
                        OutlinedTextField(
                            value = text,
                            onValueChange = { drafts[id] = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                            singleLine = true,
                            placeholder = { Text("—") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = text.isNotBlank() && Parse.amount(text) == null,
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = if (unsaved) UnsavedColor else Color.Transparent,
                                focusedContainerColor = if (unsaved) UnsavedColor else Color.Transparent,
                                focusedTextColor = if (unsaved) Color.Black else MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = if (unsaved) Color.Black else MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier.width(130.dp).background(Color.Transparent, RoundedCornerShape(4.dp)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Long, modifier: Modifier, color: Color = Color.Unspecified) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Text(Fmt.money(value), fontWeight = FontWeight.Bold, color = color)
    }
}
