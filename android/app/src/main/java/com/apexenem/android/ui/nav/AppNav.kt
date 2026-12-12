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
    data object Simulado : Dest("simulado", "Simulados", Icons.Outlined.MenuBook)
    data object Aulas : Dest("aulas", "Aulas", Icons.Outlined.PlayCircle)
    data object Perguntas : Dest("perguntas", "Questões IA", Icons.Outlined.HelpOutline)
    data object Perfil : Dest("perfil", "Perfil", Icons.Outlined.Person)
}
// Igual MAIN_TABS do Sidebar.tsx + botão "Mais"
private val tabs = listOf(Dest.Dashboard, Dest.Redacao, Dest.Aulas, Dest.Simulado, Dest.Perguntas)
private val extraRoutes = listOf("perfil", "aprendizado", "repertorios", "salas", "config", "planos")
private val tabOrder = tabs.mapIndexed { i, d -> d.route to i }.toMap()

private const val SLIDE_MS = 280
private const val FADE_MS = 220

private fun direction(from: NavBackStackEntry, to: NavBackStackEntry): AnimatedContentTransitionScope.SlideDirection {
    val a = tabOrder[from.destination.route] ?: 9
    val b = tabOrder[to.destination.route] ?: 9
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

    LaunchedEffect(session.accessToken) { com.apexenem.android.data.Gamification.touchStreak(); com.apexenem.android.data.Wallet.refresh() }
    var showMore by remember { mutableStateOf(false) }
    val logout: () -> Unit = {
        scope.launch {
            session.accessToken?.let { com.apexenem.android.data.ApexApi.signOut(it) }
            store.clear()
        }
    }
    fun go(route: String) {
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    com.apexenem.android.ui.components.CoinGateDialog()

    val entry by nav.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route

    Scaffold(
        bottomBar = {
            ApexBottomBar(
                currentRoute = currentRoute,
                onTabClick = { route -> go(route) },
                onMore = { showMore = true },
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
            composable(Dest.Dashboard.route) { DashboardScreen(userName = session.name ?: "Estudante", onNavigate = { r -> go(r) }) }
            composable(Dest.Redacao.route) { RedacaoScreen() }
            composable(Dest.Simulado.route) { SimuladoScreen() }
            composable(Dest.Perguntas.route) { PerguntasScreen() }
            composable("aprendizado") { AprendizadoScreen(onBack = { nav.popBackStack() }) }
            composable("repertorios") { RepertoriosScreen(onBack = { nav.popBackStack() }) }
            composable("salas") { SalasScreen(onBack = { nav.popBackStack() }) }
            composable("config") { ConfiguracoesScreen(onBack = { nav.popBackStack() }, onLogout = logout) }
            composable("planos") { PlanosScreen(onBack = { nav.popBackStack() }) }
            composable(Dest.Aulas.route) { AulasScreen(userName = session.name ?: "", userId = session.accessToken?.let { com.apexenem.android.data.Backend.jwtClaim(it, "sub") }?.take(8) ?: "") }
            composable(Dest.Perfil.route) {
                PerfilScreen(
                    userName = session.name ?: "Estudante",
                    userEmail = session.email ?: "",
                    onLogout = logout,
                )
            }
        }
    }
    if (showMore) MoreSheet(
        name = session.name ?: "Estudante",
        onDismiss = { showMore = false },
        onGo = { showMore = false; nav.navigate(it) { launchSingleTop = true } },
        onLogout = { showMore = false; logout() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(name: String, onDismiss: () -> Unit, onGo: (String) -> Unit, onLogout: () -> Unit) {
    var reward by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ApexColors.Card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = ApexColors.Slate800)
                    Text("Plano ${com.apexenem.android.data.Wallet.plan.uppercase()} · ${com.apexenem.android.data.Wallet.coins ?: "—"} moedas", fontSize = 12.sp, color = ApexColors.Slate500)
                }
                if (com.apexenem.android.data.Wallet.adsEnabled) TextButton(onClick = { reward = true }) { Text("+5 moedas") }
            }
            HorizontalDivider(color = ApexColors.Slate200, modifier = Modifier.padding(vertical = 8.dp))
            listOf(
                Triple("perfil", "Meu Perfil", Icons.Outlined.Person),
                Triple("aprendizado", "Aprendizado", Icons.Outlined.School),
                Triple("repertorios", "Repertórios", Icons.Outlined.LocalLibrary),
                Triple("salas", "Salas", Icons.Outlined.Groups),
                Triple("planos", "Planos", Icons.Outlined.WorkspacePremium),
                Triple("config", "Configurações", Icons.Outlined.Settings),
            ).forEach { (route, label, icon) ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onGo(route) }.padding(vertical = 12.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(icon, null, tint = ApexColors.Blue600)
                    Text(label, fontWeight = FontWeight.SemiBold, color = ApexColors.Slate800)
                }
            }
            HorizontalDivider(color = ApexColors.Slate200, modifier = Modifier.padding(vertical = 8.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onLogout() }.padding(vertical = 12.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(Icons.Outlined.Logout, null, tint = Color(0xFFDC2626))
                Text("Sair", fontWeight = FontWeight.SemiBold, color = Color(0xFFDC2626))
            }
        }
    }
    if (reward) com.apexenem.android.ui.components.RewardDialog("Ganhar moedas", "Assista a um anúncio até o fim para ganhar +5 moedas.") { reward = false }
}

/** Nav mobile idêntica ao Sidebar.tsx:58-90 do web. */
@Composable
private fun ApexBottomBar(currentRoute: String?, onTabClick: (String) -> Unit, onMore: () -> Unit) {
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
            val moreActive = currentRoute in extraRoutes
            Column(
                Modifier.weight(1f).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onMore).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val tint = if (moreActive) activeColor else inactiveColor
                Icon(Icons.Outlined.Add, contentDescription = "Mais", tint = tint, modifier = Modifier.size(22.dp))
                Text("Mais", fontSize = 10.sp, color = tint, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
