package com.nrityahub.tattaadavu.coaching

import android.content.Context
import android.util.Log
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker

enum class FaceExpressionCapability {
    READY,
    MODEL_UNAVAILABLE,
    INIT_FAILED
}

data class FaceExpressionAssessment(
    val capability: FaceExpressionCapability,
    val confidence: Float,
    val smileScore: Float?,
    val detail: String
)

/**
 * Checks for MediaPipe FaceLandmarker (`face_landmarker.task`) in app assets and evaluates
 * facial blendshapes (`mouthSmileLeft` / `mouthSmileRight`) only when that model exists.
 * Never simulates or claims smile detection from Pose landmarks alone.
 */
class LiveFaceExpressionChecker(context: Context) {

    companion object {
        private const val TAG = "LiveFaceCoach"
        const val MODEL_ASSET_NAME = "face_landmarker.task"
    }

    val capability: FaceExpressionCapability
    val capabilityMessage: String
    private var faceLandmarker: FaceLandmarker? = null

    init {
        val assetExists = runCatching {
            context.applicationContext.assets.list("")?.contains(MODEL_ASSET_NAME) == true
        }.getOrDefault(false)

        if (!assetExists) {
            capability = FaceExpressionCapability.MODEL_UNAVAILABLE
            capabilityMessage = "Facial expression check unavailable (MediaPipe Face Landmarker model missing)"
            runCatching { Log.i(TAG, capabilityMessage) }
        } else {
            var initStatus = FaceExpressionCapability.INIT_FAILED
            var initMsg = "Face Landmarker could not initialize"
            try {
                val baseOptions = BaseOptions.builder()
                    .setDelegate(Delegate.CPU)
                    .setModelAssetPath(MODEL_ASSET_NAME)
                    .build()
                val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(baseOptions)
                    .setRunningMode(RunningMode.IMAGE)
                    .setNumFaces(1)
                    .setOutputFaceBlendshapes(true)
                    .setMinFaceDetectionConfidence(0.55f)
                    .build()
                faceLandmarker = FaceLandmarker.createFromOptions(context.applicationContext, options)
                initStatus = FaceExpressionCapability.READY
                initMsg = "Face Landmarker ready"
                runCatching { Log.i(TAG, initMsg) }
            } catch (e: Exception) {
                initMsg = "Face Landmarker init failed: ${e.message}"
                runCatching { Log.w(TAG, initMsg, e) }
            }
            capability = initStatus
            capabilityMessage = initMsg
        }
    }

    fun assess(mpImage: MPImage): FaceExpressionAssessment {
        val marker = faceLandmarker
        if (capability != FaceExpressionCapability.READY || marker == null) {
            return FaceExpressionAssessment(
                capability = capability,
                confidence = 0f,
                smileScore = null,
                detail = capabilityMessage
            )
        }
        return try {
            val result = marker.detect(mpImage)
            val blendshapes = result.faceBlendshapes()
            if (!blendshapes.isPresent || blendshapes.get().isEmpty()) {
                FaceExpressionAssessment(
                    capability = FaceExpressionCapability.READY,
                    confidence = 0f,
                    smileScore = null,
                    detail = "Face blendshapes unavailable on this frame"
                )
            } else {
                val categories = blendshapes.get()[0]
                val leftSmile = categories.firstOrNull { it.categoryName() == "mouthSmileLeft" }?.score()
                val rightSmile = categories.firstOrNull { it.categoryName() == "mouthSmileRight" }?.score()
                if (leftSmile != null && rightSmile != null) {
                    val avg = (leftSmile + rightSmile) * 0.5f
                    FaceExpressionAssessment(
                        capability = FaceExpressionCapability.READY,
                        confidence = 0.85f,
                        smileScore = avg,
                        detail = if (avg >= 0.25f) "Pleasant expression detected" else "Soften into a gentle smile"
                    )
                } else {
                    FaceExpressionAssessment(
                        capability = FaceExpressionCapability.READY,
                        confidence = 0f,
                        smileScore = null,
                        detail = "Smile blendshapes missing from model output"
                    )
                }
            }
        } catch (e: Exception) {
            FaceExpressionAssessment(
                capability = FaceExpressionCapability.INIT_FAILED,
                confidence = 0f,
                smileScore = null,
                detail = e.message ?: "Face detection error"
            )
        }
    }

    fun close() {
        faceLandmarker?.close()
        faceLandmarker = null
    }
}
