package app.pfcs.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.InputChip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pfcs.core.L
import app.pfcs.core.label
import app.pfcs.core.EntryType
import app.pfcs.core.Fmt
import app.pfcs.core.Ledger
import app.pfcs.core.Parse
import app.pfcs.core.Pfcs
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.LocalDateTime

/** One line of the history: a transaction or a transfer. */
data class HistoryRow(
    val id: String,
    val date: LocalDate,
    val type: EntryType,
    val title: String,
    val detail: String,
    val amount: Long,
    val sign: Int,
    val voided: Boolean,
    val createdAt: LocalDateTime,
    /** Categories the record counts in: its own, or the fee category of a transfer with a fee. */
    val categoryIds: Set<String> = emptySet(),
    /** Notes, kept for the search. */
    val notes: String = "",
) {
    private val text = listOf(id, title, detail, notes, Fmt.money(amount)).joinToString(" ").lowercase()

    /** Every word of [query] appears in the record, or is its amount. */
    fun matches(query: String): Boolean = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.all { w ->
        w in text || Parse.amount(w) == amount
    }
}

fun historyRows(l: Ledger): List<HistoryRow> {
    fun acc(id: String) = l.account(id)?.name ?: id
    val tx = l.transactions.map { t ->
        val type = EntryType.valueOf(t.type.name)
        val cat = l.category(t.categoryId)?.name ?: t.categoryId
        val detail = listOf(acc(t.accountId), t.payee, t.description, t.relatedId?.let { L("refund of ", "povrat za ") + it } ?: "")
            .filter { it.isNotBlank() }.joinToString(" · ")
        HistoryRow(t.id, t.date, type, cat, detail, t.amount, if (type == EntryType.Expense) -1 else 1, t.isVoided, t.createdAt, setOf(t.categoryId), t.notes)
    }
    val tr = l.transfers.map { t ->
        val detail = listOf(if (t.fee > 0) L("fee ", "provizija ") + Fmt.money(t.fee) else "", t.payee, t.description)
            .filter { it.isNotBlank() }.joinToString(" · ")
        HistoryRow(t.id, t.date, EntryType.Transfer, "${acc(t.fromAccountId)} → ${acc(t.toAccountId)}", detail, t.amount, 0, t.isVoided, t.createdAt,
            if (t.fee > 0 && t.feeCategoryId != null) setOf(t.feeCategoryId) else emptySet(), t.notes)
    }
    return (tx + tr).sortedWith(compareByDescending<HistoryRow> { it.date }.thenByDescending { it.createdAt }.thenByDescending { it.id })
}

/** Opened from the Dashboard: one category in one month. */
/** A category's records in one budget month: [from]..[to] are the days that month covers. */
data class CategoryFilter(val categoryId: String, val from: LocalDate, val to: LocalDate)

enum class Show { Active, Voided, All }

fun Show.label() = when (this) {
    Show.Active -> L("Active", "Aktivni")
    Show.Voided -> L("Voided", "Poništeni")
    Show.All -> L("All", "Svi")
}

@Composable
fun HistoryScreen(pfcs: Pfcs, ledger: Ledger, runner: Runner, onEdit: (String) -> Unit, modifier: Modifier = Modifier, initialType: EntryType? = null, onCopy: (String) -> Unit = {},
    filter: CategoryFilter? = null,
) {
    var show by rememberSaveable { mutableStateOf(Show.Active) }
    var type by rememberSaveable(filter) { mutableStateOf(initialType) }
    var category by rememberSaveable(filter) { mutableStateOf(filter?.categoryId) }
    var from by rememberSaveable(filter) { mutableStateOf(filter?.let { Fmt.date(it.from) } ?: "") }
    var to by rememberSaveable(filter) { mutableStateOf(filter?.let { Fmt.date(it.to) } ?: "") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    val all = historyRows(ledger)
    val f = Parse.date(from)
    val t = Parse.date(to)
    val rows = all.filter {
        (show == Show.All || it.voided == (show == Show.Voided)) && (type == null || it.type == type) &&
            (f == null || it.date >= f) && (t == null || it.date <= t) &&
            (category == null || category in it.categoryIds) && (query.isBlank() || it.matches(query))
    }
    val cur = ledger.settings.baseCurrency

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(L("Search: payee, description, amount…", "Pretraži: primalac, opis, iznos…"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = if (query.isNotEmpty()) ({ IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, L("Clear", "Obriši")) } }) else null,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Show.entries.forEach { s -> FilterChip(show == s, { show = s }, { Text(s.label()) }) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(type == null, { type = null }, { Text(L("All", "Sve")) })
                EntryType.entries.forEach { e ->
                    val c = typeColor(e)
                    FilterChip(type == e, { type = if (type == e) null else e }, { Text(e.label()) },
                        leadingIcon = { Icon(typeIcon(e), null, Modifier.size(18.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = c, iconColor = c,
                            selectedContainerColor = c, selectedLabelColor = Color.White, selectedLeadingIconColor = Color.White,
                        ),
                        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = type == e, borderColor = c.copy(alpha = 0.6f)),
                    )
                }
            }
            category?.let { id ->
                InputChip(
                    selected = true, onClick = { category = null; from = ""; to = "" },
                    label = { Text(L("Category: ", "Kategorija: ") + (ledger.category(id)?.name ?: id)) },
                    trailingIcon = { Icon(Icons.Filled.Close, L("Show all", "Prikaži sve"), Modifier.size(18.dp)) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField(L("From", "Od"), from, { from = it }, Modifier.weight(1f), clearable = true)
                DateField(L("To", "Do"), to, { to = it }, Modifier.weight(1f), clearable = true)
            }
            Text(L("Showing ${rows.size} of ${all.size} record(s), newest first", "Prikazano ${rows.size} od ${all.size}, najnoviji prvi"), style = MaterialTheme.typography.labelMedium)
        }
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.height(4.dp))
                    when {
                        all.isEmpty() -> HintCard(L(
                            "No entries yet. Tap “Add” at the bottom right to record your first income or expense.",
                            "Još nemaš unosa. Dodirni „Dodaj“ dolje desno da uneseš prvi prihod ili trošak."))
                        rows.isEmpty() -> HintCard(L(
                            "No record matches the search or the filters. Change them or choose “All”.",
                            "Nijedan zapis ne odgovara pretrazi ili filterima. Promijeni ih ili izaberi „Sve“."))
                        else -> TipCard("history", L(
                            "Tap a record to edit, copy or void it. Use the filters above to choose the entry type and dates.",
                            "Dodirni zapis da ga izmijeniš, kopiraš ili poništiš. Filtrima gore biraš tip unosa i datume."))
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
            items(rows, key = { it.id }) { r ->
                Row(
                    Modifier.fillMaxWidth().clickable { selected = r.id }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBadge(typeIcon(r.type), if (r.voided) MaterialTheme.colorScheme.outline else typeColor(r.type))
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Tag(r.type.label(), typeColor(r.type))
                            if (r.voided) Tag(L("Voided", "Poništen"), MaterialTheme.colorScheme.outline)
                            Text(r.date.text() + " · " + r.id, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(r.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (r.detail.isNotBlank()) Text(r.detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        (if (r.sign < 0) "-" else if (r.sign > 0) "+" else "") + Fmt.money(r.amount),
                        color = if (r.voided) MaterialTheme.colorScheme.outline else typeColor(r.type),
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = if (r.voided) TextDecoration.LineThrough else null,
                    )
                }
                HorizontalDivider()
            }
            item { Text(L("Amounts in ", "Iznosi u ") + cur, Modifier.padding(16.dp), style = MaterialTheme.typography.labelSmall) }
        }
    }

    val sel = selected?.let { id -> all.firstOrNull { it.id == id } }
    if (sel != null) {
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(sel.id) },
            text = { Text(pfcs.summary(sel.id).replace("  |  ", "\n") + if (sel.voided) "\n\n" + L("Voided", "Poništen") else "") },
            confirmButton = {
                if (!sel.voided) {
                    TextButton(onClick = { selected = null; onEdit(sel.id) }) { Text(L("Edit", "Izmijeni")) }
                } else {
                    TextButton(onClick = { selected = null; runner.run({ pfcs.restore(sel.id, it) }) }) { Text(L("Restore", "Vrati")) }
                }
            },
            dismissButton = {
                Row {
                    if (sel.type != EntryType.Refund) TextButton(onClick = { selected = null; onCopy(sel.id) }) { Text(L("Copy", "Kopiraj")) }
                    if (!sel.voided) TextButton(onClick = { selected = null; runner.run({ pfcs.void(sel.id, it) }) }) { Text(L("Void", "Poništi")) }
                    TextButton(onClick = { selected = null }) { Text(L("Close", "Zatvori")) }
                }
            },
        )
    }
}
