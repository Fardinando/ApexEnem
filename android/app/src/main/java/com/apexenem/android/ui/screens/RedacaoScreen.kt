package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RedacaoScreen() {
    var tema by rememberSaveable { mutableStateOf("Desafios para o combate à desinformação digital no Brasil") }
    var texto by rememberSaveable { mutableStateOf("") }
    var corrigida by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Corrigir redação", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text("A IA devolve nota e feedback por competência.", color = ApexColors.Slate500, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = tema, onValueChange = { tema = it },
            label = { Text("Tema da redação") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = texto, onValueChange = { texto = it },
            label = { Text("Seu texto") },
            placeholder = { Text("Cole ou digite aqui…") },
            modifier = Modifier.fillMaxWidth().height(220.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.CameraAlt, null)
                Spacer(Modifier.width(6.dp))
                Text("Enviar foto")
            }
            Button(
                onClick = { corrigida = true },
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Outlined.Send, null)
                Spacer(Modifier.width(6.dp))
                Text("Corrigir (13 moedas)")
            }
        }

        if (corrigida) {
            Spacer(Modifier.height(20.dp))
            ScoreCard()
            Spacer(Modifier.height(12.dp))
            listOf(
                "Competência 1" to 160,
                "Competência 2" to 160,
                "Competência 3" to 120,
                "Competência 4" to 160,
                "Competência 5" to 160,
            ).forEach { CompetenciaRow(it.first, it.second) }
        }
    }
}

@Composable
private fun ScoreCard() {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(ApexColors.Blue600, ApexColors.Purple600)))
            .padding(20.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("Redação corrigida", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            Text("760", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Black)
            Text("de 1000 · nível excelente", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun CompetenciaRow(nome: String, nota: Int) {
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(nome, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(
                "$nota",
                color = if (nota >= 160) ApexColors.Emerald else ApexColors.Amber,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
            )
            Text(" / 200", color = ApexColors.Slate500, fontSize = 12.sp)
        }
    }
}
