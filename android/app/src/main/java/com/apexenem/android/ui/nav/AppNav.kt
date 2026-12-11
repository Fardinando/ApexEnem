package com.apexenem.android.ui.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import com.apexenem.android.ui.screens.*
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.ui.theme.ThemeMode
import com.apexenem.android.ui.theme.ThemePrefs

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
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val store = remember { com.apexenem.android.data.SessionStore(ctx) }
    val scope = rememberCoroutineScope()
    val session by store.flow.collectAsState(initial = com.apexenem.android.data.Session(null, null, null, null))

    // Estado em andamento enquanto o DataStore nao emitiu ainda
    val loggedIn = session.isLoggedIn

    if (!loggedIn) {
        LoginScreen(onEnter = { /* DataStore ja atualizou, recomposicao cuida */ })
        return
    }

    val entry by nav.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route

    Scaffold(
        bottomBar = {
            ApexBottomBar(
                currentRoute = currentRoute,
                onTabClick = { route ->
                    nav.navigate(route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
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
            composable(Dest.Dashboard.route) { DashboardScreen(userName = session.name ?: "Estudante") }
            composable(Dest.Redacao.route) { RedacaoScreen() }
            composable(Dest.Simulado.route) { SimuladoScreen() }
            composable(Dest.Aulas.route) { AulasScreen(userName = session.name ?: "", userId = session.accessToken?.let { com.apexenem.android.data.Backend.jwtClaim(it, "sub") }?.take(8) ?: "") }
            composable(Dest.Perfil.route) {
                PerfilScreen(
                    userName = session.name ?: "Estudante",
                    userEmail = session.email ?: "",
                    onLogout = {
                        scope.launch {
                            session.accessToken?.let { com.apexenem.android.data.ApexApi.signOut(it) }
                            store.clear()
                        }
                    },
                )
            }
        }
    }
}

/** Nav mobile idêntica ao Sidebar.tsx:58-90 do web. */
@Composable
private fun ApexBottomBar(currentRoute: String?, onTabClick: (String) -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (ThemePrefs.mode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val bg = if (dark) Color(0xFF1E293B) else Color.White
    val borderColor = if (dark) Color(0xFF1E293B) else ApexColors.Slate200
    val activeColor = if (dark) ApexColors.Blue400 else ApexColors.Blue600
    val inactiveColor = if (dark) Color(0xFF64748B) else ApexColors.Slate400

    Column(
        Modifier
            .fillMaxWidth()
            .background(bg)
            .border(width = 1.dp, color = borderColor, shape = androidx.compose.ui.graphics.RectangleShape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { dest ->
                val isActive = currentRoute == dest.route
                val tint = if (isActive) activeColor else inactiveColor
                Box(
                    Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onTabClick(dest.route) },
                        ),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    // indicador em cima (barra azul de 6dp quando ativo)
                    if (isActive) {
                        Box(
                            Modifier
                                .padding(top = 0.dp)
                                .width(24.dp)
                                .height(2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(activeColor),
                        )
                    }
                    Column(
                        Modifier.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(dest.icon, contentDescription = dest.label, tint = tint, modifier = Modifier.size(22.dp))
                        Text(
                            dest.label,
                            fontSize = 10.sp,
                            color = tint,
                            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
