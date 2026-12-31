package app.pfcs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pfcs.core.L
import app.pfcs.core.label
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

    val tips = LocalTips.current

    ScreenColumn(modifier) {
        if (tipOpen(tips, "budget")) TipCard("budget", L(
            "Type a plan for each category, then tap “Save budget”. “Copy previous” brings over last month's plan.",
            "Upiši plan po kategoriji, pa dodirni „Sačuvaj budžet“. „Kopiraj prethodni“ prenosi plan prošlog mjeseca."))
        else if (rows.none { it.planned != null } && drafts.isEmpty()) HintCard(L(
            "There is no plan for this month yet. Type amounts per category or tap “Copy previous”, then “Save budget”.",
            "Za ovaj mjesec još nema plana. Upiši iznose po kategorijama ili dodirni „Kopiraj prethodni“, pa „Sačuvaj budžet“."))
        MonthSelector(period, { if (changes.isEmpty()) onPeriod(it) else runner.dialog = DialogState(L("Unsaved changes", "Nesačuvane izmjene"), L("Save budget or Discard changes first.", "Prvo sačuvaj budžet ili odbaci izmjene.")) }, startDay = ledger.settings.monthStartDay)
        // Typed but unsaved amounts count too, so the split updates while planning.
        val alloc = Reports.allocation(rows) { r ->
            val d = drafts[r.category.id]
            if (d == null) r.planned else if (d.isBlank()) null else Parse.amount(d) ?: r.planned
        }
        SectionCard(L("INCOME ALLOCATION", "RASPODJELA PRIHODA"), accent = IncomeColor) {
            @Composable
            fun line(label: String, value: Long, color: Color) = Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(Fmt.money(value), fontWeight = FontWeight.Bold, color = color)
            }
            line(if (alloc.incomeFromPlan) L("Planned income", "Planirani prihod") else L("Income received", "Realizovani prihod"), alloc.income, IncomeColor)
            line(L("Allocated to expenses", "Raspodijeljeno na troškove"), alloc.allocated, Amber)
            line(if (alloc.remaining < 0) L("Over-allocated", "Raspodijeljeno više od prihoda") else L("Unallocated", "Neraspodijeljeno"),
                if (alloc.remaining < 0) -alloc.remaining else alloc.remaining, if (alloc.remaining < 0) ExpenseColor else RefundColor)
            val share = alloc.share
            if (share != null) {
                LinearProgressIndicator(
                    progress = { share.toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(10.dp).clip(RoundedCornerShape(5.dp)),
                    color = if (share > 1) ExpenseColor else Amber,
                    trackColor = RefundColor.copy(alpha = 0.18f),
                )
                Text(
                    L("${(share * 100).roundToInt()} % of income allocated", "Raspodijeljeno ${(share * 100).roundToInt()} % prihoda") +
                        if (!alloc.incomeFromPlan) L(" (no income planned, using income received)", " (prihod nije planiran, uzet je realizovani)") else "",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
                )
            } else {
                Text(L("Plan your income to see how much of it the budget allocates.", "Planiraj prihod da vidiš koliko ga je raspodijeljeno budžetom."),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
        SectionCard(null) {
            Row(Modifier.fillMaxWidth()) {
                Stat(L("PLANNED EXPENSES", "PLANIRANI TROŠKOVI"), planned, Modifier.weight(1f))
                Stat(L("ACTUAL", "REALIZOVANO"), actual, Modifier.weight(1f))
                Stat(L("LEFT", "PREOSTALO"), planned - actual, Modifier.weight(1f), if (planned - actual < 0) ExpenseColor else IncomeColor)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L("Amounts in $cur. Empty = Not budgeted, 0 = budget of zero.", "Iznosi u $cur. Prazno = nije planirano, 0 = plan od nule."), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                InfoTip(L("Budget", "Budžet"), Help.BUDGET)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val prev = pfcs.previousMonthBudget(period)
                val savedNow = rows.count { it.planned != null }
                runner.run({ confirmed ->
                    if (prev.isEmpty()) return@run Outcome.Rejected(L("No budget was found for ${period.previous()}.", "Nema budžeta za ${period.previous()}."))
                    if ((savedNow > 0 || changes.isNotEmpty()) && Confirm.CopyBudget !in confirmed) {
                        return@run Outcome.Ask(Confirm.CopyBudget, L("Copy previous month", "Kopiraj prethodni mjesec"),
                            L("$period already has $savedNow saved amount(s) and ${changes.size} unsaved change(s).\n" +
                                "Copying replaces the amounts on screen for categories that had a budget in ${period.previous()}. " +
                                "Nothing is stored until you tap Save budget.\n\nContinue?",
                                "$period već ima sačuvanih iznosa: $savedNow, nesačuvanih izmjena: ${changes.size}.\n" +
                                "Kopiranje zamjenjuje iznose na ekranu za kategorije koje su imale plan u ${period.previous()}. " +
                                "Ništa se ne čuva dok ne dodirneš Sačuvaj budžet.\n\nNastaviti?"))
                    }
                    prev.forEach { (id, v) -> drafts[id] = Fmt.amountInput(v) }
                    Outcome.Done("COPY", L("${prev.size} amount(s) copied from ${period.previous()}. Review them and tap Save budget.",
                        "Kopirano iznosa iz ${period.previous()}: ${prev.size}. Provjeri ih i dodirni Sačuvaj budžet."))
                })
            }, modifier = Modifier.weight(1f)) { Text(L("Copy previous", "Kopiraj prethodni")) }
            OutlinedButton(onClick = { drafts.clear() }, enabled = changes.isNotEmpty(), modifier = Modifier.weight(1f)) { Text(L("Discard", "Odbaci")) }
        }
        Button(
            onClick = {
                val bad = changes.filter { (_, t) -> t.isNotBlank() && Parse.amount(t) == null }
                if (bad.isNotEmpty()) {
                    runner.dialog = DialogState(L("Please check", "Provjeri"), L("Nothing was saved. These amounts are not valid (use 0 or more):\n", "Ništa nije sačuvano. Ovi iznosi nisu ispravni (koristi 0 ili više):\n") +
                        bad.keys.joinToString("\n") { "- " + (ledger.category(it)?.name ?: it) })
                    return@Button
                }
                val map = changes.mapValues { (_, t) -> if (t.isBlank()) null else Parse.amount(t) }
                runner.run({ pfcs.saveBudget(period, map) }) { drafts.clear() }
            },
            enabled = changes.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (changes.isEmpty()) L("Save budget", "Sačuvaj budžet") else L("Save budget", "Sačuvaj budžet") + " (${changes.size})") }

        listOf(CategoryType.Income, CategoryType.Expense).forEach { type ->
            SectionCard(type.label().uppercase()) {
                rows.filter { it.category.type == type }.forEach { r ->
                    val id = r.category.id
                    val text = drafts[id] ?: savedText(id)
                    val unsaved = id in changes
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(r.category.name + if (!r.category.isActive) L(" (inactive)", " (neaktivan)") else "", fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(L("Actual ", "Realizovano ") + Fmt.money(r.actual), style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (unsaved) L("Not saved", "Nije sačuvano") else r.status.label() + (r.variance?.let { " · ${Fmt.money(it)}" } ?: ""),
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
