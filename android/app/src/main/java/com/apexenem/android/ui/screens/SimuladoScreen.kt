package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors

private data class Area(val nome: String, val tempoMin: Int, val questoes: Int, val cor: Color)

@Composable
fun SimuladoScreen() {
    val areas = listOf(
        Area("Linguagens e Códigos", 90, 45, ApexColors.Blue600),
        Area("Ciências Humanas", 90, 45, ApexColors.Amber),
        Area("Ciências da Natureza", 90, 45, ApexColors.Emerald),
        Area("Matemática", 90, 45, ApexColors.Purple600),
        Area("Simulado completo", 330, 180, ApexColors.Rose),
    )
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(Modifier.padding(top = 12.dp)) {
                Text("Simulados", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Cronômetro oficial, correção automática e cálculo pela TRI do INEP.",
                    color = ApexColors.Slate500, fontSize = 12.sp,
                )
            }
        }
        item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Seu melhor:", fontSize = 11.sp, color = ApexColors.Slate500)
                        Text("680", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Média em 6 simulados · +42 vs mês passado",
                            fontSize = 11.sp, color = ApexColors.Slate500)
                    }
                }
            }
        }
        item {
            Text("Escolha a área", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
        }
        items(areas) { AreaCard(it) }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun AreaCard(a: Area) {
    Card(shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(a.cor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Timer, null, tint = a.cor) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.nome, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("${a.questoes} questões · ${a.tempoMin / 60}h${a.tempoMin % 60}min",
                    fontSize = 12.sp, color = ApexColors.Slate500)
            }
            FilledTonalButton(onClick = {}) {
                Icon(Icons.Outlined.PlayArrow, null)
                Spacer(Modifier.width(4.dp))
                Text("Iniciar")
            }
        }
    }
}
