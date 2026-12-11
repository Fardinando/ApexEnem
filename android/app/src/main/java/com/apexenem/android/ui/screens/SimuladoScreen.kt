package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors

private val Emerald500 = Color(0xFF10B981)
private val Emerald600 = Color(0xFF059669)
private val Amber500 = Color(0xFFF59E0B)
private val Red500 = Color(0xFFEF4444)
private val Red600 = Color(0xFFDC2626)

@Composable
fun SimuladoScreen() {
    var started by rememberSaveable { mutableStateOf(false) }
    var currentIdx by rememberSaveable { mutableStateOf(0) }
    val total = 10
    val answered = rememberSaveable { mutableStateMapOf<Int, String>() }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }

    if (!started) {
        SimuladoConfig(onStart = { started = true })
    } else {
        SimuladoActive(
            currentIdx = currentIdx,
            total = total,
            answered = answered,
            selected = answered[currentIdx],
            onSelect = { letter -> answered[currentIdx] = letter; selected = letter },
            onPrev = { if (currentIdx > 0) currentIdx-- },
            onNext = { if (currentIdx < total - 1) currentIdx++ },
            onGoTo = { currentIdx = it },
            onFinish = { started = false; answered.clear() },
        )
    }
}

@Composable
private fun SimuladoConfig(onStart: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(ApexColors.Slate50)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text("Novo Simulado", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
            Text("Monte sua prova e comece o cronômetro", fontSize = 11.sp, color = ApexColors.Slate500)
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("ÁREA DE CONHECIMENTO", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate500)
                val areas = listOf(
                    Triple("Matemática", "MT", ApexColors.Blue600),
                    Triple("Humanas", "CH", Color(0xFFA855F7)),
                    Triple("Natureza", "CN", Emerald500),
                    Triple("Linguagens", "LC", Amber500),
                )
                areas.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (name, code, color) ->
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ApexColors.Slate50)
                                    .border(1.dp, ApexColors.Slate200, RoundedCornerShape(12.dp))
                                    .padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(color.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(code, color = color, fontWeight = FontWeight.Black, fontSize = 13.sp)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text("NÚMERO DE QUESTÕES", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate500)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15, 20, 45).forEach { n ->
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (n == 10) ApexColors.Blue600 else ApexColors.Slate50)
                                .border(1.dp, if (n == 10) ApexColors.Blue600 else ApexColors.Slate200, RoundedCornerShape(10.dp))
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(n.toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (n == 10) Color.White else ApexColors.Slate600)
                        }
                    }
                }

                // Aviso antibatota (amber)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFEF3C7))
                        .border(1.dp, Color(0xFFFCD34D), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Shield, null, tint = Color(0xFFB45309), modifier = Modifier.size(16.dp))
                    Text(
                        "Sistema anti-batota ativo: trocar de aba ou copiar/colar durante o simulado será registrado.",
                        fontSize = 10.sp, color = Color(0xFFB45309), lineHeight = 14.sp,
                    )
                }

                // Botão iniciar (gradient green)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF21C55D), Color(0xFF04A753))))
                        .clickable { onStart() }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("INICIAR SIMULADO", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SimuladoActive(
    currentIdx: Int, total: Int,
    answered: Map<Int, String>, selected: String?,
    onSelect: (String) -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onGoTo: (Int) -> Unit, onFinish: () -> Unit,
) {
    val timeLeft = remember { mutableStateOf(45 * 60 + 23) }
    LaunchedEffect(Unit) {
        while (timeLeft.value > 0) {
            kotlinx.coroutines.delay(1000)
            timeLeft.value -= 1
        }
    }
    val m = timeLeft.value / 60
    val s = timeLeft.value % 60
    val timerColor = when {
        timeLeft.value < 120 -> Red500
        timeLeft.value < 300 -> Amber500
        else -> ApexColors.Slate800
    }
    val answeredCount = answered.size

    Column(
        Modifier
            .fillMaxSize()
            .background(ApexColors.Slate50)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Timer card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Timer, null, tint = ApexColors.Blue600, modifier = Modifier.size(16.dp))
                    Text("CRONÔMETRO", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate500)
                }
                Text(
                    "%02d:%02d".format(m, s),
                    fontSize = 44.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, color = timerColor,
                )
                Text("${m}min restantes · $answeredCount/$total respondidas", fontSize = 10.sp, color = ApexColors.Slate400, fontFamily = FontFamily.Monospace)
            }
        }

        // Question card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("QUESTÃO ${currentIdx + 1} DE $total", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate400)
                    Text("LINGUAGENS", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate400)
                }
                // Nav dots
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    (0 until total).forEach { i ->
                        val isCurrent = i == currentIdx
                        val isAnswered = answered.containsKey(i)
                        val bg = when {
                            isCurrent -> ApexColors.Blue600
                            isAnswered -> ApexColors.Blue600.copy(alpha = 0.15f)
                            else -> ApexColors.Slate100
                        }
                        val fg = when {
                            isCurrent -> Color.White
                            isAnswered -> ApexColors.Blue600
                            else -> ApexColors.Slate400
                        }
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bg)
                                .clickable { onGoTo(i) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text((i + 1).toString(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = fg, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
                // Progress
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(ApexColors.Slate100)) {
                        Box(Modifier.fillMaxWidth(answeredCount.toFloat() / total).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(ApexColors.Blue600))
                    }
                    Text("$answeredCount/$total", fontSize = 10.sp, color = ApexColors.Slate400, fontFamily = FontFamily.Monospace)
                }
                Divider(color = ApexColors.Slate200)
                // Enunciado
                Text(
                    "Leia o texto abaixo. A charge publicada na edição de novembro de 2025 faz referência direta ao fenômeno das bolhas de filtro no ambiente digital. Considerando o contexto comunicativo e os recursos de linguagem empregados, pode-se afirmar que o autor pretende:",
                    fontSize = 13.sp, color = ApexColors.Slate800, lineHeight = 19.sp,
                )

                listOf(
                    "A" to "defender o uso irrestrito das redes sociais como espaço de informação.",
                    "B" to "criticar o isolamento ideológico provocado pela personalização algorítmica.",
                    "C" to "ironizar a qualidade dos conteúdos jornalísticos tradicionais.",
                    "D" to "expor o despreparo dos usuários frente às novas tecnologias.",
                    "E" to "enaltecer o papel das plataformas digitais na democratização do saber.",
                ).forEach { (letter, text) ->
                    val isSel = selected == letter
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSel) ApexColors.Blue600.copy(alpha = 0.08f) else ApexColors.Slate50)
                            .border(1.dp, if (isSel) ApexColors.Blue600 else ApexColors.Slate200, RoundedCornerShape(12.dp))
                            .clickable { onSelect(letter) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (isSel) ApexColors.Blue600 else ApexColors.Slate100),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(letter, fontSize = 12.sp, fontWeight = FontWeight.Black, color = if (isSel) Color.White else ApexColors.Slate600, fontFamily = FontFamily.Monospace)
                        }
                        Text(text, fontSize = 12.sp, color = ApexColors.Slate800, lineHeight = 17.sp, modifier = Modifier.weight(1f))
                    }
                }

                // Nav footer
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onPrev,
                        enabled = currentIdx > 0,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
                    ) {
                        Icon(Icons.Outlined.ArrowBack, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Anterior", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (currentIdx < total - 1) {
                        Button(
                            onClick = onNext,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ApexColors.Blue600.copy(alpha = 0.10f), contentColor = ApexColors.Blue600),
                        ) {
                            Text("Próxima", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Outlined.ArrowForward, null, modifier = Modifier.size(14.dp))
                        }
                    } else {
                        Button(
                            onClick = onFinish,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Red600, contentColor = Color.White),
                        ) {
                            Icon(Icons.Outlined.Flag, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Finalizar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

