package com.nrityahub.tattaadavu.coaching

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

private val SKELETON_EDGES = listOf(
    11 to 12, 11 to 23, 12 to 24, 23 to 24,
    11 to 13, 13 to 15, 12 to 14, 14 to 16,
    23 to 25, 25 to 27, 24 to 26, 26 to 28,
    27 to 29, 28 to 30, 27 to 31, 28 to 32
)

private val DISPLAY_JOINTS = listOf(0, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28)

/**
 * Translucent body landmark skeleton overlay that keeps the dancer clearly visible behind it.
 */
@Composable
fun PoseSkeletonOverlay(
    landmarks: List<NormalizedLandmarkPoint>,
    status: PostureFeedbackStatus,
    modifier: Modifier = Modifier
) {
    val lineColor = when (status) {
        PostureFeedbackStatus.GOOD -> Color(0xFF2FA86B).copy(alpha = 0.72f)
        PostureFeedbackStatus.SLIGHT_CORRECTION -> Color(0xFFE89A2C).copy(alpha = 0.78f)
        PostureFeedbackStatus.NEEDS_ATTENTION -> Color(0xFFD94A4A).copy(alpha = 0.80f)
        PostureFeedbackStatus.NEUTRAL -> Color(0xFFEADBC8).copy(alpha = 0.45f)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (landmarks.size < 33 || status == PostureFeedbackStatus.NEUTRAL) return@Canvas

        val strokePx = 2.6.dp.toPx()
        val jointRadius = 4.2.dp.toPx()

        for ((a, b) in SKELETON_EDGES) {
            val pa = landmarks[a]
            val pb = landmarks[b]
            if (pa.visibility >= 0.45f && pb.visibility >= 0.45f) {
                drawLine(
                    color = lineColor,
                    start = Offset(pa.x * size.width, pa.y * size.height),
                    end = Offset(pb.x * size.width, pb.y * size.height),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
        }

        for (idx in DISPLAY_JOINTS) {
            val pt = landmarks[idx]
            if (pt.visibility >= 0.45f) {
                val center = Offset(pt.x * size.width, pt.y * size.height)
                drawCircle(color = Color.White.copy(alpha = 0.75f), radius = jointRadius + 1.2f, center = center)
                drawCircle(color = lineColor, radius = jointRadius, center = center)
            }
        }
    }
}
