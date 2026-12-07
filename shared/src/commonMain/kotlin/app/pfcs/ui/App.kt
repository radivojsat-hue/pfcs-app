package app.pfcs.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.pfcs.core.Fmt
import app.pfcs.core.InMemoryPrefs
import app.pfcs.core.Pfcs
import app.pfcs.core.Prefs
import app.pfcs.core.PrefsStore
import app.pfcs.core.ThemeMode
import app.pfcs.core.YearMonth
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/** What only the phone can do. */
interface Platform {
    /** Lets the person choose where to save [text] (suggested name [fileName]). */
    fun saveFile(fileName: String, text: String)

    /** Lets the person pick a file; [onText] gets its content. */
    fun openFile(onText: (String) -> Unit)

    val appVersion: String get() = "dev"

    /** True when the phone has a screen lock or biometrics the app can ask for. */
    val canLock: Boolean get() = false

    /** Asks for fingerprint, face or the phone PIN; [onResult] gets true when it succeeded. */
    fun authenticate(onResult: (Boolean) -> Unit) = onResult(true)
}

fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

enum class Tab(val label: String, val icon: ImageVector) {
    Dashboard("Dashboard", Icons.Filled.Dashboard),
    History("Transactions", Icons.AutoMirrored.Filled.ReceiptLong),
    Budget("Budget", Icons.Filled.PieChart),
    Setup("Setup", Icons.Filled.AccountBalance),
}

private enum class Page(val title: String) { Settings("Settings"), Help("Help") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PfcsApp(pfcs: Pfcs, platform: Platform, prefsStore: PrefsStore = remember { InMemoryPrefs() }, appName: String = "PFCS") {
    var prefs by remember { mutableStateOf(prefsStore.load().also { Fmt.apply(it) }) }
    fun setPrefs(p: Prefs) {
        prefsStore.save(p)
        Fmt.apply(p)
        prefs = p
    }
    val dark = when (prefs.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors) {
        var unlocked by rememberSaveable { mutableStateOf(!prefs.appLock) }
        if (!unlocked) {
            LockScreen(appName) { platform.authenticate { ok -> if (ok) unlocked = true } }
            return@MaterialTheme
        }

        val ledger by pfcs.ledger.collectAsState()
        val snackbar = remember { SnackbarHostState() }
        val runner = rememberRunner(snackbar)
        var tab by rememberSaveable { mutableStateOf(Tab.Dashboard) }
        var period by remember { mutableStateOf(YearMonth.of(today())) }
        // null = no form open; "" = new entry; an ID = editing that record
        var entry by rememberSaveable { mutableStateOf<String?>(null) }
        var page by rememberSaveable { mutableStateOf<Page?>(null) }
        val title = when {
            entry != null -> if (entry!!.isEmpty()) "New entry" else "Edit $entry"
            page != null -> page!!.title
            tab == Tab.Dashboard -> appName
            else -> tab.label
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        if (entry != null || page != null) {
                            IconButton(onClick = { if (entry != null) entry = null else page = null }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                        }
                    },
                    actions = {
                        if (entry == null && page == null) {
                            IconButton(onClick = { page = Page.Help }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, "Help") }
                            IconButton(onClick = { page = Page.Settings }) { Icon(Icons.Filled.Settings, "Settings") }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = MaterialTheme.colorScheme.onPrimary,
                        navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                        actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            },
            bottomBar = {
                if (entry == null && page == null) NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(selected = tab == t, onClick = { tab = t },
                            icon = { Icon(t.icon, null) }, label = { Text(t.label) })
                    }
                }
            },
            floatingActionButton = {
                if (entry == null && page == null && (tab == Tab.Dashboard || tab == Tab.History)) {
                    ExtendedFloatingActionButton(onClick = { entry = "" }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") })
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            val m = Modifier.padding(padding)
            // A new date or number format redraws every screen.
            key(prefs.dateStyle, prefs.numberStyle) {
                when {
                    entry != null -> EntryScreen(pfcs, ledger, runner, editId = entry!!.ifEmpty { null }, onClose = { entry = null }, modifier = m, prefs = prefs)
                    page == Page.Settings -> SettingsScreen(pfcs, ledger, runner, platform, prefs, ::setPrefs, { page = Page.Help }, m)
                    page == Page.Help -> HelpScreen(m)
                    tab == Tab.Dashboard -> DashboardScreen(ledger, period, { period = it }, m)
                    tab == Tab.History -> HistoryScreen(pfcs, ledger, runner, onEdit = { entry = it }, modifier = m)
                    tab == Tab.Budget -> BudgetScreen(pfcs, ledger, runner, period, { period = it }, m)
                    tab == Tab.Setup -> SetupScreen(pfcs, ledger, runner, platform, m)
                }
            }
        }
        runner.Dialogs()
    }
}


@Composable
private fun LockScreen(appName: String, unlock: () -> Unit) {
    LaunchedEffect(Unit) { unlock() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Text("$appName is locked", style = MaterialTheme.typography.titleLarge)
            Button(onClick = unlock) { Text("Unlock") }
        }
    }
}
