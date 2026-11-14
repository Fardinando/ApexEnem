package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors

private data class Aula(val titulo: String, val area: String, val icone: ImageVector, val minutos: Int)

@Composable
fun AulasScreen() {
    val sugeridas = listOf(
        Aula("Interpretação de texto no ENEM", "Linguagens", Icons.Outlined.MenuBook, 12),
        Aula("Coesão e coerência (Comp. 4)", "Redação", Icons.Outlined.EditNote, 15),
        Aula("Era Vargas", "História", Icons.Outlined.Public, 18),
        Aula("Estequiometria", "Química", Icons.Outlined.Science, 20),
        Aula("Funções exponenciais", "Matemática", Icons.Outlined.Calculate, 22),
    )
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(Modifier.padding(top = 12.dp)) {
                Text("Aulas personalizadas", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Geradas pela IA com base nos seus pontos fracos.",
                    color = ApexColors.Slate500, fontSize = 12.sp,
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
        items(sugeridas) { AulaCard(it) }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun AulaCard(a: Aula) {
    Card(shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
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
    }
}
