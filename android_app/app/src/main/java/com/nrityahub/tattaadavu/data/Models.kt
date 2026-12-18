package com.nrityahub.tattaadavu.data

data class HealthStatus(
    val status: String,
    val mediapipeOnly: Boolean,
    val lesson1ReferenceExists: Boolean,
    val poseModelExists: Boolean
)

data class UnlockRule(
    val minStarsToUnlock: Int,
    val unlockStarsRange: List<Int>,
    val retryStarsRange: List<Int>,
    val uncertainPenalty: Boolean
)

data class TimingRequirement(
    val key: String,
    val title: String,
    val requirement: String,
    val status: String,
    val note: String? = null
)

data class ApprovedCriterion(
    val criterionKey: String,
    val criterionName: String,
    val approvedRequirement: String,
    val enabledForScoring: Boolean,
    val requiresCalibration: Boolean,
    val calibrationStatus: String?,
    val technicalDisclaimer: String? = null,
    val uncertainFeedback: String? = null
)

data class LessonSummary(
    val lessonNumber: Int,
    val slug: String,
    val title: String,
    val sollukattu: String?,
    val description: String?,
    val referenceVideoFilename: String?,
    val referenceVideoUrl: String?,
    val referenceAvailableOnDisk: Boolean,
    val status: String,
    val isActive: Boolean,
    val isUnlocked: Boolean,
    val unlockState: String,
    val lesson1PrerequisiteMet: Boolean,
    val unlockNote: String,
    val minStarsToUnlock: Int,
    val bestStars: Int,
    val approvedCriteriaCount: Int,
    val scorableCriteriaCount: Int,
    val unmeasuredCriteriaCount: Int,
    val timingRequirements: List<TimingRequirement>
)

data class ActiveLesson(
    val lessonNumber: Int,
    val title: String,
    val sollukattu: String?,
    val description: String?,
    val referenceVideoUrl: String,
    val minStarsToUnlock: Int,
    val approvedCriteria: List<ApprovedCriterion>,
    val timingRequirements: List<TimingRequirement>
)

data class LessonProgress(
    val lessonNumber: Int,
    val bestStars: Int,
    val latestStars: Int?,
    val attemptsCount: Int,
    val unlockedNextStep: Boolean,
    val lastStatus: String,
    val updatedAt: String? = null
)

data class AttemptSummary(
    val id: Int,
    val lessonNumber: Int,
    val assessmentStatus: String,
    val confidenceStatus: String,
    val detectionConfidence: Double?,
    val starsAwarded: Int?,
    val overallScore: Double?,
    val stepPassed: Boolean,
    val snapshotUrl: String?,
    val createdAt: String
)

data class CurriculumResponse(
    val curriculumTitle: String,
    val unlockRule: UnlockRule,
    val lessons: List<LessonSummary>,
    val activeLesson: ActiveLesson,
    val lesson1Progress: LessonProgress,
    val recentAttempts: List<AttemptSummary>
)

data class FastDtwSummary(
    val normalizedDistance: Double,
    val rhythmConsistency: Double,
    val transitionDeviationNorm: Double,
    val movementActivityFactor: Double,
    val temporalAlignmentScore: Double,
    val disclaimer: String
)

data class CriterionEvaluationResult(
    val criterionKey: String,
    val criterionName: String,
    val approvedRequirement: String,
    val evaluationState: String,
    val requiresCalibration: Boolean,
    val calibrationStatus: String?,
    val technicalDisclaimer: String?,
    val meetsCriterion: Boolean?,
    val scorePct: Double?,
    val observedValue: Double?,
    val metricUnit: String?,
    val confidenceScore: Double?,
    val feedbackType: String,
    val feedbackComment: String,
    val suggestedNextAction: String?
)

data class EvaluationDetail(
    val assessmentStatus: String,
    val confidenceStatus: String,
    val detectionConfidence: Double?,
    val starsAwarded: Int?,
    val overallScore: Double?,
    val stepPassed: Boolean,
    val nextStepUnlocked: Boolean,
    val retryRequired: Boolean,
    val overallFeedback: String,
    val encouragingSummary: String,
    val strengths: List<String>,
    val corrections: List<String>,
    val nextActions: List<String>,
    val criteriaResults: List<CriterionEvaluationResult>,
    val timingRequirements: List<TimingRequirement>,
    val fastDtwSummary: FastDtwSummary?
)

data class EvaluationApiResponse(
    val attemptId: Int,
    val lessonNumber: Int,
    val snapshotUrl: String?,
    val evaluation: EvaluationDetail,
    val progress: LessonProgress,
    val lessons: List<LessonSummary>,
    val recentAttempts: List<AttemptSummary>
)
