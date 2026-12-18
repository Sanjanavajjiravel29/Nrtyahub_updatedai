package com.nrityahub.tattaadavu.coaching

import kotlin.math.abs
import kotlin.math.max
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

/**
 * Arm, hip-to-shoulder, and leg reference bounds extracted directly from validated frames
 * of `Tatta_Adavu_1.mp4` (`cache/tatta_adavu_1_ref_features.json`, 197 frames).
 * No angles or body proportions are invented outside observed teacher reference video ranges.
 */
object Lesson1ReferencePoseProfile {
    // Reference waist-level hands: wrist_y - midShoulder_y normalized by torso length (p10..p90: 0.561..0.627)
    const val REF_WRIST_REL_SHOULDER_MIN = 0.36f
    const val REF_WRIST_REL_SHOULDER_MAX = 0.88f

    // Reference wrist_y - midHip_y normalized by torso length (p10..p90: -0.439..-0.373)
    const val REF_WRIST_REL_HIP_MAX = -0.14f

    // Reference lateral hand distance from hip midline / shoulder width (p10..p90: 0.416..0.521)
    const val REF_WRIST_LATERAL_MAX = 0.78f

    // Reference elbow flexion angle bounds in degrees (observed p10..p90: 64.7..70.2 deg)
    const val REF_ELBOW_ANGLE_MAX = 120.0f

    // Reference ankle separation / hip width max observed in Tatta_Adavu_1.mp4 is 1.344
    // Only flag grossly wide stance well above validated reference max; never claim 3-finger physical calibration.
    const val REF_ANKLE_HIP_RATIO_WIDE_THRESHOLD = 1.75f

    // Reference Araimandi hip-lowering target relative to upright head-to-hip vertical baseline
    const val ARAIMANDI_TARGET_LOWERING_RATIO = 0.15f
    const val ARAIMANDI_MIN_ACCEPTABLE_LOWERING_RATIO = 0.095f

    // Reference normalized ankle transition velocity range (p10=0.055, p50=0.428, p90=0.825, max=1.490 torso/s)
    const val MIN_ACTIVE_ANKLE_SPEED_TORSO_PER_SEC = 0.045f
    const val MAX_SMOOTH_SPEED_STD_DEV = 0.95f
}

data class LivePoseFrameMetrics(
    val landmarks: List<NormalizedLandmarkPoint>,
    val headConf: Float,
    val torsoConf: Float,
    val lowerConf: Float,
    val overallConf: Float,
    val armConf: Float = 0f,
    val spineTiltDeg: Float,
    val headTiltDeg: Float?,
    val headOffsetRatio: Float?,
    val headToHipVertical: Float,
    val midHipY: Float,
    val midAnkleY: Float,
    val worldKneeAngle: Float?,
    val avgWristRelShoulderY: Float? = null,
    val avgWristRelHipY: Float? = null,
    val maxWristLateralRatio: Float? = null,
    val maxElbowAngleDeg: Float? = null,
    val ankleGapToHipRatio: Float? = null,
    val ankleSpeedTorsoPerSec: Float? = null,
    val faceCapability: FaceExpressionCapability = FaceExpressionCapability.MODEL_UNAVAILABLE,
    val smileScore: Float? = null,
    val faceConfidence: Float = 0f
)

data class LiveCoachingOutput(
    val status: PostureFeedbackStatus,
    val statusMessage: String,
    val speechCue: String?,
    val landmarks: List<NormalizedLandmarkPoint>,
    val araimandiBaselineValidated: Boolean,
    val faceCapability: FaceExpressionCapability = FaceExpressionCapability.MODEL_UNAVAILABLE,
    val capabilitySummary: String = "Spine, Head, Hands, Araimandi & transitions active • Smile unmeasured"
)

/**
 * Stateful, confidence-gated real-time dance coach for Tatta Adavu Lesson 1.
 * Issues one highest-priority, short English spoken correction per cooldown only when
 * confidence, temporal median smoothing, and validated reference/baseline checks pass.
 */
class LiveCoachingEvaluator(
    private val globalSpeechCooldownMs: Long = 6_000L,
    private val perCueCooldownMs: Long = 12_000L
) {
    private val spineHistory = ArrayDeque<Float>()
    private val headTiltHistory = ArrayDeque<Float>()
    private val headOffsetHistory = ArrayDeque<Float>()
    private val wristRelShoulderHistory = ArrayDeque<Float>()
    private val wristRelHipHistory = ArrayDeque<Float>()
    private val wristLateralHistory = ArrayDeque<Float>()
    private val elbowAngleHistory = ArrayDeque<Float>()
    private val ankleGapHistory = ArrayDeque<Float>()
    private val ankleSpeedHistory = ArrayDeque<Float>()

    private val standingH2hSamples = ArrayDeque<Float>()
    private val standingHipYSamples = ArrayDeque<Float>()
    private val standingAnkleSamples = ArrayDeque<Float>()

    private var validatedHeadToHipRef: Float? = null
    private var validatedStandingHipY: Float? = null
    private var validatedStandingAnkleY: Float? = null
    private var framesSinceBaseline = 0
    private var recordingStartMs: Long? = null
    private var lowSpeedSinceMs: Long? = null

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
        wristRelShoulderHistory.clear()
        wristRelHipHistory.clear()
        wristLateralHistory.clear()
        elbowAngleHistory.clear()
        ankleGapHistory.clear()
        ankleSpeedHistory.clear()
        standingH2hSamples.clear()
        standingHipYSamples.clear()
        standingAnkleSamples.clear()
        validatedHeadToHipRef = null
        validatedStandingHipY = null
        validatedStandingAnkleY = null
        framesSinceBaseline = 0
        recordingStartMs = null
        lowSpeedSinceMs = null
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
        if (isRecording && recordingStartMs == null) {
            recordingStartMs = timestampMs
        } else if (!isRecording) {
            recordingStartMs = null
            lowSpeedSinceMs = null
        }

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
                araimandiBaselineValidated = validatedHeadToHipRef != null,
                faceCapability = metrics?.faceCapability ?: FaceExpressionCapability.MODEL_UNAVAILABLE
            )
        }

        lowConfStreak = 0
        pushWindow(spineHistory, metrics.spineTiltDeg, 5)
        metrics.headTiltDeg?.let { pushWindow(headTiltHistory, it, 5) }
        metrics.headOffsetRatio?.let { pushWindow(headOffsetHistory, it, 5) }

        if (metrics.armConf >= 0.58f) {
            metrics.avgWristRelShoulderY?.let { pushWindow(wristRelShoulderHistory, it, 5) }
            metrics.avgWristRelHipY?.let { pushWindow(wristRelHipHistory, it, 5) }
            metrics.maxWristLateralRatio?.let { pushWindow(wristLateralHistory, it, 5) }
            metrics.maxElbowAngleDeg?.let { pushWindow(elbowAngleHistory, it, 5) }
        }
        if (metrics.lowerConf >= 0.58f) {
            metrics.ankleGapToHipRatio?.let { pushWindow(ankleGapHistory, it, 5) }
            metrics.ankleSpeedTorsoPerSec?.let { pushWindow(ankleSpeedHistory, it, 10) }
        }

        val medSpine = medianOf(spineHistory)
        val medHeadTilt = if (headTiltHistory.isNotEmpty() && metrics.headConf >= 0.55f) medianOf(headTiltHistory) else null
        val medHeadOffset = if (headOffsetHistory.isNotEmpty() && metrics.headConf >= 0.55f) medianOf(headOffsetHistory) else null

        updateAraimandiBaseline(metrics)

        var frameSeverity = PostureFeedbackStatus.GOOD
        var primaryMessage = "Posture looks balanced"
        var pendingCue: String? = null

        fun recordIssue(severity: PostureFeedbackStatus, cue: String) {
            frameSeverity = maxSeverity(frameSeverity, severity)
            if (pendingCue == null) {
                primaryMessage = cue
                pendingCue = cue
            }
        }

        // Priority 1: Spine straightness
        if (medSpine > 16.0f) {
            recordIssue(PostureFeedbackStatus.NEEDS_ATTENTION, "Keep your back straight.")
        } else if (medSpine > 10.5f) {
            recordIssue(PostureFeedbackStatus.SLIGHT_CORRECTION, "Keep your back straight.")
        }

        // Priority 2: Head straightness
        if (medHeadTilt != null && medHeadOffset != null) {
            if (medHeadTilt > 16.0f || medHeadOffset > 0.24f) {
                recordIssue(PostureFeedbackStatus.NEEDS_ATTENTION, "Keep your head straight.")
            } else if (medHeadTilt > 10.5f || medHeadOffset > 0.16f) {
                recordIssue(PostureFeedbackStatus.SLIGHT_CORRECTION, "Keep your head straight.")
            }
        }

        // Priority 3: Validated Araimandi depth (targets teacher-approved 15% of head-to-hip)
        val refH2h = validatedHeadToHipRef
        val refHipY = validatedStandingHipY
        val refAnkY = validatedStandingAnkleY
        if (refH2h != null && refHipY != null && refAnkY != null &&
            metrics.lowerConf >= 0.58f && metrics.headConf >= 0.55f &&
            metrics.headToHipVertical > 0.05f
        ) {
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
                val inStanceOrMoved = (knee != null && knee < 163.0f) || framesSinceBaseline >= 10
                if (inStanceOrMoved) {
                    val loweringRatio = ((metrics.midHipY - refHipY).coerceAtLeast(0f)) / refH2h
                    if (loweringRatio < Lesson1ReferencePoseProfile.ARAIMANDI_MIN_ACCEPTABLE_LOWERING_RATIO) {
                        val sev = if (knee != null && knee < 163.0f && loweringRatio < 0.06f) {
                            PostureFeedbackStatus.NEEDS_ATTENTION
                        } else {
                            PostureFeedbackStatus.SLIGHT_CORRECTION
                        }
                        recordIssue(sev, "Sit properly in araimandi.")
                    }
                }
            }
        }

        // Priority 4: Hand & arm positioning compared against Tatta_Adavu_1.mp4 reference waist pose
        if (metrics.armConf >= 0.58f &&
            wristRelShoulderHistory.isNotEmpty() &&
            wristRelHipHistory.isNotEmpty() &&
            wristLateralHistory.isNotEmpty() &&
            elbowAngleHistory.isNotEmpty()
        ) {
            val relSh = medianOf(wristRelShoulderHistory)
            val relHip = medianOf(wristRelHipHistory)
            val lat = medianOf(wristLateralHistory)
            val elbAngle = medianOf(elbowAngleHistory)

            when {
                relSh < Lesson1ReferencePoseProfile.REF_WRIST_REL_SHOULDER_MIN ->
                    recordIssue(PostureFeedbackStatus.SLIGHT_CORRECTION, "Lower your hands to your waist.")
                relHip > Lesson1ReferencePoseProfile.REF_WRIST_REL_HIP_MAX ||
                    (elbAngle > Lesson1ReferencePoseProfile.REF_ELBOW_ANGLE_MAX && relSh > 0.72f) ->
                    recordIssue(PostureFeedbackStatus.SLIGHT_CORRECTION, "Keep your hands on your waist.")
                lat > Lesson1ReferencePoseProfile.REF_WRIST_LATERAL_MAX ->
                    recordIssue(PostureFeedbackStatus.SLIGHT_CORRECTION, "Hold your hands cleanly on your waist.")
            }
        }

        // Priority 5: Wide leg positioning relative to dancer's hip width (no false 3-finger physical claim)
        if (metrics.lowerConf >= 0.60f && ankleGapHistory.isNotEmpty()) {
            val medAnkleGap = medianOf(ankleGapHistory)
            if (medAnkleGap > Lesson1ReferencePoseProfile.REF_ANKLE_HIP_RATIO_WIDE_THRESHOLD) {
                recordIssue(PostureFeedbackStatus.SLIGHT_CORRECTION, "Keep your legs closer together.")
            }
        }

        // Priority 6: Movement & speed transition steadiness during active recording
        val recStart = recordingStartMs
        if (isRecording && recStart != null && timestampMs - recStart >= 3_000L &&
            metrics.lowerConf >= 0.58f && ankleSpeedHistory.size >= 6
        ) {
            val meanSpeed = ankleSpeedHistory.average().toFloat()
            val variance = ankleSpeedHistory.map { (it - meanSpeed) * (it - meanSpeed) }.average().toFloat()
            val stdSpeed = sqrt(variance)

            if (meanSpeed < Lesson1ReferencePoseProfile.MIN_ACTIVE_ANKLE_SPEED_TORSO_PER_SEC) {
                val stalledSince = lowSpeedSinceMs ?: timestampMs.also { lowSpeedSinceMs = it }
                if (timestampMs - stalledSince >= 2_800L) {
                    recordIssue(PostureFeedbackStatus.SLIGHT_CORRECTION, "Keep moving with the beat.")
                }
            } else {
                lowSpeedSinceMs = null
                if (stdSpeed > Lesson1ReferencePoseProfile.MAX_SMOOTH_SPEED_STD_DEV) {
                    recordIssue(PostureFeedbackStatus.SLIGHT_CORRECTION, "Keep your transitions smooth.")
                }
            }
        }

        // Priority 7 (optional if FaceLandmarker model is bundled): never fake with Pose
        if (metrics.faceCapability == FaceExpressionCapability.READY &&
            metrics.faceConfidence >= 0.60f &&
            metrics.smileScore != null &&
            metrics.smileScore < 0.20f
        ) {
            recordIssue(PostureFeedbackStatus.SLIGHT_CORRECTION, "Maintain a pleasant smile.")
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
            canSpeak(pendingCue!!, timestampMs)
        ) {
            lastAnySpeechMs = timestampMs
            lastCueSpeechMs[pendingCue!!] = timestampMs
            pendingCue
        } else {
            null
        }

        val faceNote = if (metrics.faceCapability == FaceExpressionCapability.READY) {
            "Smile active"
        } else {
            "Smile unmeasured"
        }

        return LiveCoachingOutput(
            status = stableStatus,
            statusMessage = if (stableStatus == PostureFeedbackStatus.GOOD) "Posture looks balanced" else primaryMessage,
            speechCue = spokenCue,
            landmarks = metrics.landmarks,
            araimandiBaselineValidated = validatedHeadToHipRef != null,
            faceCapability = metrics.faceCapability,
            capabilitySummary = "Spine, Head, Hands, Araimandi & transitions • $faceNote"
        )
    }

    private fun updateAraimandiBaseline(metrics: LivePoseFrameMetrics) {
        if (validatedHeadToHipRef != null) return
        val knee = metrics.worldKneeAngle ?: return
        if (metrics.headConf < 0.55f || metrics.lowerConf < 0.58f || metrics.headToHipVertical <= 0.05f) return

        if (knee >= 165.0f) {
            pushWindow(standingH2hSamples, metrics.headToHipVertical, 6)
            pushWindow(standingHipYSamples, metrics.midHipY, 6)
            pushWindow(standingAnkleSamples, metrics.midAnkleY, 6)
            if (standingH2hSamples.size >= 4) {
                val meanH2h = standingH2hSamples.average().toFloat()
                val variance = standingH2hSamples.map { (it - meanH2h) * (it - meanH2h) }.average().toFloat()
                val cv = sqrt(variance) / max(1e-4f, meanH2h)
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
