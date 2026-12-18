package com.nrityahub.tattaadavu.data

data class FriendlyResultContent(
    val headline: String,
    val subtext: String,
    val outcomeMessage: String,
    val strengths: List<String>,
    val corrections: List<String>
)

object StudentFeedbackMapper {

    fun toFriendlyResult(evaluation: EvaluationDetail): FriendlyResultContent {
        val isUncertain = evaluation.assessmentStatus == "UNCERTAIN"

        val positives = mutableListOf<String>()
        val corrections = mutableListOf<String>()

        for (crit in evaluation.criteriaResults) {
            when (crit.feedbackType) {
                "POSITIVE" -> positives += positiveMessageFor(crit.criterionKey)
                "CORRECTIVE" -> corrections += correctionMessageFor(crit.criterionKey)
            }
        }

        if (isUncertain) {
            corrections += "Step back slightly so your full posture is visible in steady lighting."
            return FriendlyResultContent(
                headline = "Let's try recording again",
                subtext = "We couldn't see your movement clearly enough this time.",
                outcomeMessage = "No stars were deducted. Record again whenever you are ready.",
                strengths = emptyList(),
                corrections = corrections.distinct()
            )
        }

        if (!evaluation.stepPassed && corrections.isEmpty()) {
            corrections += "Try sitting a little deeper in araimandi."
            corrections += "Practise the transitions more smoothly."
        }

        val headline = if (evaluation.stepPassed) "Beautifully done!" else "Let's practise once more!"
        val subtext = if (evaluation.stepPassed) {
            "Your movements are improving!"
        } else {
            "Good effort! Practise once more to improve your stars."
        }
        val outcome = if (evaluation.stepPassed) {
            "Excellent! Your next lesson is unlocked."
        } else {
            "Focus on the tips below and try again—your earned stars are safe."
        }

        return FriendlyResultContent(
            headline = headline,
            subtext = subtext,
            outcomeMessage = outcome,
            strengths = positives.distinct(),
            corrections = corrections.distinct()
        )
    }

    private fun positiveMessageFor(criterionKey: String): String = when (criterionKey) {
        "spine" -> "Your posture is strong and your spine stayed straight."
        "head_position" -> "Your head stayed steady throughout the movement."
        "araimandi_depth" -> "Your araimandi stance was well balanced."
        "speed_transitions" -> "Your transitions flowed smoothly."
        else -> "Beautiful effort! Keep practising."
    }

    private fun correctionMessageFor(criterionKey: String): String = when (criterionKey) {
        "spine" -> "Your posture is improving. Keep your spine straight."
        "head_position" -> "Keep your head steady throughout the movement."
        "araimandi_depth" -> "Try sitting a little deeper in araimandi."
        "speed_transitions" -> "Practise the transitions more smoothly."
        else -> "Keep your posture steady and balanced."
    }
}
