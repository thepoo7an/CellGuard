package io.github.thepoo7an.cellguard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.thepoo7an.cellguard.feature.dashboard.DashboardScreen
import io.github.thepoo7an.cellguard.feature.dashboard.DashboardViewModel
import io.github.thepoo7an.cellguard.feature.network.DiagnosticsScreen
import io.github.thepoo7an.cellguard.feature.network.DiagnosticsViewModel
import io.github.thepoo7an.cellguard.feature.reports.SessionReportScreen
import io.github.thepoo7an.cellguard.feature.sessions.SessionsScreen
import io.github.thepoo7an.cellguard.feature.sessions.SessionsViewModel
import io.github.thepoo7an.cellguard.feature.settings.SettingsScreen
import io.github.thepoo7an.cellguard.feature.settings.SettingsViewModel
import io.github.thepoo7an.cellguard.feature.signal.CellularScreen
import io.github.thepoo7an.cellguard.feature.signal.CellularViewModel
import io.github.thepoo7an.cellguard.ui.theme.RadarBackground
import io.github.thepoo7an.cellguard.ui.theme.RadarSurface
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmber
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmberContainer
import io.github.thepoo7an.cellguard.ui.theme.TextSecondary

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_CELLULAR = "cellular"
const val ROUTE_DIAGNOSTICS = "diagnostics"
const val ROUTE_SESSIONS = "sessions"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_SESSION_REPORT = "session_report/{sessionId}"

private data class TopLevelDestination(
  val route: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
)

private val TopDestinations = listOf(
  TopLevelDestination(ROUTE_DASHBOARD, "Modem", Icons.Filled.WifiTethering, Icons.Outlined.WifiTethering),
  TopLevelDestination(ROUTE_CELLULAR, "Cellular", Icons.Filled.CellTower, Icons.Outlined.CellTower),
  TopLevelDestination(ROUTE_DIAGNOSTICS, "Diagnostics", Icons.Filled.NetworkCheck, Icons.Outlined.NetworkCheck),
  TopLevelDestination(ROUTE_SESSIONS, "Sessions", Icons.Filled.History, Icons.Outlined.History),
  TopLevelDestination(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
)

@Composable
fun CellGuardApp(container: AppContainer) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD

  val dashboardVm: DashboardViewModel = viewModel(factory = DashboardViewModel.factory(container))
  val cellularVm: CellularViewModel = viewModel(factory = CellularViewModel.factory(container))
  val diagnosticsVm: DiagnosticsViewModel = viewModel(factory = DiagnosticsViewModel.factory(container))
  val sessionsVm: SessionsViewModel = viewModel(factory = SessionsViewModel.factory(container))
  val settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container))

  var permissionTick by remember { mutableIntStateOf(0) }

  val requiredPermissions = remember {
    buildList {
      add(Manifest.permission.ACCESS_FINE_LOCATION)
      add(Manifest.permission.READ_PHONE_STATE)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
      }
    }.toTypedArray()
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) {
    permissionTick++
    dashboardVm.onResumeTelemetry()
    dashboardVm.refreshHotspotAndNetwork()
  }

  val missingPermissionsSummary = remember(permissionTick) {
    val missing = mutableListOf<String>()
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
      missing.add("Fine Location (Cell ID, PCI, Band, RSRP)")
    }
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
      missing.add("Phone State (5G/LTE network type)")
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
      missing.add("Notifications (Session status & quality alerts)")
    }
    if (missing.isEmpty()) null else "Optional runtime permissions needed for full telemetry: ${missing.joinToString(", ")}."
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          permissionTick++
          dashboardVm.onResumeTelemetry()
        }
        Lifecycle.Event.ON_STOP -> dashboardVm.onAppBackgrounded()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val navigateToTopLevel: (String) -> Unit = { route ->
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavigationRail = maxWidth >= 600.dp
    val showBottomBar = !useNavigationRail && !currentRoute.startsWith("session_report")

    Scaffold(
      containerColor = RadarBackground,
      contentWindowInsets = WindowInsets.safeDrawing,
      bottomBar = {
        if (showBottomBar) {
          NavigationBar(
            containerColor = RadarSurface,
            tonalElevation = 2.dp,
          ) {
            TopDestinations.forEach { dest ->
              val selected = currentRoute == dest.route
              NavigationBarItem(
                selected = selected,
                onClick = { navigateToTopLevel(dest.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = dest.label,
                  )
                },
                label = { Text(dest.label, maxLines = 1) },
                modifier = Modifier.testTag("nav_${dest.route}"),
                colors = NavigationBarItemDefaults.colors(
                  selectedIconColor = TacticalAmber,
                  selectedTextColor = TacticalAmber,
                  indicatorColor = TacticalAmberContainer,
                  unselectedIconColor = TextSecondary,
                  unselectedTextColor = TextSecondary,
                ),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useNavigationRail) {
          NavigationRail(containerColor = RadarSurface) {
            TopDestinations.forEach { dest ->
              val selected = currentRoute == dest.route ||
                (dest.route == ROUTE_SESSIONS && currentRoute.startsWith("session_report"))
              NavigationRailItem(
                selected = selected,
                onClick = { navigateToTopLevel(dest.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = dest.label,
                  )
                },
                label = { Text(dest.label) },
                modifier = Modifier.testTag("rail_${dest.route}"),
                colors = NavigationRailItemDefaults.colors(
                  selectedIconColor = TacticalAmber,
                  selectedTextColor = TacticalAmber,
                  indicatorColor = TacticalAmberContainer,
                  unselectedIconColor = TextSecondary,
                  unselectedTextColor = TextSecondary,
                ),
              )
            }
          }
        }

        Box(
          modifier = Modifier.weight(1f).fillMaxSize(),
          contentAlignment = Alignment.TopCenter,
        ) {
          NavHost(
            navController = navController,
            startDestination = ROUTE_DASHBOARD,
            modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
          ) {
            composable(ROUTE_DASHBOARD) {
              DashboardScreen(
                viewModel = dashboardVm,
                missingPermissionsSummary = missingPermissionsSummary,
                onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                onOpenDiagnostics = { navigateToTopLevel(ROUTE_DIAGNOSTICS) },
                onOpenActiveReport = { id -> navController.navigate("session_report/$id") },
              )
            }
            composable(ROUTE_CELLULAR) {
              CellularScreen(
                viewModel = cellularVm,
                missingPermissionsSummary = missingPermissionsSummary,
                onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
              )
            }
            composable(ROUTE_DIAGNOSTICS) {
              DiagnosticsScreen(viewModel = diagnosticsVm)
            }
            composable(ROUTE_SESSIONS) {
              SessionsScreen(
                viewModel = sessionsVm,
                onSelectSession = { id -> navController.navigate("session_report/$id") },
              )
            }
            composable(
              route = ROUTE_SESSION_REPORT,
              arguments = listOf(navArgument("sessionId") { type = NavType.StringType }),
            ) { entry ->
              val sessionId = entry.arguments?.getString("sessionId").orEmpty()
              SessionReportScreen(
                sessionId = sessionId,
                viewModel = sessionsVm,
                onNavigateBack = { navController.popBackStack() },
              )
            }
            composable(ROUTE_SETTINGS) {
              SettingsScreen(viewModel = settingsVm)
            }
          }
        }
      }
    }
  }
}
