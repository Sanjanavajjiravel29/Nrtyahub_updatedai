package com.nrityahub.tattaadavu.data

import org.json.JSONArray
import org.json.JSONObject

object JsonParsers {

    fun parseHealth(jsonStr: String): HealthStatus {
        val obj = JSONObject(jsonStr)
        return HealthStatus(
            status = obj.optString("status", "unknown"),
            mediapipeOnly = obj.optBoolean("mediapipe_only", true),
            lesson1ReferenceExists = obj.optBoolean("lesson_1_reference_exists", false),
            poseModelExists = obj.optBoolean("pose_model_exists", false)
        )
    }

    fun parseCurriculum(jsonStr: String): CurriculumResponse {
        val obj = JSONObject(jsonStr)
        val ruleObj = obj.getJSONObject("unlock_rule")
        val unlockRule = UnlockRule(
            minStarsToUnlock = ruleObj.optInt("min_stars_to_unlock", 4),
            unlockStarsRange = parseIntList(ruleObj.optJSONArray("unlock_stars_range")),
            retryStarsRange = parseIntList(ruleObj.optJSONArray("retry_stars_range")),
            uncertainPenalty = ruleObj.optBoolean("uncertain_penalty", false)
        )

        val lessons = parseLessonSummaries(obj.getJSONArray("lessons"))

        val activeObj = obj.getJSONObject("active_lesson")
        val criteriaArr = activeObj.optJSONArray("approved_criteria") ?: JSONArray()
        val approvedCriteria = buildList {
            for (i in 0 until criteriaArr.length()) {
                val c = criteriaArr.getJSONObject(i)
                add(
                    ApprovedCriterion(
                        criterionKey = c.getString("criterion_key"),
                        criterionName = c.getString("criterion_name"),
                        approvedRequirement = c.optString("approved_requirement", ""),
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
            lessonNumber = activeObj.getInt("lesson_number"),
            title = activeObj.getString("title"),
            sollukattu = activeObj.optNullableString("sollukattu"),
            description = activeObj.optNullableString("description"),
            referenceVideoUrl = activeObj.getString("reference_video_url"),
            minStarsToUnlock = activeObj.optInt("min_stars_to_unlock", 4),
            approvedCriteria = approvedCriteria,
            timingRequirements = parseTimingRequirements(activeObj.optJSONArray("timing_requirements"))
        )

        return CurriculumResponse(
            curriculumTitle = obj.optString("curriculum_title", "Tatta Adavu"),
            unlockRule = unlockRule,
            lessons = lessons,
            activeLesson = activeLesson,
            lesson1Progress = parseLessonProgress(obj.getJSONObject("lesson_1_progress")),
            recentAttempts = parseAttempts(obj.optJSONArray("recent_attempts"))
        )
    }

    fun parseEvaluationResponse(jsonStr: String): EvaluationApiResponse {
        val obj = JSONObject(jsonStr)
        val evObj = obj.getJSONObject("evaluation")

        val dtwObj = evObj.optJSONObject("fastdtw_summary")
        val fastDtw = dtwObj?.let {
            FastDtwSummary(
                normalizedDistance = it.optDouble("normalized_distance", 0.0),
                rhythmConsistency = it.optDouble("rhythm_consistency", 0.0),
                transitionDeviationNorm = it.optDouble("transition_deviation_norm", 0.0),
                movementActivityFactor = it.optDouble("movement_activity_factor", 0.0),
                temporalAlignmentScore = it.optDouble("temporal_alignment_score", 0.0),
                disclaimer = it.optString("disclaimer", "")
            )
        }

        val critArr = evObj.optJSONArray("criteria_results") ?: JSONArray()
        val critResults = buildList {
            for (i in 0 until critArr.length()) {
                val c = critArr.getJSONObject(i)
                add(
                    CriterionEvaluationResult(
                        criterionKey = c.getString("criterion_key"),
                        criterionName = c.getString("criterion_name"),
                        approvedRequirement = c.optString("approved_requirement", ""),
                        evaluationState = c.optString("evaluation_state", ""),
                        requiresCalibration = c.optBoolean("requires_calibration", false),
                        calibrationStatus = c.optNullableString("calibration_status"),
                        technicalDisclaimer = c.optNullableString("technical_disclaimer"),
                        meetsCriterion = if (c.isNull("meets_criterion")) null else c.optBoolean("meets_criterion"),
                        scorePct = c.optNullableDouble("score_pct"),
                        observedValue = c.optNullableDouble("observed_value"),
                        metricUnit = c.optNullableString("metric_unit"),
                        confidenceScore = c.optNullableDouble("confidence_score"),
                        feedbackType = c.optString("feedback_type", "UNCERTAIN"),
                        feedbackComment = c.optString("feedback_comment", ""),
                        suggestedNextAction = c.optNullableString("suggested_next_action")
                    )
                )
            }
        }

        val evaluation = EvaluationDetail(
            assessmentStatus = evObj.getString("assessment_status"),
            confidenceStatus = evObj.optString("confidence_status", "UNCERTAIN"),
            detectionConfidence = evObj.optNullableDouble("detection_confidence"),
            starsAwarded = evObj.optNullableInt("stars_awarded"),
            overallScore = evObj.optNullableDouble("overall_score"),
            stepPassed = evObj.optBoolean("step_passed", false),
            nextStepUnlocked = evObj.optBoolean("next_step_unlocked", false),
            retryRequired = evObj.optBoolean("retry_required", true),
            overallFeedback = evObj.optString("overall_feedback", ""),
            encouragingSummary = evObj.optString("encouraging_summary", ""),
            strengths = parseStringList(evObj.optJSONArray("strengths")),
            corrections = parseStringList(evObj.optJSONArray("corrections")),
            nextActions = parseStringList(evObj.optJSONArray("next_actions")),
            criteriaResults = critResults,
            timingRequirements = parseTimingRequirements(evObj.optJSONArray("timing_requirements")),
            fastDtwSummary = fastDtw
        )

        return EvaluationApiResponse(
            attemptId = obj.optInt("attempt_id", 0),
            lessonNumber = obj.optInt("lesson_number", 1),
            snapshotUrl = obj.optNullableString("snapshot_url"),
            evaluation = evaluation,
            progress = parseLessonProgress(obj.getJSONObject("progress")),
            lessons = parseLessonSummaries(obj.getJSONArray("lessons")),
            recentAttempts = parseAttempts(obj.optJSONArray("recent_attempts"))
        )
    }

    private fun parseLessonSummaries(arr: JSONArray): List<LessonSummary> = buildList {
        for (i in 0 until arr.length()) {
            val l = arr.getJSONObject(i)
            add(
                LessonSummary(
                    lessonNumber = l.getInt("lesson_number"),
                    slug = l.getString("slug"),
                    title = l.getString("title"),
                    sollukattu = l.optNullableString("sollukattu"),
                    description = l.optNullableString("description"),
                    referenceVideoFilename = l.optNullableString("reference_video_filename"),
                    referenceVideoUrl = l.optNullableString("reference_video_url"),
                    referenceAvailableOnDisk = l.optBoolean("reference_available_on_disk", false),
                    status = l.getString("status"),
                    isActive = l.optBoolean("is_active", false),
                    isUnlocked = l.optBoolean("is_unlocked", false),
                    unlockState = l.optString("unlock_state", if (l.optBoolean("is_unlocked", false)) "ACTIVE" else "LOCKED"),
                    lesson1PrerequisiteMet = l.optBoolean("lesson1_prerequisite_met", false),
                    unlockNote = l.optString("unlock_note", ""),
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
        lastStatus = obj.optString("last_status", "NOT_STARTED"),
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
                        assessmentStatus = a.getString("assessment_status"),
                        confidenceStatus = a.optString("confidence_status", "UNCERTAIN"),
                        detectionConfidence = a.optNullableDouble("detection_confidence"),
                        starsAwarded = a.optNullableInt("stars_awarded"),
                        overallScore = a.optNullableDouble("overall_score"),
                        stepPassed = a.optBoolean("step_passed", false),
                        snapshotUrl = a.optNullableString("snapshot_url"),
                        createdAt = a.optString("created_at", "")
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
                        key = t.getString("key"),
                        title = t.getString("title"),
                        requirement = t.getString("requirement"),
                        status = t.optString("status", ""),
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
                add(arr.getString(i))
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

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)

    private fun JSONObject.optNullableDouble(key: String): Double? =
        if (!has(key) || isNull(key)) null else optDouble(key)
}
