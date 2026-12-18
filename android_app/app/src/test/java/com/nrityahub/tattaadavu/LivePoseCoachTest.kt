package com.nrityahub.tattaadavu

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
        spineTiltDeg: Float = 2.0f,
        headTiltDeg: Float? = 2.0f,
        headOffsetRatio: Float? = 0.03f,
        headToHipVertical: Float = 0.30f,
        midHipY: Float = 0.50f,
        midAnkleY: Float = 0.85f,
        worldKneeAngle: Float? = 170.0f
    ): LivePoseFrameMetrics = LivePoseFrameMetrics(
        landmarks = dummyLandmarks(overallConf),
        headConf = headConf,
        torsoConf = torsoConf,
        lowerConf = lowerConf,
        overallConf = overallConf,
        spineTiltDeg = spineTiltDeg,
        headTiltDeg = headTiltDeg,
        headOffsetRatio = headOffsetRatio,
        headToHipVertical = headToHipVertical,
        midHipY = midHipY,
        midAnkleY = midAnkleY,
        worldKneeAngle = worldKneeAngle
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

        // Build 4 tilted frames so hysteresis commits SLIGHT_CORRECTION
        for (i in 1..4) {
            val out = coach.evaluateFrame(
                metrics = makeMetrics(spineTiltDeg = 14.0f, worldKneeAngle = 145f), // no standing baseline yet
                timestampMs = 1_000L + i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null) lastCue = out.speechCue
        }
        assertEquals("Keep your back straight.", lastCue)

        // Next immediate tilted frame within cooldown must NOT repeat speech
        val suppressed = coach.evaluateFrame(
            metrics = makeMetrics(spineTiltDeg = 14.0f, worldKneeAngle = 145f),
            timestampMs = 3_000L,
            isRecording = true,
            isVoiceMuted = false
        )
        assertNull(suppressed.speechCue)

        // Muted mode never emits speech even after cooldown expires
        val mutedOut = coach.evaluateFrame(
            metrics = makeMetrics(spineTiltDeg = 18.0f, worldKneeAngle = 145f),
            timestampMs = 30_000L,
            isRecording = true,
            isVoiceMuted = true
        )
        assertNull(mutedOut.speechCue)
    }

    @Test
    fun araimandiCorrection_requiresValidatedStandingBaselineFirst() {
        val coach = LiveCoachingEvaluator()

        // Without standing baseline (dancer starts bent at 142 deg), Araimandi is NOT claimed
        var lastBeforeBaseline = coach.evaluateFrame(
            metrics = makeMetrics(worldKneeAngle = 142f, spineTiltDeg = 2f, headTiltDeg = 2f),
            timestampMs = 200L,
            isRecording = true,
            isVoiceMuted = false
        )
        assertFalse(lastBeforeBaseline.araimandiBaselineValidated)
        assertNull(lastBeforeBaseline.speechCue)
        for (i in 2..5) {
            lastBeforeBaseline = coach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 142f, spineTiltDeg = 2f, headTiltDeg = 2f),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            assertFalse(lastBeforeBaseline.araimandiBaselineValidated)
            assertNull(lastBeforeBaseline.speechCue)
        }
        assertEquals(PostureFeedbackStatus.GOOD, lastBeforeBaseline.status)

        // Now provide 4 steady standing frames (172 deg) -> baseline validates
        for (i in 6..10) {
            coach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 172f, midHipY = 0.50f, headToHipVertical = 0.30f),
                timestampMs = i * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
        }

        // Shallow bend (only 2% lowering instead of 15%) triggers Araimandi coaching
        var spokenAraCue: String? = null
        var araOut = coach.evaluateFrame(
            metrics = makeMetrics(worldKneeAngle = 158f, midHipY = 0.506f, headToHipVertical = 0.30f),
            timestampMs = 3_000L,
            isRecording = true,
            isVoiceMuted = false
        )
        if (araOut.speechCue != null) spokenAraCue = araOut.speechCue
        for (k in 1..3) {
            araOut = coach.evaluateFrame(
                metrics = makeMetrics(worldKneeAngle = 158f, midHipY = 0.506f, headToHipVertical = 0.30f),
                timestampMs = 3_000L + k * 200L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (araOut.speechCue != null) spokenAraCue = araOut.speechCue
        }
        assertTrue(araOut.araimandiBaselineValidated)
        assertEquals(PostureFeedbackStatus.SLIGHT_CORRECTION, araOut.status)
        assertEquals("Sit properly in araimandi.", araOut.statusMessage)
        assertEquals("Sit properly in araimandi.", spokenAraCue)
    }

    @Test
    fun uncalibratedCriteria_areNeverSpokenByPoseOnlyCoach() {
        val coach = LiveCoachingEvaluator()
        val forbidden = setOf(
            "Keep your legs closer.",
            "Keep your eyes straight.",
            "Maintain a pleasant expression."
        )
        for (i in 1..15) {
            val out = coach.evaluateFrame(
                metrics = makeMetrics(spineTiltDeg = 20f, headTiltDeg = 20f),
                timestampMs = i * 1000L,
                isRecording = true,
                isVoiceMuted = false
            )
            if (out.speechCue != null) {
                assertFalse(out.speechCue in forbidden)
            }
        }
    }
}
