package com.verto.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.verto.ui.account.AccountScreen
import com.verto.ui.habits.HabitsScreen
import com.verto.ui.settings.SettingsScreen
import com.verto.ui.tasks.LaunchRequests
import com.verto.ui.tasks.TasksScreen
import kotlin.reflect.KClass

internal enum class PrimaryTab(val route: Any, val routeClass: KClass<*>, val label: String) {
    Tasks(TasksRoute, TasksRoute::class, "Tarefas"),
    // Hábitos took the Rascunho's place in the bar; the drafts themselves stay stored and synced.
    Habits(HabitsRoute, HabitsRoute::class, "Hábitos"),
}

@Composable
fun VertoNavHost() {
    val nav = rememberNavController()
    // A widget request is handled by the task list, so it is brought back from wherever she left the app.
    val launch by LaunchRequests.current.collectAsState()
    LaunchedEffect(launch) {
        // No destination yet means a cold start, which opens on the list anyway (and has no graph to navigate).
        val here = nav.currentDestination ?: return@LaunchedEffect
        if (launch != null && !here.hasRoute(TasksRoute::class)) {
            nav.navigate(TasksRoute) {
                popUpTo(nav.graph.findStartDestination().id)
                launchSingleTop = true
            }
        }
    }
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val showTabs = PrimaryTab.entries.any { destination?.hasRoute(it.routeClass) == true }

    // Ajustes and Conta bring their own Scaffold; tab screens pad the status bar themselves.
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showTabs) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().height(60.dp).selectableGroup(),
                    ) {
                        PrimaryTab.entries.forEach { tab ->
                            val selected = destination?.hasRoute(tab.routeClass) == true
                            Column(
                                Modifier
                                    .weight(1f)
                                    .height(60.dp)
                                    .selectable(
                                        selected = selected,
                                        role = Role.Tab,
                                        onClick = {
                                            nav.navigate(tab.route) {
                                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                    ),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Spacer(Modifier.height(9.dp))
                                Text(
                                    tab.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.width(24.dp).height(2.dp).background(
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        ),
                                    )
                                    Box(
                                        Modifier.width(6.dp).height(6.dp).background(
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = TasksRoute,
            modifier = Modifier.padding(padding),
            // Low-stimulus: screens swap without motion.
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) {
            composable<TasksRoute> { TasksScreen(onOpenSettings = { nav.navigate(SettingsRoute) }) }
            composable<HabitsRoute> { HabitsScreen() }
            composable<AccountRoute> { AccountScreen(onClose = { nav.popBackStack() }) }
            composable<SettingsRoute> {
                SettingsScreen(onOpenAccount = { nav.navigate(AccountRoute) }, onClose = { nav.popBackStack() })
            }
        }
    }
}
