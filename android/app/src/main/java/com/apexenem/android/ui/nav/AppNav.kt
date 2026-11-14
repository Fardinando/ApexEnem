package com.apexenem.android.ui.nav

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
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
            modifier = Modifier.padding(inner)
        ) {
            composable(Dest.Dashboard.route) { DashboardScreen() }
            composable(Dest.Redacao.route) { RedacaoScreen() }
            composable(Dest.Simulado.route) { SimuladoScreen() }
            composable(Dest.Aulas.route) { AulasScreen() }
            composable(Dest.Perfil.route) { PerfilScreen(onLogout = { loggedIn = false }) }
        }
    }
}
