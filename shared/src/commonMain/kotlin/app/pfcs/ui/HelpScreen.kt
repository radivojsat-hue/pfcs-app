package app.pfcs.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight

/** Help texts, shown in the Help screen and in the (i) tips next to fields. Works without internet. */
object Help {
    const val REFUND =
        "Link a refund to the expense it pays back. The refund then uses the category of that expense, " +
            "cannot be dated before it and cannot be larger than what is left to refund.\n\n" +
            "Leave it as No link for money back that belongs to no recorded expense; then choose an Expense category."

    const val FEE =
        "A fee the bank takes for the transfer. It leaves the From account together with the amount and counts once, " +
            "as an expense in the category for transfer fees (Settings > Money), unless you choose another category here.\n\n" +
            "Leave it empty if there is no fee."

    const val BUDGET =
        "Plan one amount per category and month.\n\n" +
            "Empty means Not budgeted: there is no plan. 0 means you plan to spend nothing.\n\n" +
            "Typed amounts are yellow until you tap Save budget. Discard brings back the saved amounts. " +
            "Copy previous fills in last month's plan for you to check and save."

    data class Topic(val title: String, val text: String)

    val TOPICS = listOf(
        Topic(
            "Getting started",
            "1. Setup: check your accounts. Set each account's opening balance and the date it applies from.\n" +
                "2. Settings > Money: choose your currency before the first entry. After that it is locked.\n" +
                "3. Tap Add to record money coming in and going out.\n" +
                "4. Budget: plan the month if you want to compare plan and reality.\n" +
                "5. Dashboard: see balances, the month's income and expenses, and the last 12 months.",
        ),
        Topic(
            "The four entry types",
            "Income: money you receive, such as salary. It raises the account balance.\n\n" +
                "Expense: money you spend. It lowers the account balance.\n\n" +
                "Refund: money you get back for something you bought. It raises the balance and lowers your expenses " +
                "in the month you receive it.\n\n" +
                "Transfer: money moving between your own accounts, such as from Main Bank to Savings. " +
                "It is neither income nor expense.",
        ),
        Topic("Refunds", REFUND),
        Topic("Transfers and fees", FEE + "\n\nFrom and To must be different accounts."),
        Topic(
            "Editing, Void and Restore",
            "Tap a record in Transactions to see it.\n\n" +
                "Edit: change it. It keeps its ID; the type cannot change.\n\n" +
                "Void: cancel it. It stays in the history as Voided and no longer counts in balances and totals. " +
                "An expense with active refunds can be voided only after its refunds.\n\n" +
                "Restore: count a voided record again. Show > Voided lists them.",
        ),
        Topic("Budget", BUDGET),
        Topic(
            "Dashboard",
            "Choose the month with the arrows.\n\n" +
                "Total balance: all accounts today. Income, Expenses and Net: the chosen month. " +
                "Expenses are net: refunds are subtracted and transfer fees are included.\n\n" +
                "Accounts: each active account and its share of the total. Budget: plan against actual per category. " +
                "12 months: income and expenses up to the chosen month.",
        ),
        Topic(
            "Accounts and categories",
            "Setup lists your accounts and categories. Tap one to change it.\n\n" +
                "Deactivate hides it from new entries but keeps its history. Delete works only for one that was never used.\n\n" +
                "An account's opening date cannot move past its first transaction.",
        ),
        Topic(
            "Your data and backups",
            "All data stays on this phone. There is no account, login or server.\n\n" +
                "Settings > Data > Save backup writes everything to a file; keep it somewhere safe, such as your e-mail or cloud drive. " +
                "Restore backup replaces all data in the app with the file, for example on a new phone.\n\n" +
                "Uninstalling the app deletes its data, so save a backup first.",
        ),
        Topic(
            "Questions",
            "Why can't I change the currency?\nIt is locked once records exist, because all amounts are in that currency.\n\n" +
                "Why is 'Transfer fees' missing from the Expense categories?\nFees are recorded with the transfer they belong to.\n\n" +
                "Why was my date refused?\nA record cannot be dated before the account's opening date. Change the opening date in Setup if needed.\n\n" +
                "The app warned that a balance is below zero. Was it saved?\nYes. The warning is only a reminder.\n\n" +
                "Does it work like the Excel PFCS?\nYes: the same rules, IDs and categories.",
        ),
    )
}

@Composable
fun HelpScreen(modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(0) }
    ScreenColumn(modifier) {
        Text("How PFCS works", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Help.TOPICS.forEachIndexed { i, t ->
            SectionCard(null, Modifier.animateContentSize()) {
                Row(Modifier.fillMaxWidth().clickable { open = if (open == i) -1 else i }, verticalAlignment = Alignment.CenterVertically) {
                    Text(t.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Icon(if (open == i) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                }
                if (open == i) Column { Text(t.text, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
