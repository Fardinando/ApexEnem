package com.apexenem.android.ui.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.apexenem.android.ui.screens.*

sealed class Dest(val route: String, val label: String, val icon: ImageVector) {
    data object Dashboard : Dest("dashboard", "Início", Icons.Outlined.Home)
    data object Redacao : Dest("redacao", "Redação", Icons.Outlined.EditNote)
    data object Simulado : Dest("simulado", "Simulado", Icons.Outlined.Timer)
    data object Aulas : Dest("aulas", "Aulas", Icons.Outlined.MenuBook)
    data object Perfil : Dest("perfil", "Perfil", Icons.Outlined.Person)
}
private val tabs = listOf(Dest.Dashboard, Dest.Redacao, Dest.Simulado, Dest.Aulas, Dest.Perfil)
private val tabOrder = tabs.mapIndexed { i, d -> d.route to i }.toMap()

private const val SLIDE_MS = 280
private const val FADE_MS = 220

private fun direction(from: NavBackStackEntry, to: NavBackStackEntry): AnimatedContentTransitionScope.SlideDirection {
    val a = tabOrder[from.destination.route] ?: 0
    val b = tabOrder[to.destination.route] ?: 0
    return if (b >= a) AnimatedContentTransitionScope.SlideDirection.Left
    else AnimatedContentTransitionScope.SlideDirection.Right
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(): EnterTransition =
    slideIntoContainer(
        towards = direction(initialState, targetState),
        animationSpec = tween(SLIDE_MS),
    ) + fadeIn(animationSpec = tween(FADE_MS))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(): ExitTransition =
    slideOutOfContainer(
        towards = direction(initialState, targetState),
        animationSpec = tween(SLIDE_MS),
    ) + fadeOut(animationSpec = tween(FADE_MS))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    var loggedIn by rememberSaveable { mutableStateOf(false) }

    if (!loggedIn) {
        LoginScreen(onEnter = { loggedIn = true })
        return
    }

    val entry by nav.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { dest ->
                    NavigationBarItem(
                        selected = currentRoute == dest.route,
                        onClick = {
                            nav.navigate(dest.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = { Text(dest.label) }
                    )
                }
            }
        }
    ) { inner ->
        NavHost(
            navController = nav,
            startDestination = Dest.Dashboard.route,
            modifier = Modifier.padding(inner),
            enterTransition = { enter() },
            exitTransition = { exit() },
            popEnterTransition = { enter() },
            popExitTransition = { exit() },
        ) {
            composable(Dest.Dashboard.route) { DashboardScreen() }
            composable(Dest.Redacao.route) { RedacaoScreen() }
            composable(Dest.Simulado.route) { SimuladoScreen() }
            composable(Dest.Aulas.route) { AulasScreen() }
            composable(Dest.Perfil.route) { PerfilScreen(onLogout = { loggedIn = false }) }
        }
    }
}
