package app.pfcs.core

import kotlinx.datetime.LocalDate

/** A calendar month, as chosen with Year + Month in the workbook. */
data class YearMonth(val year: Int, val month: Int) : Comparable<YearMonth> {
    init { require(month in 1..12) }

    val start: LocalDate get() = LocalDate(year, month, 1)
    fun next() = if (month == 12) YearMonth(year + 1, 1) else YearMonth(year, month + 1)
    fun previous() = if (month == 1) YearMonth(year - 1, 12) else YearMonth(year, month - 1)
    operator fun contains(d: LocalDate) = d.year == year && d.monthNumber == month
    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.year }, { it.month })
    override fun toString() = Fmt.month(year, month)

    val length: Int get() = next().start.toEpochDays() - start.toEpochDays()

    /** That day of the month; a day past the month's end gives its last day (31 in February is the 28th or 29th). */
    fun day(day: Int): LocalDate = LocalDate(year, month, day.coerceIn(1, length))

    /** First day of this budget month when months start on [startDay] (1..28). */
    fun first(startDay: Int = 1): LocalDate = LocalDate(year, month, startDay.coerceIn(1, 28))

    /** Last day of this budget month: the day before the next one starts. */
    fun last(startDay: Int = 1): LocalDate = LocalDate.fromEpochDays(next().first(startDay).toEpochDays() - 1)

    fun range(startDay: Int = 1): ClosedRange<LocalDate> = first(startDay)..last(startDay)

    companion object {
        fun of(d: LocalDate) = YearMonth(d.year, d.monthNumber)

        /** The budget month a date belongs to: before the start day it is still the previous one. */
        fun of(d: LocalDate, startDay: Int): YearMonth = of(d).let { if (d.dayOfMonth < startDay.coerceIn(1, 28)) it.previous() else it }
    }
}

/** The days a budget month covers in this ledger (see Settings.monthStartDay). */
fun Ledger.days(period: YearMonth): ClosedRange<LocalDate> = period.range(settings.monthStartDay)

/** The budget month a date falls in, by this ledger's month start day. */
fun Ledger.periodOf(d: LocalDate): YearMonth = YearMonth.of(d, settings.monthStartDay)

data class AccountBalance(
    val account: Account,
    val opening: Long,
    val income: Long,
    val expenses: Long,
    val refunds: Long,
    val transfersIn: Long,
    val transfersOut: Long,
    val transferFees: Long,
) {
    val balance: Long get() = opening + income - expenses + refunds + transfersIn - transfersOut - transferFees
}

data class MonthSummary(
    val period: YearMonth,
    val grossIncome: Long,
    /** Expenses plus transfer fees (a fee counts once, as an expense). */
    val grossExpenses: Long,
    val refunds: Long,
) {
    val netExpenses: Long get() = grossExpenses - refunds
    val netCashFlow: Long get() = grossIncome - netExpenses
}

enum class BudgetStatus {
    NotBudgeted,
    WithinBudget,
    OverBudget,
    OnOrAbovePlan,
    BelowPlan,
}

data class BudgetRow(
    val category: Category,
    /** null = Not budgeted (no record); 0 is a saved budget of zero. */
    val planned: Long?,
    /** Income: income received. Expense: expenses - refunds + transfer fees in this category. */
    val actual: Long,
) {
    val variance: Long?
        get() = planned?.let { if (category.type == CategoryType.Income) actual - it else it - actual }

    val status: BudgetStatus
        get() = when {
            planned == null -> BudgetStatus.NotBudgeted
            category.type == CategoryType.Income -> if (actual >= planned) BudgetStatus.OnOrAbovePlan else BudgetStatus.BelowPlan
            else -> if (actual <= planned) BudgetStatus.WithinBudget else BudgetStatus.OverBudget
        }

    /** Share of plan used, 1.0 = 100 %. */
    val percentOfPlan: Double?
        get() = planned?.let { if (it == 0L) (if (actual > 0) 1.0 else 0.0) else actual.toDouble() / it }
}

data class PayeeHint(val name: String, val categoryId: String?)

data class CategoryShare(val category: Category, val amount: Long, val percent: Int)

object Reports {

    fun balance(ledger: Ledger, accountId: String): Long = accountBalance(ledger, accountId)?.balance ?: 0

    fun accountBalance(ledger: Ledger, accountId: String): AccountBalance? {
        val acc = ledger.account(accountId) ?: return null
        var income = 0L; var expenses = 0L; var refunds = 0L
        var tin = 0L; var tout = 0L; var fees = 0L
        for (t in ledger.transactions) {
            if (t.isVoided || t.accountId != acc.id) continue
            when (t.type) {
                TxType.Income -> income += t.amount
                TxType.Expense -> expenses += t.amount
                TxType.Refund -> refunds += t.amount
            }
        }
        for (t in ledger.transfers) {
            if (t.isVoided) continue
            if (t.fromAccountId == acc.id) { tout += t.amount; fees += t.fee }
            if (t.toAccountId == acc.id) tin += t.amount
        }
        return AccountBalance(acc, acc.openingBalance, income, expenses, refunds, tin, tout, fees)
    }

    /** How much of a goal is saved: the linked account's balance (not below zero), or the amount put aside by hand. */
    fun goalProgress(ledger: Ledger, g: Goal): Long =
        if (g.accountId != null) maxOf(0L, balance(ledger, g.accountId)) else g.saved

    /**
     * How much to put aside each month to reach the goal by its deadline, counting this month;
     * null without a deadline, once reached, or when the deadline has passed.
     */
    fun goalMonthly(ledger: Ledger, g: Goal, today: LocalDate): Long? {
        val deadline = g.deadline ?: return null
        val left = g.target - goalProgress(ledger, g)
        if (left <= 0 || deadline < today) return null
        val now = ledger.periodOf(today)
        val end = ledger.periodOf(deadline)
        val months = (end.year * 12 + end.month) - (now.year * 12 + now.month) + 1
        return (left + months - 1) / months
    }

    /**
     * Payees used before for this type, most recent first, each with the category of its latest record.
     * The entry form suggests them while typing.
     */
    fun payeeHints(ledger: Ledger, type: EntryType): List<PayeeHint> {
        val records: List<Triple<String, String?, LocalDate>> = if (type == EntryType.Transfer) {
            ledger.transfers.filter { !it.isVoided && it.payee.isNotBlank() }.map { Triple(it.payee.trim(), null, it.date) }
        } else {
            val tx = TxType.valueOf(type.name)
            ledger.transactions.filter { !it.isVoided && it.type == tx && it.payee.isNotBlank() }.map { Triple(it.payee.trim(), it.categoryId, it.date) }
        }
        return records.sortedByDescending { it.third }.distinctBy { it.first.lowercase() }.map { PayeeHint(it.first, it.second) }
    }

    fun allBalances(ledger: Ledger): List<AccountBalance> =
        ledger.accounts.mapNotNull { accountBalance(ledger, it.id) }

    fun monthSummary(ledger: Ledger, period: YearMonth): MonthSummary {
        val days = ledger.days(period)
        var income = 0L; var expenses = 0L; var refunds = 0L
        for (t in ledger.transactions) {
            if (t.isVoided || t.date !in days) continue
            when (t.type) {
                TxType.Income -> income += t.amount
                TxType.Expense -> expenses += t.amount
                TxType.Refund -> refunds += t.amount
            }
        }
        for (t in ledger.transfers) {
            if (!t.isVoided && t.date in days) expenses += t.fee
        }
        return MonthSummary(period, income, expenses, refunds)
    }

    /** Actual amount of one category in a budget month (same rule as the MONTHLY BUDGET sheet). */
    fun actual(ledger: Ledger, category: Category, period: YearMonth): Long {
        val days = ledger.days(period)
        var sum = 0L
        for (t in ledger.transactions) {
            if (t.isVoided || t.date !in days || t.categoryId != category.id) continue
            when (t.type) {
                TxType.Income -> if (category.type == CategoryType.Income) sum += t.amount
                TxType.Expense -> if (category.type == CategoryType.Expense) sum += t.amount
                TxType.Refund -> if (category.type == CategoryType.Expense) sum -= t.amount
            }
        }
        if (category.type == CategoryType.Expense) {
            for (t in ledger.transfers) {
                if (!t.isVoided && t.date in days && t.feeCategoryId == category.id) sum += t.fee
            }
        }
        return sum
    }

    fun planned(ledger: Ledger, categoryId: String, period: YearMonth): Long? =
        ledger.budget.firstOrNull { it.year == period.year && it.month == period.month && it.categoryId == categoryId }?.planned

    /**
     * Budget rows for a month: active categories, plus inactive ones that still have a
     * budget or activity in that month. Income first, then Expense, by sort order.
     */
    /**
     * How much of the month's income the budget hands out. Income is the planned income, or the income
     * received when no income is planned; allocated is the sum of planned expenses.
     */
    fun allocation(rows: List<BudgetRow>, plannedOf: (BudgetRow) -> Long? = { it.planned }): Allocation {
        val inc = rows.filter { it.category.type == CategoryType.Income }
        val plannedIncome = inc.mapNotNull(plannedOf)
        val fromPlan = plannedIncome.isNotEmpty()
        val income = if (fromPlan) plannedIncome.sum() else inc.sumOf { it.actual }
        val allocated = rows.filter { it.category.type == CategoryType.Expense }.sumOf { plannedOf(it) ?: 0L }
        return Allocation(income, allocated, fromPlan)
    }

    fun budgetRows(ledger: Ledger, period: YearMonth): List<BudgetRow> =
        sortedCategories(ledger).mapNotNull { c ->
            val planned = planned(ledger, c.id, period)
            val actual = actual(ledger, c, period)
            if (!c.isActive && planned == null && actual == 0L) null else BudgetRow(c, planned, actual)
        }

    fun sortedCategories(ledger: Ledger): List<Category> =
        ledger.categories.sortedWith(compareBy({ it.type.ordinal }, { it.sortOrder }, { it.name.lowercase() }))

    /** Net expenses by category for a month, largest first, percentages that add up to 100. */
    fun expensesByCategory(ledger: Ledger, period: YearMonth): List<CategoryShare> {
        val rows = ledger.categories.filter { it.type == CategoryType.Expense }
            .map { it to actual(ledger, it, period) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
        val pct = largestRemainder(rows.map { it.second })
        return rows.mapIndexed { i, (c, a) -> CategoryShare(c, a, pct[i]) }
    }

    /** Twelve months ending with [last]. */
    fun last12Months(ledger: Ledger, last: YearMonth): List<MonthSummary> {
        val months = generateSequence(last) { it.previous() }.take(12).toList().reversed()
        return months.map { monthSummary(ledger, it) }
    }

    /**
     * Whole percentages that always add up to exactly 100 (DASHBOARD Share column).
     * Negative values count as 0.
     */
    fun largestRemainder(values: List<Long>): List<Int> {
        val v = values.map { maxOf(it, 0L) }
        val total = v.sum()
        if (total == 0L) return values.map { 0 }
        val exact = v.map { it * 100.0 / total }
        val floors = exact.map { it.toInt() }.toMutableList()
        var left = 100 - floors.sum()
        exact.indices.sortedByDescending { exact[it] - floors[it] }.forEach {
            if (left > 0) { floors[it]++; left-- }
        }
        return floors
    }
}

data class Allocation(val income: Long, val allocated: Long, val incomeFromPlan: Boolean) {
    val remaining: Long get() = income - allocated
    /** Share of income allocated, 0..1+ (above 1 = more planned than earned); null without income. */
    val share: Double? get() = if (income > 0) allocated.toDouble() / income else null
}
