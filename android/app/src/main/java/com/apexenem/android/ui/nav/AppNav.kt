package com.apexenem.android.ui.nav

import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.apexenem.android.data.int
import com.apexenem.android.data.str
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

/** Ligado pelo player em tela cheia: some a barra inferior e as margens do sistema. */
object Immersive { var on by mutableStateOf(false) }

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
private val extraRoutes = listOf("perfil", "repertorios", "salas", "config", "planos")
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
    val stored by store.flow.collectAsState(initial = null)
    // Enquanto o DataStore nao emitiu, fundo vazio: evita piscar o login (e pedir senha salva) para quem ja entrou
    val session = stored ?: run { Box(Modifier.fillMaxSize().background(ApexColors.Slate50)); return }
    val loggedIn = session.isLoggedIn

    if (!loggedIn) {
        LoginScreen(onEnter = { /* DataStore ja atualizou, recomposicao cuida */ })
        return
    }

    LaunchedEffect(Unit) { com.apexenem.android.data.Backend.ensureFresh() }
    val uid = remember(session.accessToken) { session.accessToken?.let { com.apexenem.android.data.Backend.jwtClaim(it, "sub") } }
    LaunchedEffect(uid) { com.apexenem.android.data.Account.check() }
    val logout: () -> Unit = {
        scope.launch {
            session.accessToken?.let { com.apexenem.android.data.ApexApi.signOut(it) }
            com.apexenem.android.data.Account.reset()
            store.clear()
        }
    }
    val account = com.apexenem.android.data.Account.state
    if (account !is com.apexenem.android.data.AccountState.Ready) {
        AccountGate(account, session.email ?: "", onLogout = logout)
        return
    }
    LaunchedEffect(session.accessToken) { com.apexenem.android.data.Wallet.refresh() }
    NotificationPermissionAsk()
    var showMore by remember { mutableStateOf(false) }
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
            if (!Immersive.on) ApexBottomBar(
                currentRoute = currentRoute,
                onTabClick = { route -> go(route) },
                onMore = { showMore = true },
            )
        }
    ) { inner ->
        NavHost(
            navController = nav,
            startDestination = Dest.Dashboard.route,
            modifier = if (Immersive.on) Modifier else Modifier.padding(inner),
            enterTransition = { enter() },
            exitTransition = { exit() },
            popEnterTransition = { enter() },
            popExitTransition = { exit() },
        ) {
            composable(Dest.Dashboard.route) { DashboardScreen(userName = session.name ?: "Estudante", onNavigate = { r -> go(r) }) }
            composable(Dest.Redacao.route) { RedacaoScreen() }
            composable(Dest.Simulado.route) { SimuladoScreen() }
            composable(Dest.Perguntas.route) { PerguntasScreen() }
            composable("repertorios") { RepertoriosScreen(onBack = { nav.popBackStack() }) }
            composable("salas") { SalasScreen(onBack = { nav.popBackStack() }) }
            composable("config") { ConfiguracoesScreen(userEmail = session.email ?: "", onBack = { nav.popBackStack() }, onLogout = logout) }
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
        email = session.email ?: "",
        onDismiss = { showMore = false },
        onGo = { showMore = false; nav.navigate(it) { launchSingleTop = true } },
        onLogout = { showMore = false; logout() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(name: String, email: String, onDismiss: () -> Unit, onGo: (String) -> Unit, onLogout: () -> Unit) {
    var reward by remember { mutableStateOf(false) }
    var confirmOut by remember { mutableStateOf(false) }
    var prof by remember { mutableStateOf<kotlinx.serialization.json.JsonElement?>(null) }
    LaunchedEffect(Unit) {
        val uid = com.apexenem.android.data.Backend.userId()
        if (uid != null) prof = runCatching { com.apexenem.android.data.Backend.sbSelect("profiles", "id=eq.$uid&select=avatar,streak,last_login_date,total_xp,target_score").firstOrNull() }.getOrNull()
    }
    val dark = ApexColors.isDarkNow
    // Igual ao bottom sheet "Mais" do Sidebar.tsx
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ApexColors.Card, dragHandle = null, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.padding(20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val avatar = prof.str("avatar")
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (dark) Color(0x66172554) else Color(0xFFEFF6FF)), contentAlignment = Alignment.Center) {
                    if (avatar != null) coil.compose.AsyncImage(avatar, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Text(initials(name), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (dark) Color(0xFF60A5FA) else Color(0xFF2563EB))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800, maxLines = 1)
                    Text(email, fontSize = 10.sp, color = Color(0xFF94A3B8), maxLines = 1)
                }
                Icon(Icons.Outlined.Close, "Fechar menu", tint = Color(0xFF94A3B8), modifier = Modifier.size(20.dp).clickable { onDismiss() })
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                val amberBg = if (dark) Color(0x80451A03) else Color(0xFFFFFBEB); val amberFg = if (dark) Color(0xFFFBBF24) else Color(0xFFB45309)
                Chip(Icons.Filled.LocalFireDepartment, "${com.apexenem.android.data.Gamification.effectiveStreak(prof)}d", amberBg, amberFg, Color(0xFFF59E0B))
                Chip(Icons.Outlined.Bolt, "Nv.${com.apexenem.android.ui.screens.levelFromXp(prof.int("total_xp") ?: 0).first}",
                    if (dark) Color(0x4D3B0764) else Color(0xFFFAF5FF), if (dark) Color(0xFFC084FC) else Color(0xFF9333EA))
                Chip(Icons.Outlined.TrackChanges, "Meta: ${prof.int("target_score") ?: 750}",
                    if (dark) Color(0x4D172554) else Color(0xFFEFF6FF), if (dark) Color(0xFF60A5FA) else Color(0xFF2563EB))
                Chip(Icons.Outlined.MonetizationOn, "${com.apexenem.android.data.Wallet.coins ?: "—"}", amberBg, amberFg) { if (com.apexenem.android.data.Wallet.adsEnabled) reward = true }
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = if (dark) Color(0xFF1E293B) else Color(0xFFE2E8F0))
            Spacer(Modifier.height(16.dp))
            val item: @Composable (androidx.compose.ui.graphics.vector.ImageVector, String, Color?, () -> Unit) -> Unit = { icon, label, tint, click ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = click).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = tint ?: (if (dark) Color(0xFFCBD5E1) else Color(0xFF475569)), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (dark) Color(0xFFCBD5E1) else Color(0xFF475569))
                }
            }
            item(Icons.Outlined.LocalLibrary, "Repertórios", null) { onGo("repertorios") }
            item(Icons.Outlined.Groups, "Salas (competição)", null) { onGo("salas") }
            item(Icons.Outlined.WorkspacePremium, "Planos & Moedas", Color(0xFFF59E0B)) { onGo("planos") }
            item(Icons.Outlined.Person, "Meu Perfil", null) { onGo("perfil") }
            item(Icons.Outlined.Settings, "Configurações", null) { onGo("config") }
            item(if (dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, if (dark) "Modo Claro" else "Modo Escuro", if (dark) Color(0xFFF59E0B) else Color(0xFF2563EB)) {
                ThemePrefs.mode = if (dark) ThemeMode.Light else ThemeMode.Dark
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { confirmOut = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Logout, null, tint = Color(0xFFDC2626), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(12.dp))
                Text("Sair", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFDC2626))
            }
        }
    }
    if (confirmOut) AlertDialog(onDismissRequest = { confirmOut = false }, text = { Text("Deseja sair?") },
        confirmButton = { TextButton({ confirmOut = false; onLogout() }) { Text("Sair", color = Color(0xFFDC2626)) } },
        dismissButton = { TextButton({ confirmOut = false }) { Text("Cancelar") } })
    if (reward) com.apexenem.android.ui.components.RewardDialog("Ganhar moedas", "Assista a um anúncio até o fim para ganhar +5 moedas.") { reward = false }
}

@Composable
private fun Chip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, bg: Color, fg: Color, iconTint: Color = fg, onClick: (() -> Unit)? = null) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(bg).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

private fun initials(n: String): String {
    val p = n.trim().split(" ").filter { it.isNotBlank() }
    return when { p.isEmpty() -> "E"; p.size == 1 -> p[0].take(2).uppercase(); else -> "${p[0][0]}${p.last()[0]}".uppercase() }
}

/** Android 13+: pede permissao de notificacao uma vez, depois do login. */
@Composable
private fun NotificationPermissionAsk() {
    if (android.os.Build.VERSION.SDK_INT < 33) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val prefs = ctx.getSharedPreferences("apex_prefs", android.content.Context.MODE_PRIVATE)
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted && !prefs.getBoolean("notif_asked", false)) {
            prefs.edit().putBoolean("notif_asked", true).apply()
            launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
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
