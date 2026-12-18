package com.nrityahub.tattaadavu.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nrityahub.tattaadavu.ui.theme.IvoryCard
import com.nrityahub.tattaadavu.ui.theme.LocalNrityaColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun BharatanatyamCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = LocalNrityaColors.current.cardBorder,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun LotusOrnamentDivider(modifier: Modifier = Modifier) {
    val gold = LocalNrityaColors.current.goldAccent
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(gold.copy(alpha = 0.45f))
        )
        Canvas(
            modifier = Modifier
                .padding(horizontal = 10.dp)
                .size(20.dp)
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = size.minDimension / 2.2f
            val diamond = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r * 0.75f, cy)
                lineTo(cx, cy + r)
                lineTo(cx - r * 0.75f, cy)
                close()
            }
            drawPath(diamond, color = gold, style = Stroke(width = 2.2f))
            drawCircle(color = gold, radius = 2.8f, center = Offset(cx, cy))
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(gold.copy(alpha = 0.45f))
        )
    }
}

@Composable
fun FiveStarRow(
    stars: Int?,
    modifier: Modifier = Modifier,
    starSize: Dp = 28.dp
) {
    val gold = LocalNrityaColors.current.goldAccent
    val count = stars?.coerceIn(0, 5) ?: 0
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (i in 1..5) {
            Icon(
                imageVector = if (stars != null && i <= count) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription = "Star $i",
                tint = if (stars != null && i <= count) gold else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(starSize)
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    textColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            color = textColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * Refined traditional temple-inspired welcome header without developer branding.
 */
@Composable
fun NrityaWelcomeHeader(
    trailingContent: @Composable () -> Unit = {}
) {
    val extra = LocalNrityaColors.current
    val gradient = Brush.verticalGradient(
        colors = listOf(
            extra.headerMaroon,
            extra.headerMaroon.copy(alpha = 0.92f)
        )
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.Transparent,
        shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .background(gradient)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TempleLotusMark(tint = extra.goldAccent)
                        Text(
                            text = "Namaskaram!",
                            color = extra.goldAccent,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Welcome to your Bharatanatyam Journey",
                        color = IvoryCard,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Learn, practise and shine one step at a time.",
                        color = IvoryCard.copy(alpha = 0.86f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic
                    )
                }
                trailingContent()
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.5.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                extra.goldAccent.copy(alpha = 0.75f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
    }
}

@Composable
private fun TempleLotusMark(tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.42f
        val petal = Path().apply {
            moveTo(cx, cy - r)
            quadraticTo(cx + r * 0.85f, cy, cx, cy + r * 0.85f)
            quadraticTo(cx - r * 0.85f, cy, cx, cy - r)
            close()
        }
        drawPath(petal, color = tint, style = Stroke(width = 2.0f))
        drawCircle(color = tint, radius = 2.2f, center = Offset(cx, cy))
    }
}

/**
 * Gold star burst celebration for 4-5 star passes.
 */
@Composable
fun GoldStarBurstCelebration(stars: Int) {
    val gold = LocalNrityaColors.current.goldAccent
    val burstProgress = remember { Animatable(0f) }
    val starScale = remember { Animatable(0.6f) }

    LaunchedEffect(stars) {
        burstProgress.snapTo(0f)
        starScale.snapTo(0.6f)
        burstProgress.animateTo(1f, animationSpec = tween(900, easing = FastOutSlowInEasing))
        starScale.animateTo(1f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(180.dp, 72.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val progress = burstProgress.value
            val alpha = (1f - progress).coerceIn(0f, 1f)
            if (alpha > 0.02f) {
                val rays = 12
                for (i in 0 until rays) {
                    val angle = (2.0 * PI * i) / rays
                    val dist = 20f + progress * 58f
                    val px = cx + (cos(angle) * dist).toFloat()
                    val py = cy + (sin(angle) * dist * 0.55f).toFloat()
                    drawCircle(
                        color = gold.copy(alpha = alpha * 0.85f),
                        radius = (5f - progress * 2.5f).coerceAtLeast(1.5f),
                        center = Offset(px, py)
                    )
                }
            }
        }
        Box(
            modifier = Modifier.graphicsLayer {
                scaleX = starScale.value
                scaleY = starScale.value
            }
        ) {
            FiveStarRow(stars = stars, starSize = 36.dp)
        }
    }
}

/**
 * Calm, supportive breathing pulse for retry encouragement (0-3 stars).
 */
@Composable
fun GentleRetryPulse(stars: Int?) {
    val extra = LocalNrityaColors.current
    val transition = rememberInfiniteTransition(label = "retry_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.graphicsLayer {
                scaleX = pulse
                scaleY = pulse
            },
            shape = RoundedCornerShape(999.dp),
            color = extra.goldSoftContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, extra.goldAccent.copy(alpha = 0.5f))
        ) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                FiveStarRow(stars = stars, starSize = 32.dp)
            }
        }
    }
}
