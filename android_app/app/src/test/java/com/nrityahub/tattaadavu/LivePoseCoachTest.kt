package com.nrityahub.tattaadavu

import com.nrityahub.tattaadavu.coaching.FaceExpressionCapability
import com.nrityahub.tattaadavu.coaching.Lesson1ReferencePoseProfile
import com.nrityahub.tattaadavu.coaching.LiveCoachingEvaluator
import com.nrityahub.tattaadavu.coaching.LivePoseFrameMetrics
import com.nrityahub.tattaadavu.coaching.NormalizedLandmarkPoint
import com.nrityahub.tattaadavu.coaching.PostureFeedbackStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LivePoseCoachTest {

    private fun dummyLandmarks(vis: Float = 0.9f): List<NormalizedLandmarkPoint> =
        List(33) { NormalizedLandmarkPoint(0.5f, 0.5f, vis) }

    private fun makeMetrics(
        overallConf: Float = 0.9f,
        headConf: Float = 0.9f,
        torsoConf: Float = 0.9f,
        lowerConf: Float = 0.9f,
        armConf: Float = 0.9f,
        spineTiltDeg: Float = 2.0f,
        headTiltDeg: Float? = 2.0f,
        headOffsetRatio: Float? = 0.03f,
        headToHipVertical: Float = 0.30f,
        midHipY: Float = 0.50f,
        midAnkleY: Float = 0.85f,
        worldKneeAngle: Float? = 170.0f,
        avgWristRelShoulderY: Float? = 0.59f,
        avgWristRelHipY: Float? = -0.41f,
        maxWristLateralRatio: Float? = 0.48f,
        maxElbowAngleDeg: Float? = 68.0f,
        ankleGapToHipRatio: Float? = 1.13f,
        ankleSpeedTorsoPerSec: Float? = 0.42f,
        faceCapability: FaceExpressionCapability = FaceExpressionCapability.MODEL_UNAVAILABLE,
        smileScore: Float? = null,
        faceConfidence: Float = 0f
    ): LivePoseFrameMetrics = LivePoseFrameMetrics(
        landmarks = dummyLandmarks(overallConf),
        headConf = headConf,
        torsoConf = torsoConf,
        lowerConf = lowerConf,
        overallConf = overallConf,
        armConf = armConf,
        spineTiltDeg = spineTiltDeg,
        headTiltDeg = headTiltDeg,
        headOffsetRatio = headOffsetRatio,
        headToHipVertical = headToHipVertical,
        midHipY = midHipY,
        midAnkleY = midAnkleY,
        worldKneeAngle = worldKneeAngle,
        avgWristRelShoulderY = avgWristRelShoulderY,
        avgWristRelHipY = avgWristRelHipY,
        maxWristLateralRatio = maxWristLateralRatio,
        maxElbowAngleDeg = maxElbowAngleDeg,
        ankleGapToHipRatio = ankleGapToHipRatio,
        ankleSpeedTorsoPerSec = ankleSpeedTorsoPerSec,
        faceCapability = faceCapability,
        smileScore = smileScore,
        faceConfidence = faceConfidence
    )

    @Test
    fun lowConfidence_remainsNeutralAndNeverInventsSpeech() {
        val coach = LiveCoachingEvaluator()
        for (i in 1..5) {
            val out = coach.evaluateFrame(
                metrics = makeMetrics(overallConf = 0.35f, torsoConf = 0.30f),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            assertEquals(PostureFeedbackStatus.NEUTRAL, out.status)
            assertNull(out.speechCue)
            assertTrue(out.landmarks.isEmpty())
        }
    }

    @Test
    fun spineTilt_speaksWithCooldownAndRespectsMute() {
        val coach = LiveCoachingEvaluator(globalSpeechCooldownMs = 6_000L, perCueCooldownMs = 12_000L)
        var lastCue: String? = null

        for (i in 1..4) {
            val out = coach.evaluateFrame(
                metrics = makeMetrics(spineTiltDeg = 14.0f, worldKneeAngle = 145f),
                timestampMs = 1_000L + i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null) lastCue = out.speechCue
        }
        assertEquals("Keep your back straight.", lastCue)

        val suppressed = coach.evaluateFrame(
            metrics = makeMetrics(spineTiltDeg = 14.0f, worldKneeAngle = 145f),
            timestampMs = 3_000L,
            isRecording = true,
            isVoiceMuted = false
        )
        assertNull(suppressed.speechCue)

        val mutedOut = coach.evaluateFrame(
            metrics = makeMetrics(spineTiltDeg = 18.0f, worldKneeAngle = 145f),
            timestampMs = 30_000L,
            isRecording = true,
            isVoiceMuted = true
        )
        assertNull(mutedOut.speechCue)
    }

    @Test
    fun headTilt_speaksSinglePriorityCorrectionOnlyWhenHeadConfident() {
        val coach = LiveCoachingEvaluator()
        var lastCue: String? = null
        for (i in 1..4) {
            val out = coach.evaluateFrame(
                metrics = makeMetrics(headConf = 0.90f, headTiltDeg = 18.0f, worldKneeAngle = 145f),
                timestampMs = 1_000L + i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null) lastCue = out.speechCue
        }
        assertEquals("Keep your head straight.", lastCue)

        // When both spine and head fail simultaneously, higher-priority spine wins alone
        val priorityCoach = LiveCoachingEvaluator()
        var firstPriorityCue: String? = null
        for (i in 1..4) {
            val out = priorityCoach.evaluateFrame(
                metrics = makeMetrics(spineTiltDeg = 18.0f, headTiltDeg = 18.0f, worldKneeAngle = 145f),
                timestampMs = 1_000L + i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null && firstPriorityCue == null) firstPriorityCue = out.speechCue
        }
        assertEquals("Keep your back straight.", firstPriorityCue)
    }

    @Test
    fun araimandiCorrection_requiresValidatedStandingBaselineFirst() {
        val coach = LiveCoachingEvaluator()

        // Without upright baseline first, bending knees must NOT fake Araimandi lowering
        for (i in 1..5) {
            val out = coach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 140f, midHipY = 0.50f),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            assertFalse(out.araimandiBaselineValidated)
            assertNull(out.speechCue)
        }

        // Capture 5 stable standing frames -> validates baseline
        for (i in 6..10) {
            coach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 172f, midHipY = 0.50f, headToHipVertical = 0.30f),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
        }

        // Shallow Araimandi (lowering = 0.01/0.30 = 3.3% < 15% target) triggers Araimandi speech
        var araimandiCue: String? = null
        for (i in 11..15) {
            val out = coach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 152f, midHipY = 0.51f, headToHipVertical = 0.30f),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            assertTrue(out.araimandiBaselineValidated)
            if (out.speechCue != null) araimandiCue = out.speechCue
        }
        assertEquals("Sit properly in araimandi.", araimandiCue)

        // Achieving 15% depth (0.50 + 0.15*0.30 = 0.545) settles back to GOOD
        var finalStatus = PostureFeedbackStatus.NEUTRAL
        for (i in 16..20) {
            val out = coach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 142f, midHipY = 0.545f, headToHipVertical = 0.30f),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            finalStatus = out.status
        }
        assertEquals(PostureFeedbackStatus.GOOD, finalStatus)
    }

    @Test
    fun handPosition_matchesValidatedLesson1ReferenceAndFlagsHighOrDroppedHands() {
        // Aligned with Tatta_Adavu_1.mp4 waist reference -> GOOD
        val goodCoach = LiveCoachingEvaluator()
        var goodStatus = PostureFeedbackStatus.NEUTRAL
        for (i in 1..4) {
            goodStatus = goodCoach.evaluateFrame(
                metrics = makeMetrics(
                    worldKneeAngle = 145f,
                    avgWristRelShoulderY = 0.59f,
                    avgWristRelHipY = -0.41f,
                    maxWristLateralRatio = 0.48f,
                    maxElbowAngleDeg = 67.0f
                ),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            ).status
        }
        assertEquals(PostureFeedbackStatus.GOOD, goodStatus)

        // Hands lifted too high above waist reference -> speaks correction
        val highCoach = LiveCoachingEvaluator()
        var highCue: String? = null
        for (i in 1..4) {
            val out = highCoach.evaluateFrame(
                metrics = makeMetrics(
                    worldKneeAngle = 145f,
                    avgWristRelShoulderY = 0.22f,
                    avgWristRelHipY = -0.78f
                ),
                timestampMs = 1_000L + i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null) highCue = out.speechCue
        }
        assertEquals("Lower your hands to your waist.", highCue)

        // Hands dropped down alongside thighs -> speaks waist correction
        val dropCoach = LiveCoachingEvaluator()
        var dropCue: String? = null
        for (i in 1..4) {
            val out = dropCoach.evaluateFrame(
                metrics = makeMetrics(
                    worldKneeAngle = 145f,
                    avgWristRelShoulderY = 1.05f,
                    avgWristRelHipY = 0.08f,
                    maxElbowAngleDeg = 162.0f
                ),
                timestampMs = 1_000L + i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null) dropCue = out.speechCue
        }
        assertEquals("Keep your hands on your waist.", dropCue)
    }

    @Test
    fun wideLegPositionAndStalledMovement_triggerHelpfulCuesOnlyWhenConfident() {
        // Grossly wide leg stance (> 1.75x hip width vs 1.34x max in Tatta_Adavu_1.mp4)
        val legCoach = LiveCoachingEvaluator()
        var legCue: String? = null
        for (i in 1..4) {
            val out = legCoach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 145f, ankleGapToHipRatio = 2.05f),
                timestampMs = 1_000L + i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null) legCue = out.speechCue
        }
        assertEquals("Keep your legs closer together.", legCue)

        // Complete movement freeze sustained past 3s active recording triggers rhythm cue
        val speedCoach = LiveCoachingEvaluator()
        var speedCue: String? = null
        val times = listOf(0L, 500L, 1_000L, 1_500L, 2_000L, 2_500L, 3_200L, 4_200L, 5_200L, 6_200L, 6_500L, 6_800L)
        for (t in times) {
            val out = speedCoach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 145f, ankleSpeedTorsoPerSec = 0.01f),
                timestampMs = t,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null) speedCue = out.speechCue
        }
        assertEquals("Keep moving with the beat.", speedCue)

        // Erratic large transition spikes trigger smoothness cue
        val erraticCoach = LiveCoachingEvaluator()
        var erraticCue: String? = null
        val speeds = listOf(0.1f, 0.1f, 0.1f, 0.1f, 0.1f, 0.1f, 3.2f, 0.05f, 3.4f, 0.05f, 3.5f)
        for ((idx, spd) in speeds.withIndex()) {
            val out = erraticCoach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 145f, ankleSpeedTorsoPerSec = spd),
                timestampMs = idx * 450L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null) erraticCue = out.speechCue
        }
        assertEquals("Keep your transitions smooth.", erraticCue)
    }

    @Test
    fun faceExpressionUnavailable_neverFakesSmileSpeechOrCalibration() {
        val coach = LiveCoachingEvaluator()
        var outStatus = PostureFeedbackStatus.NEUTRAL
        for (i in 1..5) {
            val out = coach.evaluateFrame(
                metrics = makeMetrics(
                    worldKneeAngle = 145f,
                    faceCapability = FaceExpressionCapability.MODEL_UNAVAILABLE,
                    smileScore = null
                ),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            outStatus = out.status
            assertNull(out.speechCue)
            assertEquals(FaceExpressionCapability.MODEL_UNAVAILABLE, out.faceCapability)
            assertTrue(out.capabilitySummary.contains("Smile unmeasured"))
        }
        assertEquals(PostureFeedbackStatus.GOOD, outStatus)
        assertEquals(0.15f, Lesson1ReferencePoseProfile.ARAIMANDI_TARGET_LOWERING_RATIO, 0.001f)
    }

    @Test
    fun cameraShift_invalidatesAraimandiBaselineWithoutWrongSpeech() {
        val coach = LiveCoachingEvaluator()
        for (i in 1..5) {
            coach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 172f, headToHipVertical = 0.30f),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
        }
        val shifted = coach.evaluateFrame(
            metrics = makeMetrics(worldKneeAngle = 145f, headToHipVertical = 0.42f, midAnkleY = 0.95f),
            timestampMs = 1_500L,
            isRecording = true,
            isVoiceMuted = false
        )
        assertFalse(shifted.araimandiBaselineValidated)
        assertNotNull(shifted.statusMessage)
    }
}
