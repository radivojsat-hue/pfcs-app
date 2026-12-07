package app.pfcs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pfcs.core.L
import app.pfcs.core.Confirm
import app.pfcs.core.EntryType
import app.pfcs.core.Fmt
import app.pfcs.core.Outcome
import app.pfcs.core.Parse
import app.pfcs.core.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

// ---------------------------------------------------------------- colours

private val Navy = Color(0xFF1F3A5F)
val IncomeColor = Color(0xFF2E7D32)
val ExpenseColor = Color(0xFFC62828)
val RefundColor = Color(0xFF1565C0)
val TransferColor = Color(0xFF6A1B9A)
val UnsavedColor = Color(0xFFFFF59D)

val LightColors = lightColorScheme(
    primary = Navy, onPrimary = Color.White, primaryContainer = Color(0xFFD6E3F5), onPrimaryContainer = Navy,
    secondary = Color(0xFF00796B), background = Color(0xFFF6F7FA), surface = Color.White,
)
val DarkColors = darkColorScheme(
    primary = Color(0xFF9EC2EE), onPrimary = Color(0xFF0B2240), primaryContainer = Color(0xFF2B4A72),
    secondary = Color(0xFF4DB6AC),
)

fun typeColor(t: EntryType) = when (t) {
    EntryType.Income -> IncomeColor
    EntryType.Expense -> ExpenseColor
    EntryType.Refund -> RefundColor
    EntryType.Transfer -> TransferColor
}

// ---------------------------------------------------------------- outcomes

data class DialogState(val title: String, val message: String, val onYes: (() -> Unit)? = null)

/**
 * Runs an engine call and handles its outcome like the workbook message boxes:
 * a question asks Yes/No and runs again, a problem shows a dialog, success shows a short note.
 */
class Runner(private val scope: CoroutineScope, private val snackbar: SnackbarHostState) {
    var dialog by mutableStateOf<DialogState?>(null)

    fun run(action: (Set<Confirm>) -> Outcome, onDone: (Outcome.Done) -> Unit = {}) = step(action, emptySet(), onDone)

    private fun step(action: (Set<Confirm>) -> Outcome, confirmed: Set<Confirm>, onDone: (Outcome.Done) -> Unit) {
        when (val o = action(confirmed)) {
            is Outcome.Ask -> dialog = DialogState(o.title, o.message) {
                dialog = null
                step(action, confirmed + o.confirm, onDone)
            }
            is Outcome.Rejected -> dialog = DialogState(L("Please check", "Provjeri"), o.message)
            is Outcome.Done -> {
                onDone(o)
                if (o.warning != null) {
                    dialog = DialogState(L("Saved", "Sačuvano"), o.message + "\n\n" + o.warning)
                } else {
                    val lines = o.message.lines().filter { it.isNotBlank() }
                    val short = if (lines.size > 1) lines.first() + "  " + lines.last() else lines.firstOrNull().orEmpty()
                    scope.launch { snackbar.showSnackbar(short) }
                }
            }
        }
    }

    @Composable
    fun Dialogs() {
        val d = dialog ?: return
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(d.title) },
            text = { Text(d.message) },
            confirmButton = {
                TextButton(onClick = { if (d.onYes != null) d.onYes.invoke() else dialog = null }) {
                    Text(if (d.onYes != null) L("Yes", "Da") else L("OK", "U redu"))
                }
            },
            dismissButton = if (d.onYes != null) ({ TextButton(onClick = { dialog = null }) { Text(L("No", "Ne")) } }) else null,
        )
    }
}

@Composable
fun rememberRunner(snackbar: SnackbarHostState): Runner {
    val scope = rememberCoroutineScope()
    return remember { Runner(scope, snackbar) }
}

// ---------------------------------------------------------------- inputs

data class Choice(val id: String, val label: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Picker(
    label: String,
    choices: List<Choice>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    emptyLabel: String? = null,
    isError: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    val selected = choices.firstOrNull { it.id == selectedId }?.label ?: (if (selectedId == null) emptyLabel else selectedId) ?: ""
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }, modifier = modifier) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            isError = isError,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (emptyLabel != null) {
                DropdownMenuItem(text = { Text(emptyLabel) }, onClick = { onSelect(null); open = false })
            }
            choices.forEach { c ->
                DropdownMenuItem(text = { Text(c.label) }, onClick = { onSelect(c.id); open = false })
            }
        }
    }
}

@Composable
fun AmountField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    allowEmpty: Boolean = true,
) {
    val bad = value.isNotBlank() && Parse.amount(value) == null
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() || c == '.' || c == ',' }) },
        label = { Text(label) },
        singleLine = true,
        isError = isError || bad || (!allowEmpty && value.isBlank() && isError),
        supportingText = if (bad) ({ Text(L("Use digits, e.g. ", "Koristi cifre, npr. ") + Fmt.amountInput(1250)) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, isError: Boolean = false) {
    var picking by remember { mutableStateOf(false) }
    val bad = value.isNotBlank() && Parse.date(value) == null
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() || c == '.' || c == '/' || c == '-' }) },
        label = { Text(label) },
        placeholder = { Text(Fmt.datePattern) },
        singleLine = true,
        isError = isError || bad,
        supportingText = if (bad) ({ Text(L("Enter a date like ", "Unesi datum kao ") + Fmt.date(LocalDate(2026, 3, 15))) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        trailingIcon = { IconButton(onClick = { picking = true }) { Icon(Icons.Filled.CalendarMonth, L("Choose date", "Izaberi datum")) } },
        modifier = modifier.fillMaxWidth(),
    )
    if (picking) {
        val initial = Parse.date(value)?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        onChange(Fmt.date(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date))
                    }
                    picking = false
                }) { Text(L("OK", "U redu")) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(L("Cancel", "Otkaži")) } },
        ) { DatePicker(state = state) }
    }
}

// ---------------------------------------------------------------- layout

@Composable
fun MonthSelector(period: YearMonth, onChange: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { onChange(period.previous()) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, L("Previous month", "Prethodni mjesec")) }
        Text(period.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
        IconButton(onClick = { onChange(period.next()) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, L("Next month", "Sljedeći mjesec")) }
    }
}

@Composable
fun SectionCard(title: String?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
fun Tag(text: String, color: Color) {
    Box(Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    }
}

fun LocalDate.text() = Fmt.date(this)

/** A small (i) button that explains a field in a dialog. */
@Composable
fun InfoTip(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(androidx.compose.material.icons.Icons.Outlined.Info, title, tint = MaterialTheme.colorScheme.primary)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { open = false }) { Text(L("OK", "U redu")) } },
        )
    }
}
