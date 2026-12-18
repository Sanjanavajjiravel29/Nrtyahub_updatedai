package com.nrityahub.tattaadavu.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nrityahub.tattaadavu.data.AttemptSummary
import com.nrityahub.tattaadavu.data.LessonSummary
import com.nrityahub.tattaadavu.ui.PracticeUiState
import com.nrityahub.tattaadavu.ui.components.BharatanatyamCard
import com.nrityahub.tattaadavu.ui.components.FiveStarRow
import com.nrityahub.tattaadavu.ui.components.LotusOrnamentDivider
import com.nrityahub.tattaadavu.ui.components.NrityaWelcomeHeader
import com.nrityahub.tattaadavu.ui.components.StatusPill
import com.nrityahub.tattaadavu.ui.theme.IvoryCard
import com.nrityahub.tattaadavu.ui.theme.LocalNrityaColors

@Composable
fun CurriculumHomeScreen(
    state: PracticeUiState,
    onWatchLesson1: () -> Unit,
    onOpenCameraDirect: () -> Unit,
    onRefresh: () -> Unit,
    onToggleTheme: () -> Unit
) {
    val extra = LocalNrityaColors.current

    Column(modifier = Modifier.fillMaxSize()) {
        NrityaWelcomeHeader(
            trailingContent = {
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        imageVector = Icons.Default.Brightness6,
                        contentDescription = "Switch Theme",
                        tint = IvoryCard
                    )
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(modifier = Modifier.height(6.dp)) }

            if (state.isLoadingCurriculum && state.curriculum == null) {
                item {
                    BharatanatyamCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Text("Loading your lessons...")
                        }
                    }
                }
            }

            if (state.errorMessage != null) {
                item {
                    BharatanatyamCard(
                        containerColor = extra.retryContainer,
                        borderColor = extra.retryColor
                    ) {
                        Text(
                            text = "Connection Notice",
                            style = MaterialTheme.typography.titleMedium,
                            color = extra.retryColor
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = state.errorMessage, style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Try Again")
                        }
                    }
                }
            }

            state.curriculum?.let { curr ->
                val prog = curr.lesson1Progress
                item {
                    BharatanatyamCard(
                        containerColor = MaterialTheme.colorScheme.surface,
                        borderColor = extra.goldAccent
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                StatusPill(
                                    text = if (prog.unlockedNextStep) "Step 1 Mastered" else "Current Lesson • Step 1",
                                    textColor = if (prog.unlockedNextStep) extra.passColor else MaterialTheme.colorScheme.primary,
                                    containerColor = if (prog.unlockedNextStep) extra.passContainer else MaterialTheme.colorScheme.primaryContainer
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Tatta Adavu — Step 1",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "Tai Ya Tai Hi",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Best Stars",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FiveStarRow(stars = prog.bestStars, starSize = 20.dp)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (prog.unlockedNextStep) {
                                        "Step 1 complete!"
                                    } else {
                                        "4–5 ★ unlocks next"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (prog.unlockedNextStep) extra.passColor else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onWatchLesson1,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Watch & Practise")
                            }
                            OutlinedButton(
                                onClick = onOpenCameraDirect,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Open Camera")
                            }
                        }
                    }
                }

                item {
                    LotusOrnamentDivider(modifier = Modifier.padding(vertical = 2.dp))
                }

                item {
                    Text(
                        text = "Your Tatta Adavu Journey",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                items(curr.lessons, key = { "lesson_${it.lessonNumber}" }) { lesson ->
                    LessonRoadmapCard(lesson = lesson, onOpenLesson1 = onWatchLesson1)
                }

                if (curr.recentAttempts.isNotEmpty()) {
                    item {
                        LotusOrnamentDivider(modifier = Modifier.padding(vertical = 2.dp))
                    }
                    item {
                        Text(
                            text = "Recent Practice",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    items(curr.recentAttempts.take(5), key = { "attempt_${it.id}" }) { attempt ->
                        AttemptHistoryCard(attempt = attempt)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun LessonRoadmapCard(
    lesson: LessonSummary,
    onOpenLesson1: () -> Unit
) {
    val extra = LocalNrityaColors.current
    val isOpen = lesson.isActive && lesson.isUnlocked
    val isPrereqMetAwaitingGuide = !isOpen && lesson.unlockState == "PREREQUISITE_MET_AWAITING_CRITERIA"

    val subtitle = when {
        isOpen && lesson.bestStars >= 4 -> "Completed • ${lesson.bestStars}/5 ★"
        isOpen -> "Available now • Watch and practise"
        isPrereqMetAwaitingGuide -> "Step 1 complete • Next guide coming soon"
        else -> "Complete previous step with 4–5 ★"
    }

    BharatanatyamCard(
        modifier = if (isOpen) Modifier.clickable { onOpenLesson1() } else Modifier,
        containerColor = when {
            isOpen -> MaterialTheme.colorScheme.surface
            isPrereqMetAwaitingGuide -> extra.goldSoftContainer.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        borderColor = when {
            isOpen -> extra.goldAccent
            isPrereqMetAwaitingGuide -> extra.goldAccent.copy(alpha = 0.65f)
            else -> extra.cardBorder.copy(alpha = 0.5f)
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                when {
                    isOpen && lesson.bestStars >= 4 -> {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Completed",
                            tint = extra.passColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    !isOpen -> {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Locked",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                }
                Column {
                    Text(
                        text = "Step ${lesson.lessonNumber}: Tatta Adavu",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            when {
                isOpen -> StatusPill(
                    text = "${lesson.bestStars}/5 ★",
                    textColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    containerColor = extra.goldSoftContainer
                )
                isPrereqMetAwaitingGuide -> StatusPill(
                    text = "Unlocked Soon",
                    textColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    containerColor = extra.goldSoftContainer
                )
                else -> StatusPill(
                    text = "Locked",
                    textColor = extra.neutralColor,
                    containerColor = extra.neutralContainer
                )
            }
        }
    }
}

@Composable
private fun AttemptHistoryCard(attempt: AttemptSummary) {
    val extra = LocalNrityaColors.current
    val isUncertain = attempt.assessmentStatus == "UNCERTAIN"
    BharatanatyamCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Practice #${attempt.id}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = when {
                        isUncertain -> "Try again with clearer view"
                        attempt.stepPassed -> "Beautifully done!"
                        else -> "Keep practising"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isUncertain) {
                StatusPill(
                    text = "Not scored",
                    textColor = extra.neutralColor,
                    containerColor = extra.neutralContainer
                )
            } else {
                FiveStarRow(stars = attempt.starsAwarded, starSize = 20.dp)
            }
        }
    }
}
