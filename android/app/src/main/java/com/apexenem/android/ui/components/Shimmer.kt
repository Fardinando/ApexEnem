package com.apexenem.android.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.apexenem.android.ui.theme.ApexColors

/**
 * Skeleton com brilho suave que desliza da esquerda pra direita.
 * Substitui spinners nos estados de carregamento — mesma regra da web.
 */
@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val offset by transition.animateFloat(
        initialValue = -600f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer-offset",
    )

    // Mesmas cores do .skeleton do site, no claro e no escuro
    val dark = ApexColors.isDarkNow
    val base = if (dark) Color(0xFF1E293B) else ApexColors.Slate200
    val highlight = if (dark) Color(0xFF334155) else Color.White.copy(alpha = 0.75f)

    Box(
        modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(base)
            .background(
                Brush.linearGradient(
                    colors = listOf(base, highlight, base),
                    start = Offset(offset, 0f),
                    end = Offset(offset + 400f, 400f),
                ),
            ),
    )
}

/** Tela genérica carregando (ViewSkeleton.tsx): título, subtítulo e cartões. */
@Composable
fun ViewSkeleton(modifier: Modifier = Modifier, cards: Int = 2) {
    androidx.compose.foundation.layout.Column(modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)) {
        androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            ShimmerBox(Modifier.fillMaxWidth(0.6f).height(32.dp))
            ShimmerBox(Modifier.fillMaxWidth(0.9f).height(16.dp))
        }
        repeat(cards) { ShimmerBox(Modifier.fillMaxWidth().height(128.dp), 16.dp) }
        ShimmerBox(Modifier.fillMaxWidth().height(224.dp), 16.dp)
    }
}

/** Questão chegando: enunciado e cinco alternativas. */
@Composable
fun QuestionSkeleton() {
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
        ShimmerBox(Modifier.fillMaxWidth(0.35f).height(14.dp))
        ShimmerBox(Modifier.fillMaxWidth().height(14.dp)); ShimmerBox(Modifier.fillMaxWidth(0.85f).height(14.dp))
        repeat(5) { ShimmerBox(Modifier.fillMaxWidth().height(48.dp)) }
    }
}
