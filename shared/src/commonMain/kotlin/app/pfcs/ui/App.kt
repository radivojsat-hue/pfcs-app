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
import androidx.compose.runtime.CompositionLocalProvider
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
import app.pfcs.core.L
import app.pfcs.core.AppLanguage
import app.pfcs.core.Fmt
import app.pfcs.core.days
import app.pfcs.core.I18n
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

    /** Language of the phone (or the Android 13+ per-app language), e.g. "sr", "bs", "en". */
    val phoneLanguage: String get() = androidx.compose.ui.text.intl.Locale.current.toLanguageTag()

    /** Tells the phone about the language chosen in Settings (Android 13+ per-app language). */
    fun setAppLanguage(choice: AppLanguage) {}

    /** Asks for fingerprint, face or the phone PIN; [onResult] gets true when it succeeded. */
    fun authenticate(onResult: (Boolean) -> Unit) = onResult(true)

    /** Google Drive backup; null where it is not available. */
    val cloud: CloudBackup? get() = null
}

fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

enum class Tab(val icon: ImageVector) {
    Dashboard(Icons.Filled.Dashboard),
    History(Icons.AutoMirrored.Filled.ReceiptLong),
    Budget(Icons.Filled.PieChart),
    Setup(Icons.Filled.AccountBalance);

    val label: String
        get() = when (this) {
            Dashboard -> L("Dashboard", "Pregled")
            History -> L("Transactions", "Transakcije")
            Budget -> L("Budget", "Budžet")
            Setup -> L("Accounts", "Računi")
        }
}

private enum class Page { Settings, Help, Licenses;
    val title: String get() = when (this) {
        Settings -> L("Settings", "Postavke")
        Help -> L("Help", "Pomoć")
        Licenses -> L("Open-source licences", "Licence otvorenog koda")
    }
    /** Where Back goes from this page: the licences open from Settings. */
    val back: Page? get() = if (this == Licenses) Settings else null
}

private const val COPY = "copy:"
private const val RECURRING = "rec:"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PfcsApp(pfcs: Pfcs, platform: Platform, prefsStore: PrefsStore = remember { InMemoryPrefs() }, appName: String = "Sojka", showSplash: Boolean = true) {
    var prefs by remember { mutableStateOf(prefsStore.load().also { Fmt.apply(it) }) }
    fun setPrefs(p: Prefs) {
        prefsStore.save(p)
        Fmt.apply(p)
        prefs = p
    }
    /** For steps that finish later (network): changes the latest saved prefs, not an old copy. */
    fun updatePrefs(f: (Prefs) -> Prefs) = setPrefs(f(prefsStore.load()))
    val lang = I18n.resolve(prefs.language, platform.phoneLanguage)
    I18n.lang = lang
    LaunchedEffect(lang) { pfcs.localizeDefaults(lang) }
    val dark = when (prefs.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors) {
        var splash by rememberSaveable { mutableStateOf(showSplash) }
        if (splash) {
            SplashScreen { splash = false }
            return@MaterialTheme
        }
        var unlocked by rememberSaveable { mutableStateOf(!prefs.appLock) }
        if (!unlocked) {
            LockScreen(appName) { platform.authenticate { ok -> if (ok) unlocked = true } }
            return@MaterialTheme
        }

        val ledger by pfcs.ledger.collectAsState()
        val snackbar = remember { SnackbarHostState() }
        val runner = rememberRunner(snackbar)

        // Google Drive: a backup a few seconds after the data changes.
        val cloud = platform.cloud
        LaunchedEffect(ledger, prefs.googleAccount, prefs.cloudAuto) {
            if (cloud == null || prefs.googleAccount == null || !prefs.cloudAuto) return@LaunchedEffect
            kotlinx.coroutines.delay(4000)
            backupIfChanged(cloud, pfcs, prefsStore.load(), ::updatePrefs)
        }

        var intro by rememberSaveable { mutableStateOf(!prefs.introSeen) }
        if (intro) {
            IntroScreen(pfcs, runner, platform, ::updatePrefs) {
                updatePrefs { it.copy(introSeen = true) }
                intro = false
            }
            runner.Dialogs()
            return@MaterialTheme
        }
        var tab by rememberSaveable { mutableStateOf(Tab.Dashboard) }
        // The budget month shown on Dashboard and Budget; it follows the month start day from Settings.
        var period by remember(ledger.settings.monthStartDay) { mutableStateOf(YearMonth.of(today(), ledger.settings.monthStartDay)) }
        // null = no form open; "" = new entry; an ID = editing that record; "copy:ID" = new entry copied from that record
        var entry by rememberSaveable { mutableStateOf<String?>(null) }
        var page by rememberSaveable { mutableStateOf<Page?>(null) }
        // Set when a category on the Dashboard opens its transactions.
        var historyFilter by remember { mutableStateOf<CategoryFilter?>(null) }
        val title = when {
            entry != null -> if (entry!!.isEmpty() || entry!!.startsWith(RECURRING)) L("New entry", "Novi unos") else if (entry!!.startsWith(COPY)) L("Copy of ", "Kopija ") + entry!!.removePrefix(COPY) else L("Edit ", "Izmjena ") + entry
            page != null -> page!!.title
            tab == Tab.Dashboard -> appName
            else -> tab.label
        }

        // Phone Back: close the form or page, then go to the Dashboard; on the Dashboard the app closes.
        SystemBack(entry != null || page != null || tab != Tab.Dashboard) {
            when {
                entry != null -> entry = null
                page != null -> page = page!!.back
                else -> tab = Tab.Dashboard
            }
        }

        CompositionLocalProvider(LocalTips provides Tips(prefs.tipsSeen) { id -> updatePrefs { it.copy(tipsSeen = it.tipsSeen + id) } }) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        if (entry == null && page == null && tab == Tab.Dashboard) BrandTitle(appName, MaterialTheme.colorScheme.onPrimary)
                        else Text(title)
                    },
                    navigationIcon = {
                        if (entry != null || page != null) {
                            IconButton(onClick = { if (entry != null) entry = null else page = page?.back }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, L("Back", "Nazad"))
                            }
                        }
                    },
                    actions = {
                        if (entry == null && page == null) {
                            IconButton(onClick = { page = Page.Help }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, L("Help", "Pomoć")) }
                            IconButton(onClick = { page = Page.Settings }) { Icon(Icons.Filled.Settings, L("Settings", "Postavke")) }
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
                        NavigationBarItem(selected = tab == t, onClick = { tab = t; historyFilter = null },
                            icon = { Icon(t.icon, null) }, label = { Text(t.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) })
                    }
                }
            },
            floatingActionButton = {
                if (entry == null && page == null && (tab == Tab.Dashboard || tab == Tab.History)) {
                    ExtendedFloatingActionButton(onClick = { entry = "" }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text(L("Add", "Dodaj")) })
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            val m = Modifier.padding(padding)
            // A new date or number format redraws every screen.
            key(prefs.dateStyle, prefs.numberStyle, lang) {
                when {
                    entry != null -> {
                        val e = entry!!
                        val copy = e.startsWith(COPY)
                        val rec = e.takeIf { it.startsWith(RECURRING) }?.removePrefix(RECURRING)?.split('|')
                            ?.let { it[0] to kotlinx.datetime.LocalDate.parse(it[1]) }
                        EntryScreen(pfcs, ledger, runner, editId = if (copy || rec != null) null else e.ifEmpty { null }, onClose = { entry = null },
                            modifier = m, prefs = prefs, copyFrom = if (copy) e.removePrefix(COPY) else null, fromRecurring = rec)
                    }
                    page == Page.Settings -> SettingsScreen(pfcs, ledger, runner, platform, prefs, ::setPrefs, { page = Page.Help }, m, update = ::updatePrefs,
                        onLicenses = { page = Page.Licenses })
                    page == Page.Licenses -> LicensesScreen(m)
                    page == Page.Help -> HelpScreen(m, onIntro = { page = null; intro = true },
                        onTips = { updatePrefs { it.copy(tipsSeen = emptySet()) }; page = null; tab = Tab.Dashboard })
                    tab == Tab.Dashboard -> DashboardScreen(ledger, period, { period = it }, m, onCategory = { val d = ledger.days(period); historyFilter = CategoryFilter(it, d.start, d.endInclusive); tab = Tab.History },
                        pfcs = pfcs, runner = runner, onRecurring = { id, date -> entry = "$RECURRING$id|$date" })
                    tab == Tab.History -> HistoryScreen(pfcs, ledger, runner, onEdit = { entry = it }, modifier = m, onCopy = { entry = COPY + it }, filter = historyFilter)
                    tab == Tab.Budget -> BudgetScreen(pfcs, ledger, runner, period, { period = it }, m)
                    tab == Tab.Setup -> SetupScreen(pfcs, ledger, runner, platform, m)
                }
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
            BrandIcon(96.dp)
            Text(L("$appName is locked", "$appName je zaključan"), style = MaterialTheme.typography.titleLarge)
            Button(onClick = unlock) { Text(L("Unlock", "Otključaj")) }
        }
    }
}
