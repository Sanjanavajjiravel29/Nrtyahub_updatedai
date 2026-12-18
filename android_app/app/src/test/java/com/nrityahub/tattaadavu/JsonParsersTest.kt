package com.nrityahub.tattaadavu

import com.nrityahub.tattaadavu.audio.ReferenceAudioUiState
import com.nrityahub.tattaadavu.data.BackendHttpException
import com.nrityahub.tattaadavu.data.BackendParseException
import com.nrityahub.tattaadavu.data.CriterionEvaluationResult
import com.nrityahub.tattaadavu.data.EvaluationDetail
import com.nrityahub.tattaadavu.data.IsolatedBackendClient
import com.nrityahub.tattaadavu.data.JsonParsers
import com.nrityahub.tattaadavu.data.StudentFeedbackMapper
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException

class JsonParsersTest {

    @Test
    fun parseCurriculum_preservesLesson1ActiveAndLessons2To5Locked() {
        val sampleJson = """
            {
              "curriculum_title": "Tatta Adavu",
              "unlock_rule": {
                "min_stars_to_unlock": 4,
                "unlock_stars_range": [4, 5],
                "retry_stars_range": [0, 3],
                "uncertain_penalty": false
              },
              "lessons": [
                {
                  "lesson_number": 1,
                  "slug": "tatta-adavu-1",
                  "title": "Lesson 1: Tatta Adavu — Step 1",
                  "sollukattu": "Tai Ya Tai Hi",
                  "description": "Step 1",
                  "reference_video_filename": "Tatta_Adavu_1.mp4",
                  "reference_video_url": "/reference_videos/Tatta_Adavu_1.mp4",
                  "reference_available_on_disk": true,
                  "status": "ACTIVE",
                  "is_active": true,
                  "is_unlocked": true,
                  "lesson1_prerequisite_met": true,
                  "unlock_note": "Open",
                  "min_stars_to_unlock": 4,
                  "best_stars": 4,
                  "approved_criteria_count": 7,
                  "scorable_criteria_count": 4,
                  "unmeasured_criteria_count": 3,
                  "timing_requirements": []
                },
                {
                  "lesson_number": 2,
                  "slug": "tatta-adavu-2",
                  "title": "Lesson 2: Tatta Adavu — Step 2",
                  "sollukattu": null,
                  "description": "Locked",
                  "reference_video_filename": "Tatta_Adavu_2.mp4",
                  "reference_video_url": null,
                  "reference_available_on_disk": true,
                  "status": "LOCKED_AWAITING_CRITERIA",
                  "is_active": false,
                  "is_unlocked": false,
                  "unlock_state": "PREREQUISITE_MET_AWAITING_CRITERIA",
                  "lesson1_prerequisite_met": true,
                  "unlock_note": "Lesson 1 passed! Awaiting criteria.",
                  "min_stars_to_unlock": 4,
                  "best_stars": 0,
                  "approved_criteria_count": 0,
                  "scorable_criteria_count": 0,
                  "unmeasured_criteria_count": 0,
                  "timing_requirements": []
                }
              ],
              "active_lesson": {
                "lesson_number": 1,
                "title": "Lesson 1: Tatta Adavu — Step 1",
                "sollukattu": "Tai Ya Tai Hi",
                "description": "Step 1",
                "reference_video_url": "/reference_videos/Tatta_Adavu_1.mp4",
                "min_stars_to_unlock": 4,
                "approved_criteria": [
                  {
                    "criterion_key": "leg_turnout",
                    "criterion_name": "1. Leg Turnout (180°)",
                    "approved_requirement": "180 degrees",
                    "enabled_for_scoring": false,
                    "requires_calibration": true,
                    "calibration_status": "UNRELIABLE_SINGLE_CAMERA_2D",
                    "uncertain_feedback": "Not penalized"
                  }
                ],
                "timing_requirements": []
              },
              "lesson_1_progress": {
                "lesson_number": 1,
                "best_stars": 4,
                "latest_stars": 4,
                "attempts_count": 2,
                "unlocked_next_step": true,
                "last_status": "UNLOCKED_NEXT"
              },
              "recent_attempts": []
            }
        """.trimIndent()

        val parsed = JsonParsers.parseCurriculum(sampleJson)
        assertEquals(4, parsed.lesson1Progress.bestStars)
        assertTrue(parsed.lesson1Progress.unlockedNextStep)
        assertTrue(parsed.lessons[0].isUnlocked)
        assertFalse(parsed.lessons[1].isUnlocked)
        assertTrue(parsed.lessons[1].lesson1PrerequisiteMet)
        assertEquals("/reference_videos/Tatta_Adavu_1.mp4", parsed.activeLesson.referenceVideoUrl)
    }

    @Test
    fun parseEvaluation_handlesUncertainAndRetryWithoutPenalty() {
        val uncertainJson = """
            {
              "attempt_id": 5,
              "lesson_number": 1,
              "snapshot_url": null,
              "evaluation": {
                "assessment_status": "UNCERTAIN",
                "confidence_status": "UNCERTAIN",
                "detection_confidence": 0.31,
                "stars_awarded": null,
                "overall_score": null,
                "step_passed": false,
                "next_step_unlocked": false,
                "retry_required": true,
                "overall_feedback": "Not scored",
                "encouraging_summary": "Step back and retry.",
                "strengths": [],
                "corrections": [],
                "next_actions": ["Improve lighting"],
                "criteria_results": [
                  {
                    "criterion_key": "spine",
                    "criterion_name": "6. Spine",
                    "approved_requirement": "Straight",
                    "evaluation_state": "UNCERTAIN",
                    "requires_calibration": true,
                    "calibration_status": "CONFIGURABLE",
                    "meets_criterion": null,
                    "score_pct": null,
                    "observed_value": null,
                    "feedback_type": "UNCERTAIN",
                    "feedback_comment": "No penalty"
                  }
                ],
                "timing_requirements": [],
                "fastdtw_summary": null
              },
              "progress": {
                "lesson_number": 1,
                "best_stars": 5,
                "latest_stars": 5,
                "attempts_count": 3,
                "unlocked_next_step": true,
                "last_status": "UNCERTAIN"
              },
              "lessons": [],
              "recent_attempts": []
            }
        """.trimIndent()

        val parsed = JsonParsers.parseEvaluationResponse(uncertainJson)
        assertEquals("UNCERTAIN", parsed.evaluation.assessmentStatus)
        assertNull(parsed.evaluation.starsAwarded)
        assertEquals(5, parsed.progress.bestStars)
        assertTrue(parsed.progress.unlockedNextStep)
    }

    @Test
    fun urlResolver_formatsAdbReverseUrlsCorrectly() {
        assertEquals(
            "http://127.0.0.1:8010/reference_videos/Tatta_Adavu_1.mp4",
            IsolatedBackendClient.resolveUrl("http://127.0.0.1:8010/", "/reference_videos/Tatta_Adavu_1.mp4")
        )
        assertEquals(
            "http://127.0.0.1:8010",
            IsolatedBackendClient.normalizeBaseUrl("   ")
        )
    }

    @Test
    fun feedbackMapper_producesStudentFriendlyMessagesWithoutTechnicalJargon() {
        val sampleEval = EvaluationDetail(
            assessmentStatus = "EVALUATED",
            confidenceStatus = "HIGH",
            detectionConfidence = 0.92,
            starsAwarded = 3,
            overallScore = 65.0,
            stepPassed = false,
            nextStepUnlocked = false,
            retryRequired = true,
            overallFeedback = "Retry",
            encouragingSummary = "Good effort",
            strengths = emptyList(),
            corrections = emptyList(),
            nextActions = emptyList(),
            criteriaResults = listOf(
                CriterionEvaluationResult(
                    criterionKey = "spine",
                    criterionName = "6. Spine",
                    approvedRequirement = "Straight",
                    evaluationState = "MEASURED_CONFIGURABLE_THRESHOLD",
                    requiresCalibration = true,
                    calibrationStatus = "CONFIGURABLE",
                    technicalDisclaimer = null,
                    meetsCriterion = false,
                    scorePct = 50.0,
                    observedValue = 16.0,
                    metricUnit = "deg",
                    confidenceScore = 0.9,
                    feedbackType = "CORRECTIVE",
                    feedbackComment = "Technical comment 16 deg",
                    suggestedNextAction = null
                ),
                CriterionEvaluationResult(
                    criterionKey = "araimandi_depth",
                    criterionName = "2. Araimandi",
                    approvedRequirement = "15%",
                    evaluationState = "VALIDATED_MEASURED",
                    requiresCalibration = false,
                    calibrationStatus = null,
                    technicalDisclaimer = null,
                    meetsCriterion = true,
                    scorePct = 95.0,
                    observedValue = 15.0,
                    metricUnit = "%",
                    confidenceScore = 0.9,
                    feedbackType = "POSITIVE",
                    feedbackComment = "Technical 15% head-to-hip",
                    suggestedNextAction = null
                )
            ),
            timingRequirements = emptyList(),
            fastDtwSummary = null
        )

        val friendly = StudentFeedbackMapper.toFriendlyResult(sampleEval)
        assertEquals("Let's practise once more!", friendly.headline)
        assertEquals("Focus on the tips below and try again—your earned stars are safe.", friendly.outcomeMessage)
        assertTrue(friendly.corrections.contains("Your posture is improving. Keep your spine straight."))
        assertTrue(friendly.strengths.contains("Your araimandi stance was well balanced."))
        assertFalse(friendly.corrections.joinToString().contains("deg"))

        val passedEval = sampleEval.copy(starsAwarded = 5, stepPassed = true, nextStepUnlocked = true, retryRequired = false)
        val friendlyPass = StudentFeedbackMapper.toFriendlyResult(passedEval)
        assertEquals("Beautifully done!", friendlyPass.headline)
        assertEquals("Excellent! Your next lesson is unlocked.", friendlyPass.outcomeMessage)
    }

    @Test
    fun referenceAudioState_clampsVolumeAndReusesReferenceVideoUrl() {
        val state = ReferenceAudioUiState()
        assertTrue(state.enabled)
        assertEquals(0.85f, state.volume, 0.001f)
        assertEquals(1.0f, state.withClampedVolume(1.5f).volume, 0.001f)
        assertEquals(0.0f, state.withClampedVolume(-0.4f).volume, 0.001f)
        assertEquals(
            "http://127.0.0.1:8010/reference_videos/Tatta_Adavu_1.mp4",
            IsolatedBackendClient.resolveUrl("http://127.0.0.1:8010", "/reference_videos/Tatta_Adavu_1.mp4")
        )
    }

    @Test
    fun cloudConfig_resolvesHttpsUrlsAndBuildsStudentAuthHeaders() {
        val httpsBase = IsolatedBackendClient.normalizeBaseUrl("https://nrityahub-ai.onrender.com/")
        assertEquals("https://nrityahub-ai.onrender.com", httpsBase)
        assertTrue(IsolatedBackendClient.isHttpsUrl(httpsBase))
        assertFalse(IsolatedBackendClient.isHttpsUrl("http://127.0.0.1:8010"))
        assertEquals(
            "https://nrityahub-ai.onrender.com/reference_videos/Tatta_Adavu_1.mp4",
            IsolatedBackendClient.resolveUrl(httpsBase, "/reference_videos/Tatta_Adavu_1.mp4")
        )

        val headersWithToken = IsolatedBackendClient.defaultHeaders(
            studentId = "student-abc-123",
            appToken = "secret-token-xyz"
        )
        assertEquals("student-abc-123", headersWithToken["X-Student-Id"])
        assertEquals("secret-token-xyz", headersWithToken["X-App-Token"])

        val headersNoToken = IsolatedBackendClient.defaultHeaders(
            studentId = "student-abc-123",
            appToken = ""
        )
        assertEquals("student-abc-123", headersNoToken["X-Student-Id"])
        assertFalse(headersNoToken.containsKey("X-App-Token"))
    }

    @Test
    fun parseCurriculum_handlesActualBackendPayloadWithNullFieldsAndExtraMetadata() {
        val backendPayload = """
            {
              "curriculum_title": "Tatta Adavu — Teacher-Approved MediaPipe + FastDTW Practice",
              "unlock_rule": {
                "min_stars_to_unlock": 4,
                "unlock_stars_range": [4, 5],
                "retry_stars_range": [0, 3],
                "uncertain_penalty": false,
                "star_thresholds_pct": {"5": 88.0, "4": 74.0},
                "thresholds_note": "Configurable until teacher-validated."
              },
              "lessons": [
                {
                  "lesson_number": 1,
                  "slug": "tatta-adavu-1",
                  "title": "Lesson 1: Tatta Adavu — Step 1",
                  "sollukattu": "Tai Ya Tai Hi (Thalam & Sollukattu)",
                  "description": "Step 1",
                  "reference_video_filename": "Tatta_Adavu_1.mp4",
                  "reference_video_url": "/reference_videos/Tatta_Adavu_1.mp4",
                  "reference_available_on_disk": true,
                  "status": "ACTIVE",
                  "is_active": true,
                  "is_unlocked": true,
                  "unlock_state": "ACTIVE",
                  "lesson1_prerequisite_met": true,
                  "unlock_note": "Completed with 4+ stars.",
                  "min_stars_to_unlock": 4,
                  "best_stars": 5,
                  "approved_criteria_count": 7,
                  "scorable_criteria_count": 4,
                  "unmeasured_criteria_count": 3,
                  "timing_requirements": [
                    {
                      "key": "thalam_sollukattu_sync",
                      "title": "Thalam & Sollukattu Synchronization",
                      "requirement": "Sync with Thalam",
                      "status": "REQUIRES_VALIDATED_TIMING_INPUT",
                      "note": null
                    }
                  ]
                },
                {
                  "lesson_number": 3,
                  "slug": "tatta-adavu-3",
                  "title": "Lesson 3: Tatta Adavu — Step 3",
                  "sollukattu": null,
                  "description": null,
                  "reference_video_filename": "Tatta_Adavu_3.mp4",
                  "reference_video_url": null,
                  "reference_available_on_disk": true,
                  "status": "LOCKED_AWAITING_CRITERIA",
                  "is_active": false,
                  "is_unlocked": false,
                  "unlock_state": "LOCKED",
                  "lesson1_prerequisite_met": false,
                  "unlock_note": "Locked",
                  "min_stars_to_unlock": 4,
                  "best_stars": 0,
                  "approved_criteria_count": 0,
                  "scorable_criteria_count": 0,
                  "unmeasured_criteria_count": 0,
                  "timing_requirements": [
                    {
                      "key": "step3_continuous_alternation",
                      "title": "Step 3 Timing",
                      "requirement": "Continuous movement",
                      "status": "LOCKED_UNTIL_STEP3_CRITERIA_SUPPLIED"
                    }
                  ]
                }
              ],
              "active_lesson": {
                "lesson_number": 1,
                "title": "Lesson 1: Tatta Adavu — Step 1",
                "sollukattu": "Tai Ya Tai Hi (Thalam & Sollukattu)",
                "description": "Step 1",
                "reference_video_url": "/reference_videos/Tatta_Adavu_1.mp4",
                "min_stars_to_unlock": 4,
                "approved_criteria": [
                  {
                    "criterion_key": "head_position",
                    "criterion_name": "7. Head Position",
                    "approved_requirement": "Head straight",
                    "enabled_for_scoring": true,
                    "requires_calibration": true,
                    "calibration_status": "CONFIGURABLE_UNTIL_VALIDATED",
                    "weight": null,
                    "uncertain_feedback": "Not penalized"
                  }
                ],
                "timing_requirements": []
              },
              "lesson_1_progress": {
                "lesson_number": 1,
                "best_stars": 5,
                "latest_stars": null,
                "attempts_count": 2,
                "unlocked_next_step": true,
                "last_status": "UNCERTAIN",
                "updated_at": null
              },
              "recent_attempts": [
                {
                  "id": 2,
                  "lesson_number": 1,
                  "assessment_status": "UNCERTAIN",
                  "confidence_status": "UNCERTAIN",
                  "detection_confidence": 0.0,
                  "stars_awarded": null,
                  "overall_score": null,
                  "step_passed": false,
                  "snapshot_url": null,
                  "created_at": "2026-12-17T08:14:28+00:00"
                }
              ]
            }
        """.trimIndent()

        val parsed = JsonParsers.parseCurriculum(backendPayload)
        assertEquals(2, parsed.lessons.size)
        assertNull(parsed.lessons[0].timingRequirements[0].note)
        assertNull(parsed.lessons[1].sollukattu)
        assertNull(parsed.lessons[1].description)
        assertEquals(5, parsed.lesson1Progress.bestStars)
        assertNull(parsed.lesson1Progress.latestStars)
        assertEquals(1, parsed.recentAttempts.size)
        assertNull(parsed.recentAttempts[0].starsAwarded)
        assertNull(parsed.recentAttempts[0].snapshotUrl)
    }

    @Test
    fun errorFormatting_surfacesActualHttpParseAndConnectionCauses() {
        val httpMsg = IsolatedBackendClient.formatUserErrorMessage(
            action = "Unable to load lessons",
            baseUrl = "https://example.onrender.com",
            error = BackendHttpException(401, "/api/curriculum", "Unauthorized client request.")
        )
        assertTrue(httpMsg.contains("401"))
        assertTrue(httpMsg.contains("Unauthorized client request."))

        val parseMsg = IsolatedBackendClient.formatUserErrorMessage(
            action = "Unable to load lessons",
            baseUrl = "http://127.0.0.1:8010",
            error = BackendParseException("/api/curriculum", JSONException("Missing 'lessons' array"))
        )
        assertTrue(parseMsg.contains("Missing 'lessons' array"))

        val connMsg = IsolatedBackendClient.formatUserErrorMessage(
            action = "Unable to load lessons",
            baseUrl = "http://127.0.0.1:8010",
            error = ConnectException("Failed to connect to /127.0.0.1:8010")
        )
        assertTrue(connMsg.contains("ConnectException"))
        assertTrue(connMsg.contains("adb reverse tcp:8010 tcp:8010"))
    }
}
