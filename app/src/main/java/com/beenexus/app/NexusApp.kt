package com.beenexus.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.beenexus.appContainer
import com.beenexus.core.models.ModuleId
import com.beenexus.core.preferences.AppSettings
import com.beenexus.design.NexusBackground
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusTheme
import com.beenexus.features.besthive.BestHiveScreen
import com.beenexus.features.dashboard.DashboardScreen
import com.beenexus.features.launch.LaunchScreen
import com.beenexus.features.macro.MacroScreen
import com.beenexus.features.modules.ModuleHost
import com.beenexus.features.modules.ModulesScreen
import com.beenexus.features.settings.SettingsScreen
import com.beenexus.features.smartfarm.SmartFarmScreen
import com.beenexus.features.statistics.StatisticsScreen

enum class TopDestination(val route: String, val label: String, val icon: ImageVector) {
    DASHBOARD("dashboard", "Dashboard", Icons.Rounded.Dashboard),
    MODULES("modules", "Modules", Icons.Rounded.GridView),
    BEST_HIVE("besthive", "Best Hive", Icons.Rounded.AutoAwesome),
    SMART_FARM("smartfarm", "Smart Farm", Icons.Rounded.Grass),
    STATISTICS("statistics", "Stats", Icons.Rounded.BarChart),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings)
}

/** Главный экран — кнопка запуска панели; остальное — «Расширенный режим». */
const val LAUNCH_ROUTE = "launch"

private fun NavHostController.navigateTop(route: String) = navigate(route) {
    popUpTo(TopDestination.DASHBOARD.route) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun NexusApp() {
    val container = LocalContext.current.appContainer
    val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
    NexusTheme(reduceMotion = settings.reduceMotion) {
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route
        val current = TopDestination.entries.firstOrNull { it.route == route }
            ?: if (route?.startsWith("module/") == true || route == "macro") TopDestination.MODULES else TopDestination.DASHBOARD
        val duration = if (settings.reduceMotion) 0 else 280

        NexusBackground {
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = { if (route != LAUNCH_ROUTE) NexusBottomBar(current) { nav.navigateTop(it.route) } }
            ) { padding ->
                NavHost(
                    navController = nav,
                    startDestination = LAUNCH_ROUTE,
                    modifier = Modifier.padding(padding),
                    enterTransition = { fadeIn(tween(duration)) + slideInVertically(tween(duration)) { it / 24 } },
                    exitTransition = { fadeOut(tween(duration / 2)) },
                    popEnterTransition = { fadeIn(tween(duration)) },
                    popExitTransition = { fadeOut(tween(duration / 2)) }
                ) {
                    val openModule: (ModuleId) -> Unit = { nav.navigate("module/${it.name}") }
                    composable(LAUNCH_ROUTE) { LaunchScreen(onAdvanced = { nav.navigate(TopDestination.DASHBOARD.route) }) }
                    composable(TopDestination.DASHBOARD.route) {
                        DashboardScreen(onOpenModule = openModule, onOpenRoute = { nav.navigateTop(it) })
                    }
                    composable(TopDestination.MODULES.route) { ModulesScreen(onOpen = openModule, onOpenMacro = { nav.navigate("macro") }) }
                    composable("macro") { MacroScreen(onBack = { nav.popBackStack() }) }
                    composable(TopDestination.BEST_HIVE.route) { BestHiveScreen() }
                    composable(TopDestination.SMART_FARM.route) { SmartFarmScreen(onOpenModule = openModule, onOpenRoute = { nav.navigateTop(it) }) }
                    composable(TopDestination.STATISTICS.route) { StatisticsScreen() }
                    composable(TopDestination.SETTINGS.route) { SettingsScreen() }
                    composable(
                        "module/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                        enterTransition = { fadeIn(tween(duration)) + slideInHorizontally(tween(duration)) { it / 6 } },
                        popExitTransition = { fadeOut(tween(duration / 2)) + slideOutHorizontally(tween(duration)) { it / 6 } }
                    ) { back ->
                        val id = ModuleId.fromName(back.arguments?.getString("id").orEmpty())
                        ModuleHost(id, onBack = { nav.popBackStack() }, onOpenModule = openModule)
                    }
                }
            }
        }
    }
}

@Composable
private fun NexusBottomBar(current: TopDestination, onSelect: (TopDestination) -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(NexusColors.Graphite2.copy(alpha = 0.92f))
            .border(1.dp, NexusColors.GlassBorder, shape)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TopDestination.entries.forEach { dest ->
            val selected = dest == current
            val bg by animateColorAsState(if (selected) NexusColors.Violet.copy(alpha = 0.28f) else Color.Transparent, label = "navBg")
            val tint by animateColorAsState(if (selected) NexusColors.Gold else NexusColors.TextSecondary, label = "navTint")
            Row(
                Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(bg)
                    .clickable { onSelect(dest) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(dest.icon, contentDescription = dest.label, tint = tint, modifier = Modifier.size(22.dp))
                AnimatedVisibility(selected, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                    Row {
                        Spacer(Modifier.width(6.dp))
                        Text(dest.label, style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary, maxLines = 1)
                    }
                }
            }
        }
    }
}
