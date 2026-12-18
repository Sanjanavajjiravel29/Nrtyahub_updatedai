package com.nrityahub.tattaadavu.coaching

import kotlin.math.abs
import kotlin.math.sqrt

enum class PostureFeedbackStatus {
    NEUTRAL,
    GOOD,
    SLIGHT_CORRECTION,
    NEEDS_ATTENTION
}

data class NormalizedLandmarkPoint(
    val x: Float,
    val y: Float,
    val visibility: Float
)

data class LivePoseFrameMetrics(
    val landmarks: List<NormalizedLandmarkPoint>,
    val headConf: Float,
    val torsoConf: Float,
    val lowerConf: Float,
    val overallConf: Float,
    val spineTiltDeg: Float,
    val headTiltDeg: Float?,
    val headOffsetRatio: Float?,
    val headToHipVertical: Float,
    val midHipY: Float,
    val midAnkleY: Float,
    val worldKneeAngle: Float?
)

data class LiveCoachingOutput(
    val status: PostureFeedbackStatus,
    val statusMessage: String,
    val speechCue: String?,
    val landmarks: List<NormalizedLandmarkPoint>,
    val araimandiBaselineValidated: Boolean
)

/**
 * Stateful, confidence-gated real-time posture coach.
 * Evaluates ONLY reliably measurable MediaPipe Pose criteria (spine, head, and validated Araimandi depth).
 * Never invents feedback for 180-degree turnout, 3-finger leg spacing, or facial smile without calibration/models.
 */
class LiveCoachingEvaluator(
    private val globalSpeechCooldownMs: Long = 6_500L,
    private val perCueCooldownMs: Long = 12_000L
) {
    private val spineHistory = ArrayDeque<Float>()
    private val headTiltHistory = ArrayDeque<Float>()
    private val headOffsetHistory = ArrayDeque<Float>()

    private val standingH2hSamples = ArrayDeque<Float>()
    private val standingHipYSamples = ArrayDeque<Float>()
    private val standingAnkleSamples = ArrayDeque<Float>()

    private var validatedHeadToHipRef: Float? = null
    private var validatedStandingHipY: Float? = null
    private var validatedStandingAnkleY: Float? = null
    private var framesSinceBaseline = 0

    private var lowConfStreak = 0
    private var candidateStatus: PostureFeedbackStatus = PostureFeedbackStatus.NEUTRAL
    private var candidateStreak = 0
    private var stableStatus: PostureFeedbackStatus = PostureFeedbackStatus.NEUTRAL

    private var lastAnySpeechMs = -100_000L
    private val lastCueSpeechMs = mutableMapOf<String, Long>()

    fun reset() {
        spineHistory.clear()
        headTiltHistory.clear()
        headOffsetHistory.clear()
        standingH2hSamples.clear()
        standingHipYSamples.clear()
        standingAnkleSamples.clear()
        validatedHeadToHipRef = null
        validatedStandingHipY = null
        validatedStandingAnkleY = null
        framesSinceBaseline = 0
        lowConfStreak = 0
        candidateStatus = PostureFeedbackStatus.NEUTRAL
        candidateStreak = 0
        stableStatus = PostureFeedbackStatus.NEUTRAL
        lastAnySpeechMs = -100_000L
        lastCueSpeechMs.clear()
    }

    fun evaluateFrame(
        metrics: LivePoseFrameMetrics?,
        timestampMs: Long,
        isRecording: Boolean,
        isVoiceMuted: Boolean
    ): LiveCoachingOutput {
        if (metrics == null || metrics.overallConf < 0.55f || metrics.torsoConf < 0.55f || metrics.landmarks.size < 29) {
            lowConfStreak += 1
            if (lowConfStreak >= 3) {
                stableStatus = PostureFeedbackStatus.NEUTRAL
                candidateStatus = PostureFeedbackStatus.NEUTRAL
                candidateStreak = 0
            }
            return LiveCoachingOutput(
                status = PostureFeedbackStatus.NEUTRAL,
                statusMessage = "Step clearly into view",
                speechCue = null,
                landmarks = emptyList(),
                araimandiBaselineValidated = validatedHeadToHipRef != null
            )
        }

        lowConfStreak = 0
        pushWindow(spineHistory, metrics.spineTiltDeg, 5)
        metrics.headTiltDeg?.let { pushWindow(headTiltHistory, it, 5) }
        metrics.headOffsetRatio?.let { pushWindow(headOffsetHistory, it, 5) }

        val medSpine = medianOf(spineHistory)
        val medHeadTilt = if (headTiltHistory.isNotEmpty() && metrics.headConf >= 0.55f) medianOf(headTiltHistory) else null
        val medHeadOffset = if (headOffsetHistory.isNotEmpty() && metrics.headConf >= 0.55f) medianOf(headOffsetHistory) else null

        // Track & validate standing baseline before evaluating Araimandi hip lowering
        updateAraimandiBaseline(metrics)

        var frameSeverity = PostureFeedbackStatus.GOOD
        var primaryMessage = "Posture looks balanced"
        var pendingCue: String? = null

        // 1. Spine straightness
        if (medSpine > 16.0f) {
            frameSeverity = PostureFeedbackStatus.NEEDS_ATTENTION
            primaryMessage = "Keep your back straight."
            pendingCue = "Keep your back straight."
        } else if (medSpine > 10.5f) {
            frameSeverity = maxSeverity(frameSeverity, PostureFeedbackStatus.SLIGHT_CORRECTION)
            if (pendingCue == null) {
                primaryMessage = "Keep your back straight."
                pendingCue = "Keep your back straight."
            }
        }

        // 2. Head straightness
        if (medHeadTilt != null && medHeadOffset != null) {
            if (medHeadTilt > 16.0f || medHeadOffset > 0.24f) {
                frameSeverity = PostureFeedbackStatus.NEEDS_ATTENTION
                if (pendingCue == null) {
                    primaryMessage = "Keep your head straight."
                    pendingCue = "Keep your head straight."
                }
            } else if (medHeadTilt > 10.5f || medHeadOffset > 0.16f) {
                frameSeverity = maxSeverity(frameSeverity, PostureFeedbackStatus.SLIGHT_CORRECTION)
                if (pendingCue == null) {
                    primaryMessage = "Keep your head straight."
                    pendingCue = "Keep your head straight."
                }
            }
        }

        // 3. Validated Araimandi depth check (ONLY when standing baseline & steady camera are validated)
        val refH2h = validatedHeadToHipRef
        val refHipY = validatedStandingHipY
        val refAnkY = validatedStandingAnkleY
        if (refH2h != null && refHipY != null && refAnkY != null &&
            metrics.lowerConf >= 0.55f && metrics.headConf >= 0.55f &&
            metrics.headToHipVertical > 0.05f
        ) {
            // Invalidate if camera zoomed/shifted significantly
            val scaleDrift = abs(metrics.headToHipVertical - refH2h) / refH2h
            val ankleDrift = abs(metrics.midAnkleY - refAnkY) / refH2h
            if (scaleDrift > 0.14f || ankleDrift > 0.15f) {
                validatedHeadToHipRef = null
                validatedStandingHipY = null
                validatedStandingAnkleY = null
                standingH2hSamples.clear()
                standingHipYSamples.clear()
                standingAnkleSamples.clear()
                framesSinceBaseline = 0
            } else {
                framesSinceBaseline += 1
                val knee = metrics.worldKneeAngle
                val inStanceOrMoved = (knee != null && knee < 163.0f) || framesSinceBaseline >= 8
                if (inStanceOrMoved) {
                    val loweringRatio = ((metrics.midHipY - refHipY).coerceAtLeast(0f)) / refH2h
                    if (loweringRatio < 0.08f) {
                        frameSeverity = maxSeverity(frameSeverity, PostureFeedbackStatus.SLIGHT_CORRECTION)
                        if (pendingCue == null) {
                            primaryMessage = "Sit properly in araimandi."
                            pendingCue = "Sit properly in araimandi."
                        }
                    }
                }
            }
        }

        // Anti-flicker hysteresis: require 3 consecutive agreeing frames to change displayed color
        if (frameSeverity == candidateStatus) {
            candidateStreak += 1
        } else {
            candidateStatus = frameSeverity
            candidateStreak = 1
        }
        if (candidateStreak >= 3) {
            stableStatus = candidateStatus
        }

        val spokenCue = if (
            isRecording &&
            !isVoiceMuted &&
            pendingCue != null &&
            stableStatus != PostureFeedbackStatus.GOOD &&
            stableStatus != PostureFeedbackStatus.NEUTRAL &&
            canSpeak(pendingCue, timestampMs)
        ) {
            lastAnySpeechMs = timestampMs
            lastCueSpeechMs[pendingCue] = timestampMs
            pendingCue
        } else {
            null
        }

        return LiveCoachingOutput(
            status = stableStatus,
            statusMessage = if (stableStatus == PostureFeedbackStatus.GOOD) "Posture looks balanced" else primaryMessage,
            speechCue = spokenCue,
            landmarks = metrics.landmarks,
            araimandiBaselineValidated = validatedHeadToHipRef != null
        )
    }

    private fun updateAraimandiBaseline(metrics: LivePoseFrameMetrics) {
        if (validatedHeadToHipRef != null) return
        val knee = metrics.worldKneeAngle ?: return
        if (metrics.headConf < 0.55f || metrics.lowerConf < 0.55f || metrics.headToHipVertical <= 0.05f) return

        if (knee >= 165.0f) {
            pushWindow(standingH2hSamples, metrics.headToHipVertical, 6)
            pushWindow(standingHipYSamples, metrics.midHipY, 6)
            pushWindow(standingAnkleSamples, metrics.midAnkleY, 6)
            if (standingH2hSamples.size >= 4) {
                val meanH2h = standingH2hSamples.average().toFloat()
                val variance = standingH2hSamples.map { (it - meanH2h) * (it - meanH2h) }.average().toFloat()
                val cv = sqrt(variance) / meanH2h.coerceAtLeast(1e-4f)
                if (cv <= 0.08f) {
                    validatedHeadToHipRef = medianOf(standingH2hSamples)
                    validatedStandingHipY = medianOf(standingHipYSamples)
                    validatedStandingAnkleY = medianOf(standingAnkleSamples)
                    framesSinceBaseline = 0
                }
            }
        }
    }

    private fun canSpeak(cue: String, nowMs: Long): Boolean {
        if (nowMs - lastAnySpeechMs < globalSpeechCooldownMs) return false
        val lastCue = lastCueSpeechMs[cue] ?: -100_000L
        return (nowMs - lastCue) >= perCueCooldownMs
    }

    private fun pushWindow(q: ArrayDeque<Float>, value: Float, maxLen: Int) {
        if (q.size >= maxLen) q.removeFirst()
        q.addLast(value)
    }

    private fun medianOf(q: ArrayDeque<Float>): Float {
        val sorted = q.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) * 0.5f
    }

    private fun maxSeverity(a: PostureFeedbackStatus, b: PostureFeedbackStatus): PostureFeedbackStatus {
        val rank = mapOf(
            PostureFeedbackStatus.NEUTRAL to 0,
            PostureFeedbackStatus.GOOD to 1,
            PostureFeedbackStatus.SLIGHT_CORRECTION to 2,
            PostureFeedbackStatus.NEEDS_ATTENTION to 3
        )
        return if ((rank[a] ?: 0) >= (rank[b] ?: 0)) a else b
    }
}
