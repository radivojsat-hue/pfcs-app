package app.pfcs.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import app.pfcs.core.Pfcs
import app.pfcs.core.YearMonth
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/** What only the phone can do: open and save files chosen by the person. */
interface Platform {
    /** Lets the person choose where to save [text] (suggested name [fileName]). */
    fun saveFile(fileName: String, text: String)

    /** Lets the person pick a file; [onText] gets its content. */
    fun openFile(onText: (String) -> Unit)
}

fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

enum class Tab(val label: String, val icon: ImageVector) {
    Dashboard("Dashboard", Icons.Filled.Dashboard),
    History("Transactions", Icons.AutoMirrored.Filled.ReceiptLong),
    Budget("Budget", Icons.Filled.PieChart),
    Setup("Setup", Icons.Filled.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PfcsApp(pfcs: Pfcs, platform: Platform, appName: String = "PFCS") {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors) {
        val ledger by pfcs.ledger.collectAsState()
        val snackbar = remember { SnackbarHostState() }
        val runner = rememberRunner(snackbar)
        var tab by rememberSaveable { mutableStateOf(Tab.Dashboard) }
        var period by remember { mutableStateOf(YearMonth.of(today())) }
        // null = no form open; "" = new entry; an ID = editing that record
        var entry by rememberSaveable { mutableStateOf<String?>(null) }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (entry != null) (if (entry!!.isEmpty()) "New entry" else "Edit $entry") else if (tab == Tab.Dashboard) appName else tab.label) },
                    navigationIcon = {
                        if (entry != null) IconButton(onClick = { entry = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = MaterialTheme.colorScheme.onPrimary,
                        navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            },
            bottomBar = {
                if (entry == null) NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(selected = tab == t, onClick = { tab = t },
                            icon = { Icon(t.icon, null) }, label = { Text(t.label) })
                    }
                }
            },
            floatingActionButton = {
                if (entry == null && (tab == Tab.Dashboard || tab == Tab.History)) {
                    ExtendedFloatingActionButton(onClick = { entry = "" }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") })
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            val m = Modifier.padding(padding)
            when {
                entry != null -> EntryScreen(pfcs, ledger, runner, editId = entry!!.ifEmpty { null }, onClose = { entry = null }, modifier = m)
                tab == Tab.Dashboard -> DashboardScreen(ledger, period, { period = it }, m)
                tab == Tab.History -> HistoryScreen(pfcs, ledger, runner, onEdit = { entry = it }, modifier = m)
                tab == Tab.Budget -> BudgetScreen(pfcs, ledger, runner, period, { period = it }, m)
                tab == Tab.Setup -> SetupScreen(pfcs, ledger, runner, platform, m)
            }
        }
        runner.Dialogs()
    }
}
