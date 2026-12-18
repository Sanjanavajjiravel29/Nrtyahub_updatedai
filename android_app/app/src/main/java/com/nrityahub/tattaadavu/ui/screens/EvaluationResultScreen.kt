package com.nrityahub.tattaadavu.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nrityahub.tattaadavu.data.EvaluationApiResponse
import com.nrityahub.tattaadavu.data.StudentFeedbackMapper
import com.nrityahub.tattaadavu.ui.components.BharatanatyamCard
import com.nrityahub.tattaadavu.ui.components.GentleRetryPulse
import com.nrityahub.tattaadavu.ui.components.GoldStarBurstCelebration
import com.nrityahub.tattaadavu.ui.components.LotusOrnamentDivider
import com.nrityahub.tattaadavu.ui.theme.IvoryCard
import com.nrityahub.tattaadavu.ui.theme.LocalNrityaColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EvaluationResultScreen(
    response: EvaluationApiResponse,
    onRetryLesson: () -> Unit,
    onBackToCurriculum: () -> Unit
) {
    val extra = LocalNrityaColors.current
    val ev = response.evaluation
    val isUncertain = ev.assessmentStatus == "UNCERTAIN"
    val friendly = remember(ev) { StudentFeedbackMapper.toFriendlyResult(ev) }

    val bannerBg = when {
        isUncertain -> extra.neutralContainer
        ev.stepPassed -> extra.passContainer
        else -> extra.retryContainer
    }
    val bannerAccent = when {
        isUncertain -> extra.neutralColor
        ev.stepPassed -> extra.passColor
        else -> extra.retryColor
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Practice Feedback", color = IvoryCard) },
                navigationIcon = {
                    IconButton(onClick = onBackToCurriculum) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = IvoryCard)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = extra.headerMaroon)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BharatanatyamCard(containerColor = bannerBg, borderColor = bannerAccent) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!isUncertain && ev.stepPassed) {
                        GoldStarBurstCelebration(stars = ev.starsAwarded ?: 4)
                    } else {
                        GentleRetryPulse(stars = ev.starsAwarded)
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = friendly.headline,
                        style = MaterialTheme.typography.headlineSmall,
                        color = bannerAccent,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = friendly.subtext,
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = friendly.outcomeMessage,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }

            LotusOrnamentDivider()

            BharatanatyamCard {
                if (friendly.strengths.isNotEmpty()) {
                    Text("What Went Well", style = MaterialTheme.typography.titleMedium, color = extra.passColor)
                    Spacer(modifier = Modifier.height(6.dp))
                    friendly.strengths.forEach { s ->
                        Text("• $s", style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    if (friendly.corrections.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }

                if (friendly.corrections.isNotEmpty()) {
                    Text("Tips for Next Practice", style = MaterialTheme.typography.titleMedium, color = extra.retryColor)
                    Spacer(modifier = Modifier.height(6.dp))
                    friendly.corrections.forEach { c ->
                        Text("• $c", style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                } else if (!isUncertain) {
                    Text("Keep Going!", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Beautiful effort! Keep practising.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRetryLesson,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Replay, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Practise Again")
                }
                OutlinedButton(
                    onClick = onBackToCurriculum,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Back to Lessons")
                }
            }
        }
    }
}
