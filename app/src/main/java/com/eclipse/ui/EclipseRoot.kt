package com.eclipse.ui

import android.net.Uri
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.eclipse.AppContainer
import com.eclipse.core.prefs.AppSettings
import com.eclipse.design.EclipseColors
import com.eclipse.design.LocalMotion
import com.eclipse.design.metalBorder
import com.eclipse.motion.EclipseBackdrop
import com.eclipse.motion.rememberSceneTime
import com.eclipse.motion.rememberTilt
import com.eclipse.ui.console.ConsoleScreen
import com.eclipse.ui.dashboard.DashboardScreen
import com.eclipse.ui.editor.EditorScreen
import com.eclipse.ui.hub.ScriptHubScreen
import com.eclipse.ui.settings.SettingsScreen
import com.eclipse.ui.splash.SplashScreen
import kotlinx.coroutines.launch

enum class Dest(val route: String, val label: String, val icon: ImageVector) {
    DASHBOARD("dashboard", "Главная", Icons.Rounded.Dashboard),
    HUB("hub", "Script Hub", Icons.Rounded.FolderOpen),
    EDITOR("editor", "Editor", Icons.Rounded.Code),
    CONSOLE("console", "Console", Icons.Rounded.Terminal),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings)
}

/** Навигация, общий фон и нижняя панель. */
@Composable
fun EclipseRoot(container: AppContainer, settings: AppSettings, incoming: Uri?, onIncomingHandled: () -> Unit) {
    val nav = rememberNavController()
    val motion = LocalMotion.current
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "splash"
    val current = Dest.entries.firstOrNull { route.startsWith(it.route) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Фон живой только на главной и заставке — в редакторе и консоли он не тратит батарею.
    val livelyBackdrop = motion.animate && (route == "splash" || route == Dest.DASHBOARD.route)
    val time = rememberSceneTime(livelyBackdrop)
    val tilt = rememberTilt(motion.parallax && motion.animate && livelyBackdrop)

    // Файл .lua/.luau, открытый из файлового менеджера → импорт и редактор
    LaunchedEffect(incoming) {
        val uri = incoming ?: return@LaunchedEffect
        scope.launch {
            val (ids, _) = container.scripts.import(context.contentResolver, listOf(uri))
            ids.firstOrNull()?.let { openEditor(nav, it) }
            onIncomingHandled()
        }
    }

    Box(Modifier.fillMaxSize().background(EclipseColors.Background)) {
        EclipseBackdrop(Modifier.fillMaxSize(), time, tilt, particles = motion.particles && route != Dest.EDITOR.route && !route.startsWith("editor"))
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                NavHost(
                    navController = nav,
                    startDestination = "splash",
                    enterTransition = { if (motion.animate) fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 0.97f) else EnterTransition.None },
                    exitTransition = { if (motion.animate) fadeOut(tween(160)) + scaleOut(tween(200), targetScale = 1.02f) else ExitTransition.None },
                    popEnterTransition = { if (motion.animate) fadeIn(tween(240)) else EnterTransition.None },
                    popExitTransition = { if (motion.animate) fadeOut(tween(160)) else ExitTransition.None }
                ) {
                    composable("splash") {
                        SplashScreen(time, tilt) {
                            nav.navigate(Dest.DASHBOARD.route) { popUpTo("splash") { inclusive = true } }
                        }
                    }
                    composable(Dest.DASHBOARD.route) {
                        DashboardScreen(
                            container, time, tilt,
                            onOpenScript = { openEditor(nav, it) },
                            onNavigate = { navigateTop(nav, it) }
                        )
                    }
                    composable(Dest.HUB.route) {
                        ScriptHubScreen(container, onOpen = { openEditor(nav, it) })
                    }
                    composable(Dest.EDITOR.route) {
                        EditorScreen(container, scriptId = settings.lastScriptId.takeIf { it > 0 }, onOpenHub = { navigateTop(nav, Dest.HUB) }, onOpenConsole = { navigateTop(nav, Dest.CONSOLE) }, onOpenScript = { openEditor(nav, it) })
                    }
                    composable(
                        "editor/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.LongType })
                    ) { e ->
                        EditorScreen(container, scriptId = e.arguments?.getLong("id"), onOpenHub = { navigateTop(nav, Dest.HUB) }, onOpenConsole = { navigateTop(nav, Dest.CONSOLE) }, onOpenScript = { openEditor(nav, it) })
                    }
                    composable(Dest.CONSOLE.route) { ConsoleScreen(container) }
                    composable(Dest.SETTINGS.route) { SettingsScreen(container) }
                }
            }
            val imeOpen = WindowInsets.isImeVisible
            if (route != "splash" && !imeOpen) {
                BottomBar(current) { navigateTop(nav, it) }
            }
        }
    }
}

private fun navigateTop(nav: NavHostController, dest: Dest) {
    nav.navigate(dest.route) {
        popUpTo(Dest.DASHBOARD.route) { saveState = dest != Dest.EDITOR }
        launchSingleTop = true
        restoreState = dest != Dest.EDITOR
    }
}

private fun openEditor(nav: NavHostController, id: Long) {
    nav.navigate("editor/$id") {
        popUpTo(Dest.DASHBOARD.route)
        launchSingleTop = true
    }
}

@Composable
private fun BottomBar(current: Dest?, onSelect: (Dest) -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(EclipseColors.Elevated.copy(alpha = 0.94f), EclipseColors.BackgroundSecondary.copy(alpha = 0.97f))))
            .border(1.dp, metalBorder(red = 0.3f), shape)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Dest.entries.forEach { d ->
            val selected = d == current
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(d) }
                    .drawBehind {
                        if (selected) {
                            drawCircle(
                                Brush.radialGradient(listOf(EclipseColors.BloodRed.copy(alpha = 0.35f), Color.Transparent), center = Offset(size.width / 2, size.height * 0.35f), radius = size.width * 0.55f),
                                radius = size.width * 0.55f, center = Offset(size.width / 2, size.height * 0.35f)
                            )
                        }
                    }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(d.icon, d.label, tint = if (selected) EclipseColors.NeonRed else EclipseColors.TextSecondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(3.dp))
                Text(d.label, style = MaterialTheme.typography.labelSmall, color = if (selected) EclipseColors.TextPrimary else EclipseColors.TextMuted, maxLines = 1)
                Spacer(Modifier.height(3.dp))
                Box(Modifier.size(width = if (selected) 18.dp else 0.dp, height = 2.dp).background(EclipseColors.NeonRed, RoundedCornerShape(1.dp)))
            }
        }
    }
}
