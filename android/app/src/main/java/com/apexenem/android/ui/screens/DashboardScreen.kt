package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors

private data class QuickAction(val title: String, val subtitle: String, val icon: ImageVector, val tint: Color)

@Composable
fun DashboardScreen() {
    val actions = listOf(
        QuickAction("Corrigir redação", "Nota 0–1000 em segundos, 10 IAs", Icons.Outlined.EditNote, ApexColors.Blue600),
        QuickAction("Iniciar simulado", "Com cálculo TRI oficial", Icons.Outlined.Timer, ApexColors.Emerald),
        QuickAction("Gerar questão IA", "Banco noturno + estilo ENEM", Icons.Outlined.Bolt, ApexColors.Purple600),
        QuickAction("Repertórios", "Cache local, sem alucinação", Icons.Outlined.MenuBook, ApexColors.Amber),
    )
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(Modifier.height(12.dp)) }
        item { HeroCard() }
        item { StatsRow() }
        item { ErrorBasedLessonCard() }
        item { Text("Comece agora", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp)) }
        items(actions) { QuickActionCard(it) }
        item { WeeklyChallengeCard() }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun HeroCard() {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(ApexColors.Blue600, ApexColors.Purple600)))
            .padding(20.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocalFireDepartment, null, tint = ApexColors.Amber)
                Spacer(Modifier.width(6.dp))
                Text("Streak de 7 dias", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Text("Olá, Fernando", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text("Pronto pra subir 15 pontos hoje?", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MonetizationOn, null, tint = ApexColors.Amber)
                Spacer(Modifier.width(4.dp))
                Text("12 moedas", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(16.dp))
                Text("Nível 3", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun StatsRow() {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Stat("820", "Maior nota\nredação", Modifier.weight(1f))
        Stat("680", "Média\nsimulado", Modifier.weight(1f))
        Stat("14", "Redações\ncorrigidas", Modifier.weight(1f))
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
            Text(label, fontSize = 11.sp, color = ApexColors.Slate500, lineHeight = 14.sp)
        }
    }
}

@Composable
private fun QuickActionCard(a: QuickAction) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(a.tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) { Icon(a.icon, null, tint = a.tint) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(a.subtitle, color = ApexColors.Slate500, fontSize = 12.sp)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = ApexColors.Slate400)
        }
    }
}

@Composable
private fun ErrorBasedLessonCard() {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ApexColors.Rose.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.AutoAwesome, null, tint = ApexColors.Rose, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Aula pelos seus erros reais", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    Text("3 tópicos priorizados pelos últimos simulados",
                        fontSize = 11.sp, color = ApexColors.Slate500)
                }
                TextButton(onClick = {}) { Text("Ver", fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Estequiometria", "Era Vargas", "Exponenciais").forEach { topico ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ApexColors.Slate100)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) { Text(topico, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = ApexColors.Slate600) }
                }
            }
        }
    }
}

@Composable
private fun WeeklyChallengeCard() {
    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.EmojiEvents, null, tint = ApexColors.Amber)
                Spacer(Modifier.width(8.dp))
                Text("Sala \"Rumo à Medicina\"", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text("Você está em #4 no ranking semanal de XP.", fontSize = 13.sp, color = ApexColors.Slate600)
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { 0.62f }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.height(6.dp))
            Text("620 / 1000 XP até o próximo nível", fontSize = 11.sp, color = ApexColors.Slate500)
        }
    }
}
