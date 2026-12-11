package com.apexenem.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.components.ShimmerBox
import com.apexenem.android.ui.theme.ApexColors

private data class AulaIA(val titulo: String, val area: String, val icone: ImageVector, val minutos: Int, val motivo: String)
private data class Videoaula(val titulo: String, val professor: String, val area: String, val duracao: String, val tintA: Color, val tintB: Color)

@Composable
fun AulasScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Aulas", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                if (tab == 0) "Geradas pela IA pelos erros reais dos seus simulados."
                else "Videoaulas gravadas por professores da equipe.",
                color = ApexColors.Slate500, fontSize = 12.sp,
            )
        }

        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 },
                text = { Text("IA", fontWeight = FontWeight.Bold) })
            Tab(selected = tab == 1, onClick = { tab = 1 },
                text = { Text("Professores", fontWeight = FontWeight.Bold) })
        }

        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it * dir } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it * dir } + fadeOut())
            },
            label = "aulas-tabs",
        ) { selected ->
            when (selected) {
                0 -> AulasIAList()
                else -> VideoaulasList()
            }
        }
    }
}

@Composable
private fun AulasIAList() {
    val sugeridas = remember {
        listOf(
            AulaIA("Interpretação de texto no ENEM", "Linguagens", Icons.Outlined.MenuBook, 12, "Você errou 6 de 10 em interpretação no último simulado"),
            AulaIA("Coesão e coerência (Comp. 4)", "Redação", Icons.Outlined.EditNote, 15, "Sua média em C4 nas 3 últimas redações: 80"),
            AulaIA("Era Vargas", "História", Icons.Outlined.Public, 18, "Tópico mais frequente em CH e ainda não estudado"),
            AulaIA("Estequiometria", "Química", Icons.Outlined.Science, 20, "Cai em 7 de 10 edições recentes"),
            AulaIA("Funções exponenciais", "Matemática", Icons.Outlined.Calculate, 22, "Peso alto em MT e você errou 4 de 5 no último simulado"),
        )
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Spacer(Modifier.height(12.dp)) }
        items(sugeridas) { AulaIACard(it) }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun AulaIACard(a: AulaIA) {
    Card(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ApexColors.Purple600.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(a.icone, null, tint = ApexColors.Purple600) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.titulo, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("${a.area} · ${a.minutos} min · 7 moedas",
                        fontSize = 12.sp, color = ApexColors.Slate500)
                }
                Icon(Icons.Outlined.ChevronRight, null, tint = ApexColors.Slate400)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ApexColors.Blue600.copy(alpha = 0.08f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Bolt, null, tint = ApexColors.Blue600, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(a.motivo, fontSize = 11.sp, color = ApexColors.Slate600, lineHeight = 14.sp)
            }
        }
    }
}

@Composable
private fun VideoaulasList() {
    // Simula estado de carregamento para ilustrar skeleton shimmer
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(900)
        loading = false
    }

    val videos = remember {
        listOf(
            Videoaula("Modernismo brasileiro — 1ª fase", "Prof. Carla Lima", "Linguagens", "18:42", ApexColors.Amber, ApexColors.Rose),
            Videoaula("Era Vargas: do Governo Provisório ao Estado Novo", "Prof. Rafael Souza", "História", "24:15", ApexColors.Rose, ApexColors.Purple600),
            Videoaula("Estequiometria sem decorar", "Prof. Juliana Alves", "Química", "19:30", ApexColors.Emerald, ApexColors.Blue600),
            Videoaula("Funções exponenciais no ENEM", "Prof. Diego Martins", "Matemática", "22:08", ApexColors.Blue600, ApexColors.Purple600),
        )
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(Modifier.height(12.dp)) }
        if (loading) {
            items(3) { VideoaulaSkeleton() }
        } else {
            items(videos) { VideoaulaCard(it) }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun VideoaulaCard(v: Videoaula) {
    Card(shape = RoundedCornerShape(18.dp)) {
        Column {
            // Thumbnail com marca d'água diagonal (mesma regra da web)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .background(Brush.linearGradient(listOf(v.tintA, v.tintB))),
            ) {
                // Marca d'água diagonal sobre todo o thumb
                WatermarkOverlay(usuario = "fernando@apexenem")

                // Play button central
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(56.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color.White.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.PlayArrow, null, tint = v.tintA, modifier = Modifier.size(32.dp)) }

                // Duração no canto
                Row(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Schedule, null, tint = Color.White, modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(v.duracao, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }

                // Badge "HLS criptografado" no outro canto
                Text(
                    "HLS",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }

            // Metadados
            Column(Modifier.padding(14.dp)) {
                Text(v.titulo, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, null, tint = ApexColors.Slate500, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(v.professor, fontSize = 12.sp, color = ApexColors.Slate500)
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(v.tintA.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text(v.area, fontSize = 10.sp, color = v.tintA, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun WatermarkOverlay(usuario: String) {
    // Marca d'água em diagonal cobrindo o vídeo inteiro (espelha a regra da web)
    Box(Modifier.fillMaxSize()) {
        val textos = listOf(
            Alignment.TopStart to 0.dp,
            Alignment.Center to 0.dp,
            Alignment.BottomEnd to 0.dp,
        )
        textos.forEach { (align, _) ->
            Text(
                "apexenem · $usuario",
                color = Color.White.copy(alpha = 0.22f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(align)
                    .rotate(-30f)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun VideoaulaSkeleton() {
    Card(shape = RoundedCornerShape(18.dp)) {
        Column {
            ShimmerBox(Modifier.fillMaxWidth().height(160.dp))
            Column(Modifier.padding(14.dp)) {
                ShimmerBox(Modifier.fillMaxWidth(0.85f).height(16.dp), cornerRadius = 6.dp)
                Spacer(Modifier.height(8.dp))
                ShimmerBox(Modifier.fillMaxWidth(0.55f).height(12.dp), cornerRadius = 6.dp)
            }
        }
    }
}
