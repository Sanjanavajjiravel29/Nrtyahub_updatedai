package com.nrityahub.tattaadavu.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object JsonParsers {

    fun parseHealth(jsonStr: String): HealthStatus {
        val obj = parseRootObject(jsonStr, "/api/health")
        return HealthStatus(
            status = obj.optCleanString("status", "unknown"),
            mediapipeOnly = obj.optBoolean("mediapipe_only", true),
            lesson1ReferenceExists = obj.optBoolean("lesson_1_reference_exists", false),
            poseModelExists = obj.optBoolean("pose_model_exists", false)
        )
    }

    fun parseCurriculum(jsonStr: String): CurriculumResponse {
        val obj = parseRootObject(jsonStr, "/api/curriculum")

        val ruleObj = obj.optJSONObject("unlock_rule")
            ?: throw JSONException("Missing 'unlock_rule' object in /api/curriculum response")
        val unlockRule = UnlockRule(
            minStarsToUnlock = ruleObj.optInt("min_stars_to_unlock", 4),
            unlockStarsRange = parseIntList(ruleObj.optJSONArray("unlock_stars_range")),
            retryStarsRange = parseIntList(ruleObj.optJSONArray("retry_stars_range")),
            uncertainPenalty = ruleObj.optBoolean("uncertain_penalty", false)
        )

        val lessonsArr = obj.optJSONArray("lessons")
            ?: throw JSONException("Missing 'lessons' array in /api/curriculum response")
        val lessons = parseLessonSummaries(lessonsArr)

        val activeObj = obj.optJSONObject("active_lesson")
            ?: throw JSONException("Missing 'active_lesson' object in /api/curriculum response")
        val criteriaArr = activeObj.optJSONArray("approved_criteria") ?: JSONArray()
        val approvedCriteria = buildList {
            for (i in 0 until criteriaArr.length()) {
                val c = criteriaArr.getJSONObject(i)
                add(
                    ApprovedCriterion(
                        criterionKey = c.optCleanString("criterion_key", "criterion_$i"),
                        criterionName = c.optCleanString("criterion_name", "Criterion ${i + 1}"),
                        approvedRequirement = c.optCleanString("approved_requirement", ""),
                        enabledForScoring = c.optBoolean("enabled_for_scoring", false),
                        requiresCalibration = c.optBoolean("requires_calibration", false),
                        calibrationStatus = c.optNullableString("calibration_status"),
                        technicalDisclaimer = c.optNullableString("technical_disclaimer"),
                        uncertainFeedback = c.optNullableString("uncertain_feedback")
                    )
                )
            }
        }

        val activeLesson = ActiveLesson(
            lessonNumber = activeObj.optInt("lesson_number", 1),
            title = activeObj.optCleanString("title", "Lesson 1: Tatta Adavu — Step 1"),
            sollukattu = activeObj.optNullableString("sollukattu"),
            description = activeObj.optNullableString("description"),
            referenceVideoUrl = activeObj.optCleanString("reference_video_url", "/reference_videos/Tatta_Adavu_1.mp4"),
            minStarsToUnlock = activeObj.optInt("min_stars_to_unlock", 4),
            approvedCriteria = approvedCriteria,
            timingRequirements = parseTimingRequirements(activeObj.optJSONArray("timing_requirements"))
        )

        val progressObj = obj.optJSONObject("lesson_1_progress")
            ?: throw JSONException("Missing 'lesson_1_progress' object in /api/curriculum response")

        return CurriculumResponse(
            curriculumTitle = obj.optCleanString("curriculum_title", "Tatta Adavu"),
            unlockRule = unlockRule,
            lessons = lessons,
            activeLesson = activeLesson,
            lesson1Progress = parseLessonProgress(progressObj),
            recentAttempts = parseAttempts(obj.optJSONArray("recent_attempts"))
        )
    }

    fun parseEvaluationResponse(jsonStr: String): EvaluationApiResponse {
        val obj = parseRootObject(jsonStr, "/api/evaluate")
        val evObj = obj.optJSONObject("evaluation")
            ?: throw JSONException("Missing 'evaluation' object in /api/evaluate response")

        val dtwObj = evObj.optJSONObject("fastdtw_summary")
        val fastDtw = dtwObj?.let {
            FastDtwSummary(
                normalizedDistance = it.optDouble("normalized_distance", 0.0),
                rhythmConsistency = it.optDouble("rhythm_consistency", 0.0),
                transitionDeviationNorm = it.optDouble("transition_deviation_norm", 0.0),
                movementActivityFactor = it.optDouble("movement_activity_factor", 0.0),
                temporalAlignmentScore = it.optDouble("temporal_alignment_score", 0.0),
                disclaimer = it.optCleanString("disclaimer", "")
            )
        }

        val critArr = evObj.optJSONArray("criteria_results") ?: JSONArray()
        val critResults = buildList {
            for (i in 0 until critArr.length()) {
                val c = critArr.getJSONObject(i)
                add(
                    CriterionEvaluationResult(
                        criterionKey = c.optCleanString("criterion_key", "criterion_$i"),
                        criterionName = c.optCleanString("criterion_name", "Criterion ${i + 1}"),
                        approvedRequirement = c.optCleanString("approved_requirement", ""),
                        evaluationState = c.optCleanString("evaluation_state", ""),
                        requiresCalibration = c.optBoolean("requires_calibration", false),
                        calibrationStatus = c.optNullableString("calibration_status"),
                        technicalDisclaimer = c.optNullableString("technical_disclaimer"),
                        meetsCriterion = if (c.isNull("meets_criterion")) null else c.optBoolean("meets_criterion"),
                        scorePct = c.optNullableDouble("score_pct"),
                        observedValue = c.optNullableDouble("observed_value"),
                        metricUnit = c.optNullableString("metric_unit"),
                        confidenceScore = c.optNullableDouble("confidence_score"),
                        feedbackType = c.optCleanString("feedback_type", "UNCERTAIN"),
                        feedbackComment = c.optCleanString("feedback_comment", ""),
                        suggestedNextAction = c.optNullableString("suggested_next_action")
                    )
                )
            }
        }

        val evaluation = EvaluationDetail(
            assessmentStatus = evObj.optCleanString("assessment_status", "UNCERTAIN"),
            confidenceStatus = evObj.optCleanString("confidence_status", "UNCERTAIN"),
            detectionConfidence = evObj.optNullableDouble("detection_confidence"),
            starsAwarded = evObj.optNullableInt("stars_awarded"),
            overallScore = evObj.optNullableDouble("overall_score"),
            stepPassed = evObj.optBoolean("step_passed", false),
            nextStepUnlocked = evObj.optBoolean("next_step_unlocked", false),
            retryRequired = evObj.optBoolean("retry_required", true),
            overallFeedback = evObj.optCleanString("overall_feedback", ""),
            encouragingSummary = evObj.optCleanString("encouraging_summary", ""),
            strengths = parseStringList(evObj.optJSONArray("strengths")),
            corrections = parseStringList(evObj.optJSONArray("corrections")),
            nextActions = parseStringList(evObj.optJSONArray("next_actions")),
            criteriaResults = critResults,
            timingRequirements = parseTimingRequirements(evObj.optJSONArray("timing_requirements")),
            fastDtwSummary = fastDtw
        )

        val progressObj = obj.optJSONObject("progress")
            ?: throw JSONException("Missing 'progress' object in /api/evaluate response")
        val lessonsArr = obj.optJSONArray("lessons")
            ?: throw JSONException("Missing 'lessons' array in /api/evaluate response")

        return EvaluationApiResponse(
            attemptId = obj.optInt("attempt_id", 0),
            lessonNumber = obj.optInt("lesson_number", 1),
            snapshotUrl = obj.optNullableString("snapshot_url"),
            evaluation = evaluation,
            progress = parseLessonProgress(progressObj),
            lessons = parseLessonSummaries(lessonsArr),
            recentAttempts = parseAttempts(obj.optJSONArray("recent_attempts"))
        )
    }

    private fun parseRootObject(jsonStr: String, endpoint: String): JSONObject {
        val trimmed = jsonStr.trim()
        if (trimmed.isEmpty()) {
            throw JSONException("Empty response body from $endpoint")
        }
        return try {
            JSONObject(trimmed)
        } catch (e: JSONException) {
            throw JSONException("Invalid JSON object from $endpoint: ${e.message}")
        }
    }

    private fun parseLessonSummaries(arr: JSONArray): List<LessonSummary> = buildList {
        for (i in 0 until arr.length()) {
            val l = arr.getJSONObject(i)
            val isUnlocked = l.optBoolean("is_unlocked", false)
            add(
                LessonSummary(
                    lessonNumber = l.getInt("lesson_number"),
                    slug = l.optCleanString("slug", "lesson-${i + 1}"),
                    title = l.optCleanString("title", "Lesson ${i + 1}"),
                    sollukattu = l.optNullableString("sollukattu"),
                    description = l.optNullableString("description"),
                    referenceVideoFilename = l.optNullableString("reference_video_filename"),
                    referenceVideoUrl = l.optNullableString("reference_video_url"),
                    referenceAvailableOnDisk = l.optBoolean("reference_available_on_disk", false),
                    status = l.optCleanString("status", if (isUnlocked) "ACTIVE" else "LOCKED_AWAITING_CRITERIA"),
                    isActive = l.optBoolean("is_active", false),
                    isUnlocked = isUnlocked,
                    unlockState = l.optCleanString("unlock_state", if (isUnlocked) "ACTIVE" else "LOCKED"),
                    lesson1PrerequisiteMet = l.optBoolean("lesson1_prerequisite_met", false),
                    unlockNote = l.optCleanString("unlock_note", ""),
                    minStarsToUnlock = l.optInt("min_stars_to_unlock", 4),
                    bestStars = l.optInt("best_stars", 0),
                    approvedCriteriaCount = l.optInt("approved_criteria_count", 0),
                    scorableCriteriaCount = l.optInt("scorable_criteria_count", 0),
                    unmeasuredCriteriaCount = l.optInt("unmeasured_criteria_count", 0),
                    timingRequirements = parseTimingRequirements(l.optJSONArray("timing_requirements"))
                )
            )
        }
    }

    private fun parseLessonProgress(obj: JSONObject): LessonProgress = LessonProgress(
        lessonNumber = obj.optInt("lesson_number", 1),
        bestStars = obj.optInt("best_stars", 0),
        latestStars = obj.optNullableInt("latest_stars"),
        attemptsCount = obj.optInt("attempts_count", 0),
        unlockedNextStep = obj.optBoolean("unlocked_next_step", false),
        lastStatus = obj.optCleanString("last_status", "NOT_STARTED"),
        updatedAt = obj.optNullableString("updated_at")
    )

    private fun parseAttempts(arr: JSONArray?): List<AttemptSummary> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val a = arr.getJSONObject(i)
                add(
                    AttemptSummary(
                        id = a.getInt("id"),
                        lessonNumber = a.optInt("lesson_number", 1),
                        assessmentStatus = a.optCleanString("assessment_status", "UNCERTAIN"),
                        confidenceStatus = a.optCleanString("confidence_status", "UNCERTAIN"),
                        detectionConfidence = a.optNullableDouble("detection_confidence"),
                        starsAwarded = a.optNullableInt("stars_awarded"),
                        overallScore = a.optNullableDouble("overall_score"),
                        stepPassed = a.optBoolean("step_passed", false),
                        snapshotUrl = a.optNullableString("snapshot_url"),
                        createdAt = a.optCleanString("created_at", "")
                    )
                )
            }
        }
    }

    private fun parseTimingRequirements(arr: JSONArray?): List<TimingRequirement> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val t = arr.getJSONObject(i)
                add(
                    TimingRequirement(
                        key = t.optCleanString("key", "timing_$i"),
                        title = t.optCleanString("title", "Timing Requirement"),
                        requirement = t.optCleanString("requirement", ""),
                        status = t.optCleanString("status", ""),
                        note = t.optNullableString("note")
                    )
                )
            }
        }
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                if (!arr.isNull(i)) {
                    add(arr.optString(i, ""))
                }
            }
        }
    }

    private fun parseIntList(arr: JSONArray?): List<Int> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                add(arr.getInt(i))
            }
        }
    }

    private fun JSONObject.optCleanString(key: String, fallback: String): String =
        if (!has(key) || isNull(key)) fallback else optString(key, fallback)

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)

    private fun JSONObject.optNullableDouble(key: String): Double? =
        if (!has(key) || isNull(key)) null else optDouble(key)
}
