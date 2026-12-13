package it.ergin.obdscanner

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dagger.hilt.android.AndroidEntryPoint
import it.ergin.obdscanner.ui.connect.ConnectScreen
import it.ergin.obdscanner.ui.dashboard.DashboardScreen
import it.ergin.obdscanner.ui.dpf.DpfScreen
import it.ergin.obdscanner.ui.dtc.DtcScreen
import it.ergin.obdscanner.ui.injectors.InjectorsScreen
import it.ergin.obdscanner.ui.logs.LOG_FILE_ARG
import it.ergin.obdscanner.ui.logs.LogViewerScreen
import it.ergin.obdscanner.ui.logs.LogsScreen
import it.ergin.obdscanner.ui.more.MoreEntry
import it.ergin.obdscanner.ui.more.MoreScreen
import it.ergin.obdscanner.ui.oil.OilScreen
import it.ergin.obdscanner.ui.sensors.SensorsScreen
import it.ergin.obdscanner.ui.settings.SettingsScreen
import it.ergin.obdscanner.ui.statistics.StatisticsScreen
import it.ergin.obdscanner.ui.theme.ObdScannerTheme
import it.ergin.obdscanner.ui.tools.ToolsScreen

sealed class Screen(val route: String, val labelRes: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    object Connect : Screen("connect", R.string.nav_connessione, Icons.Filled.BluetoothSearching)
    object Dashboard : Screen("dashboard", R.string.nav_dashboard, Icons.Filled.Speed)
    object Sensors : Screen("sensors", R.string.nav_sensori, Icons.Filled.Sensors)
    object Dpf : Screen("dpf", R.string.nav_dpf, Icons.Filled.LocalFireDepartment)
    object Dtc : Screen("dtc", R.string.nav_errori, Icons.Filled.Warning)
    object Logs : Screen("logs", R.string.nav_log, Icons.Filled.History)
    object Tools : Screen("tools", R.string.nav_strumenti, Icons.Filled.Build)
    object Oil : Screen("oil", R.string.nav_olio, Icons.Filled.OilBarrel)
    object Injectors : Screen("injectors", R.string.nav_iniettori, Icons.Filled.Tune)
    object Statistics : Screen("statistics", R.string.nav_statistiche, Icons.Filled.BarChart)
    object Settings : Screen("settings", R.string.nav_impostazioni, Icons.Filled.Settings)
    object More : Screen("more", R.string.nav_altro, Icons.Filled.MoreHoriz)
}

/** Visualizzatore di un file di log: `logs/view/{fileName}`. */
private const val LOG_VIEWER_ROUTE = "logs/view/{$LOG_FILE_ARG}"

private fun logViewerRoute(fileName: String) = "logs/view/${Uri.encode(fileName)}"

private val bottomNavItems = listOf(
    Screen.Connect,
    Screen.Dashboard,
    Screen.Dpf,
    Screen.Dtc,
    Screen.More,
)

private val moreEntries = listOf(
    MoreEntry(Screen.Statistics.route, R.string.nav_statistiche, R.string.altro_statistiche_desc, Icons.Filled.BarChart),
    MoreEntry(Screen.Sensors.route, R.string.nav_sensori, R.string.altro_sensori_desc, Icons.Filled.Sensors),
    MoreEntry(Screen.Logs.route, R.string.nav_log, R.string.altro_log_desc, Icons.Filled.History),
    MoreEntry(Screen.Tools.route, R.string.nav_strumenti, R.string.altro_strumenti_desc, Icons.Filled.Build),
    MoreEntry(Screen.Oil.route, R.string.nav_olio, R.string.altro_olio_desc, Icons.Filled.OilBarrel),
    MoreEntry(Screen.Injectors.route, R.string.nav_iniettori, R.string.altro_iniettori_desc, Icons.Filled.Tune),
    MoreEntry(Screen.Settings.route, R.string.nav_impostazioni, R.string.altro_impostazioni_desc, Icons.Filled.Settings),
)

/** Rotte che appartengono al menu "Altro" (per evidenziare il pulsante giusto). */
private val moreRoutes = moreEntries.map { it.route }.toSet() + Screen.More.route + LOG_VIEWER_ROUTE

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ObdScannerTheme {
                ObdScannerApp()
            }
        }
    }
}

/** Navigazione tra le schede principali: una sola copia per scheda nello stack. */
private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Torna all'elenco del menu "Altro" (che resta nello stack sotto le sue pagine). */
private fun NavHostController.backToMoreList() {
    if (!popBackStack(Screen.More.route, inclusive = false)) navigateToTab(Screen.More.route)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObdScannerApp() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    // Pagina aperta dal menu "Altro": barra in alto con freccia per tornare all'elenco.
    val moreEntry = moreEntries.firstOrNull { it.route == currentRoute }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            if (moreEntry != null) {
                TopAppBar(
                    title = { Text(stringResource(moreEntry.titleRes)) },
                    navigationIcon = {
                        IconButton(onClick = { navController.backToMoreList() }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.indietro),
                            )
                        }
                    },
                )
            }
        },
        bottomBar = {
            NavigationBar {
                bottomNavItems.forEach { screen ->
                    val selected = when (screen) {
                        Screen.More -> currentRoute in moreRoutes
                        else -> currentRoute == screen.route
                    }
                    NavigationBarItem(
                        icon = { Icon(screen.icon, contentDescription = null) },
                        label = { Text(stringResource(screen.labelRes), maxLines = 1) },
                        selected = selected,
                        onClick = {
                            // Già dentro "Altro": il tasto riporta all'elenco invece di restare sulla pagina.
                            if (screen == Screen.More && currentRoute in moreRoutes) {
                                navController.backToMoreList()
                            } else {
                                navController.navigateToTab(screen.route)
                            }
                        },
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Connect.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Connect.route) { ConnectScreen() }
            composable(Screen.Dashboard.route) {
                DashboardScreen(
                    onOpenErrors = { navController.navigateToTab(Screen.Dtc.route) },
                    onOpenDpf = { navController.navigateToTab(Screen.Dpf.route) },
                    onOpenConnection = { navController.navigateToTab(Screen.Connect.route) },
                )
            }
            composable(Screen.Dpf.route) { DpfScreen() }
            composable(Screen.Dtc.route) { DtcScreen() }
            composable(Screen.More.route) {
                MoreScreen(entries = moreEntries, onOpen = { navController.navigate(it) })
            }
            composable(Screen.Sensors.route) { SensorsScreen() }
            composable(Screen.Logs.route) {
                LogsScreen(onOpenLog = { navController.navigate(logViewerRoute(it)) })
            }
            composable(
                route = LOG_VIEWER_ROUTE,
                arguments = listOf(navArgument(LOG_FILE_ARG) { type = NavType.StringType }),
            ) {
                LogViewerScreen(onBack = { navController.popBackStack() })
            }
            composable(Screen.Tools.route) { ToolsScreen() }
            composable(Screen.Oil.route) { OilScreen() }
            composable(Screen.Injectors.route) { InjectorsScreen() }
            composable(Screen.Statistics.route) { StatisticsScreen() }
            composable(Screen.Settings.route) { SettingsScreen() }
        }
    }
}
