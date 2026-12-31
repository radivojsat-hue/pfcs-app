package app.pfcs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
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

private val Navy = Color(0xFF22427A)
val Teal = Color(0xFF14B8A6)
val Coral = Color(0xFFFF7A59)
val Amber = Color(0xFFF5B841)
val IncomeColor = Color(0xFF16A34A)
val ExpenseColor = Color(0xFFE5484D)
val RefundColor = Color(0xFF2F80ED)
val TransferColor = Color(0xFF8E5CF7)
val UnsavedColor = Color(0xFFFFF59D)

/** Colours for chart slices; the last one is for "Other". */
val ChartColors = listOf(
    Color(0xFF4F7CFF), Coral, Teal, Amber, TransferColor, Color(0xFFEC4899),
    Color(0xFF22C55E), Color(0xFF0EA5E9), Color(0xFFB45309), Color(0xFF64748B),
)

/** Top of the dashboard: navy into blue into teal. */
val HeroBrush = Brush.linearGradient(listOf(Navy, Color(0xFF2563EB), Teal))

val LightColors = lightColorScheme(
    primary = Navy, onPrimary = Color.White, primaryContainer = Color(0xFFD9E4FF), onPrimaryContainer = Navy,
    secondary = Color(0xFF0F9D8F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCF3EE), onSecondaryContainer = Color(0xFF00423B),
    tertiary = Coral, background = Color(0xFFF3F5FB), surface = Color.White,
)
val DarkColors = darkColorScheme(
    primary = Color(0xFF9DB8FF), onPrimary = Color(0xFF0B1F4A), primaryContainer = Color(0xFF2B4A8A),
    secondary = Color(0xFF5EEAD4), secondaryContainer = Color(0xFF0F5E57), onSecondaryContainer = Color(0xFFCCF3EE),
    tertiary = Coral,
)

fun typeIcon(t: EntryType): ImageVector = when (t) {
    EntryType.Income -> Icons.AutoMirrored.Filled.TrendingUp
    EntryType.Expense -> Icons.AutoMirrored.Filled.TrendingDown
    EntryType.Refund -> Icons.AutoMirrored.Filled.Undo
    EntryType.Transfer -> Icons.Filled.SwapHoriz
}

/** Icon and colour of an account by its type. */
fun accountLook(type: String): Pair<ImageVector, Color> = when (type) {
    "Bank" -> Icons.Filled.AccountBalance to Color(0xFF4F7CFF)
    "Cash" -> Icons.Filled.Payments to IncomeColor
    "Savings" -> Icons.Filled.Savings to Amber
    "Credit card" -> Icons.Filled.CreditCard to Coral
    "Investment" -> Icons.AutoMirrored.Filled.ShowChart to TransferColor
    else -> Icons.Filled.AccountBalanceWallet to Teal
}

/** A round, softly tinted badge with an icon. */
@Composable
fun IconBadge(icon: ImageVector, color: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size).background(color.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = color, modifier = Modifier.size(size * 0.55f))
    }
}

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

    /** A Yes/No question; [onYes] runs after Yes. */
    fun ask(title: String, message: String, onYes: () -> Unit) {
        dialog = DialogState(title, message) { dialog = null; onYes() }
    }

    /** Runs slow work (network) outside the screen. */
    fun launch(block: suspend () -> Unit) { scope.launch { block() } }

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
fun DateField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, isError: Boolean = false, clearable: Boolean = false) {
    var picking by remember { mutableStateOf(false) }
    // Tapping anywhere on the field opens the calendar; the date is not typed by hand.
    val taps = remember { MutableInteractionSource() }
    LaunchedEffect(taps) {
        taps.interactions.collect { if (it is PressInteraction.Release) picking = true }
    }
    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        placeholder = { Text(Fmt.datePattern) },
        singleLine = true,
        isError = isError,
        interactionSource = taps,
        trailingIcon = {
            // A set filter date shows only the clear button (the field itself opens the calendar), so the date fits.
            if (clearable && value.isNotBlank()) {
                IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, L("Clear", "Obriši")) }
            } else {
                IconButton(onClick = { picking = true }) { Icon(Icons.Filled.CalendarMonth, L("Choose date", "Izaberi datum")) }
            }
        },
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
fun MonthSelector(period: YearMonth, onChange: (YearMonth) -> Unit, modifier: Modifier = Modifier, startDay: Int = 1) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { onChange(period.previous()) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, L("Previous month", "Prethodni mjesec")) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(period.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            // A month that does not start on the 1st shows the days it covers.
            if (startDay != 1) Text(periodDays(period, startDay), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        IconButton(onClick = { onChange(period.next()) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, L("Next month", "Sljedeći mjesec")) }
    }
}

/** "05.01.2027 – 04.02.2027": the days of a budget month. */
fun periodDays(period: YearMonth, startDay: Int): String = Fmt.date(period.first(startDay)) + " – " + Fmt.date(period.last(startDay))

@Composable
fun SectionCard(title: String?, modifier: Modifier = Modifier, accent: Color = Teal, content: @Composable () -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(width = 4.dp, height = 16.dp).background(accent, RoundedCornerShape(2.dp)))
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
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

/** Tips shown once at the top of a screen; the ids of closed tips are kept in the preferences. */
class Tips(val seen: Set<String>, val close: (String) -> Unit)

val LocalTips = androidx.compose.runtime.compositionLocalOf { Tips(emptySet()) {} }

/** A one-time tip with a close button. Once closed it stays hidden until Help brings tips back. */
@Composable
fun TipCard(id: String, text: String, modifier: Modifier = Modifier) {
    val tips = LocalTips.current
    if (id in tips.seen) return
    HintCard(text, modifier, onClose = { tips.close(id) })
}

fun tipOpen(tips: Tips, id: String) = id !in tips.seen

/** A soft card that tells the person what to do: a tip (with a close button) or a hint for an empty screen. */
@Composable
fun HintCard(text: String, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
    val tip = onClose != null
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = (if (tip) Amber else Teal).copy(alpha = 0.16f)),
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = if (tip) 4.dp else 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                if (tip) androidx.compose.material.icons.Icons.Outlined.Lightbulb else androidx.compose.material.icons.Icons.Outlined.Info,
                null, Modifier.padding(top = 1.dp).size(22.dp), tint = if (tip) Color(0xFFD08A00) else Teal,
            )
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (onClose != null) IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(androidx.compose.material.icons.Icons.Filled.Close, L("Close", "Zatvori"), Modifier.size(18.dp))
            }
        }
    }
}

/** A text field that suggests earlier payees while typing; picking one can also fill in its category. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayeeField(value: String, onChange: (String) -> Unit, hints: List<app.pfcs.core.PayeeHint>, onPick: (app.pfcs.core.PayeeHint) -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    var closed by remember { mutableStateOf(false) }
    val typed = value.trim()
    val matches = if (typed.isEmpty()) emptyList()
    else hints.filter { it.name.contains(typed, ignoreCase = true) && !it.name.equals(typed, ignoreCase = true) }
        .sortedBy { !it.name.startsWith(typed, ignoreCase = true) }.take(5)
    val open = focused && !closed && matches.isNotEmpty()
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { if (!it) closed = true }, modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = { onChange(it); closed = false },
            label = { Text(L("Payee", "Primalac")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable)
                .onFocusChanged { focused = it.isFocused },
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { closed = true }) {
            matches.forEach { h ->
                DropdownMenuItem(text = { Text(h.name) }, onClick = { onPick(h); closed = true })
            }
        }
    }
}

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
