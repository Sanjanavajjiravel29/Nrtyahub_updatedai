package com.nrityahub.tattaadavu.coaching

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Live CameraX ImageAnalysis analyzer running MediaPipe PoseLandmarker (and optional FaceLandmarker).
 */
class LiveMediaPipePoseAnalyzer(
    context: Context,
    private val isFrontCamera: () -> Boolean,
    private val onFrameMetrics: (LivePoseFrameMetrics?) -> Unit,
    private val onModelError: (String) -> Unit = {}
) : ImageAnalysis.Analyzer {

    private var poseLandmarker: PoseLandmarker? = null
    private val faceChecker = LiveFaceExpressionChecker(context)
    private var lastAnalyzedMs = 0L
    private var currentFrontMirror = true
    private var currentAspect = 0.75f
    private var prevLeftAnkle: Pair<Float, Float>? = null
    private var prevRightAnkle: Pair<Float, Float>? = null
    private var prevAnkleTimeMs: Long = 0L
    private var latestFaceAssessment = FaceExpressionAssessment(
        capability = faceChecker.capability,
        confidence = 0f,
        smileScore = null,
        detail = faceChecker.capabilityMessage
    )

    val faceCapabilityStatus: String
        get() = faceChecker.capabilityMessage

    init {
        try {
            val baseOptions = BaseOptions.builder()
                .setDelegate(Delegate.CPU)
                .setModelAssetPath("pose_landmarker_full.task")
                .build()
            val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumPoses(1)
                .setMinPoseDetectionConfidence(0.55f)
                .setMinPosePresenceConfidence(0.55f)
                .setMinTrackingConfidence(0.55f)
                .setResultListener { result, _ ->
                    handleResult(result, result.timestampMs())
                }
                .setErrorListener { err ->
                    onModelError(err.message ?: "Pose detection error")
                }
                .build()
            poseLandmarker = PoseLandmarker.createFromOptions(context.applicationContext, options)
        } catch (e: Exception) {
            onModelError(e.message ?: "Could not initialize live pose detection")
        }
    }

    override fun analyze(imageProxy: ImageProxy) {
        try {
            val landmarker = poseLandmarker ?: return
            val nowMs = SystemClock.uptimeMillis()
            // Throttle to ~7 FPS so VideoCapture & UI stay smooth on phone hardware.
            if (nowMs - lastAnalyzedMs < 140L) return
            lastAnalyzedMs = nowMs

            val rgbaBuffer = imageProxy.planes[0].buffer
            rgbaBuffer.rewind()
            val rawBitmap = Bitmap.createBitmap(
                imageProxy.width,
                imageProxy.height,
                Bitmap.Config.ARGB_8888
            )
            rawBitmap.copyPixelsFromBuffer(rgbaBuffer)

            val front = isFrontCamera()
            currentFrontMirror = front
            val rotation = imageProxy.imageInfo.rotationDegrees.toFloat()
            val matrix = Matrix().apply {
                if (rotation != 0f) postRotate(rotation)
                if (front) postScale(-1f, 1f)
            }
            val orientedBitmap = Bitmap.createBitmap(
                rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true
            )
            if (orientedBitmap !== rawBitmap) rawBitmap.recycle()

            currentAspect = orientedBitmap.width.toFloat() / orientedBitmap.height.coerceAtLeast(1).toFloat()
            val mpImage = BitmapImageBuilder(orientedBitmap).build()
            if (faceChecker.capability == FaceExpressionCapability.READY) {
                latestFaceAssessment = faceChecker.assess(mpImage)
            }
            landmarker.detectAsync(mpImage, nowMs)
        } catch (_: Exception) {
            // Never allow frame-level analysis glitches to disrupt VideoCapture
        } finally {
            imageProxy.close()
        }
    }

    private fun handleResult(result: PoseLandmarkerResult, timestampMs: Long) {
        val poses = result.landmarks()
        if (poses.isEmpty() || poses[0].size < 33) {
            onFrameMetrics(null)
            return
        }
        val lm = poses[0]
        val aspect = currentAspect

        fun vis(idx: Int): Float = lm[idx].visibility().orElse(1.0f)
        fun pt(idx: Int): Pair<Float, Float> = (lm[idx].x() * aspect) to lm[idx].y()

        val headConf = minOf(vis(0), vis(2), vis(5))
        val torsoConf = minOf(vis(11), vis(12), vis(23), vis(24))
        val lowerConf = minOf(vis(23), vis(24), vis(25), vis(26), vis(27), vis(28))
        val armConf = minOf(vis(11), vis(12), vis(13), vis(14), vis(15), vis(16))
        val overallConf = listOf(0, 2, 5, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28)
            .map { vis(it) }
            .average()
            .toFloat()

        val nose = pt(0)
        val lEye = pt(2)
        val rEye = pt(5)
        val ls = pt(11)
        val rs = pt(12)
        val le = pt(13)
        val re = pt(14)
        val lw = pt(15)
        val rw = pt(16)
        val lh = pt(23)
        val rh = pt(24)
        val la = pt(27)
        val ra = pt(28)

        val midShoulder = ((ls.first + rs.first) * 0.5f) to ((ls.second + rs.second) * 0.5f)
        val midHip = ((lh.first + rh.first) * 0.5f) to ((lh.second + rh.second) * 0.5f)
        val midAnkleY = (la.second + ra.second) * 0.5f

        val torsoLen = hypot(midShoulder.first - midHip.first, midShoulder.second - midHip.second)
            .coerceAtLeast(0.05f)
        val shoulderWidth = abs(ls.first - rs.first).coerceAtLeast(0.04f)
        val hipWidth = abs(lh.first - rh.first).coerceAtLeast(0.03f)

        val dxSpine = midShoulder.first - midHip.first
        val dySpine = midHip.second - midShoulder.second
        val spineTiltDeg = Math.toDegrees(
            atan2(abs(dxSpine).toDouble(), dySpine.coerceAtLeast(1e-4f).toDouble())
        ).toFloat()

        var headTiltDeg: Float? = null
        var headOffsetRatio: Float? = null
        if (headConf >= 0.50f) {
            val eyeDx = abs(rEye.first - lEye.first).coerceAtLeast(1e-4f)
            val eyeDy = rEye.second - lEye.second
            headTiltDeg = abs(Math.toDegrees(atan2(eyeDy.toDouble(), eyeDx.toDouble())).toFloat())
            headOffsetRatio = abs(nose.first - midShoulder.first) / torsoLen
        }

        // Arm / hand positions normalized by dancer torso and shoulder width (compared with Lesson 1 ref)
        val avgWristRelShoulderY: Float?
        val avgWristRelHipY: Float?
        val maxWristLateralRatio: Float?
        val maxElbowAngleDeg: Float?
        if (armConf >= 0.50f) {
            val lRelSh = (lw.second - midShoulder.second) / torsoLen
            val rRelSh = (rw.second - midShoulder.second) / torsoLen
            avgWristRelShoulderY = (lRelSh + rRelSh) * 0.5f

            val lRelHip = (lw.second - midHip.second) / torsoLen
            val rRelHip = (rw.second - midHip.second) / torsoLen
            avgWristRelHipY = (lRelHip + rRelHip) * 0.5f

            val lLat = abs(lw.first - midHip.first) / shoulderWidth
            val rLat = abs(rw.first - midHip.first) / shoulderWidth
            maxWristLateralRatio = maxOf(lLat, rLat)

            val lElbAng = angle2d(ls, le, lw)
            val rElbAng = angle2d(rs, re, rw)
            maxElbowAngleDeg = maxOf(lElbAng, rElbAng)
        } else {
            avgWristRelShoulderY = null
            avgWristRelHipY = null
            maxWristLateralRatio = null
            maxElbowAngleDeg = null
        }

        // Normalized leg stance separation relative to hip width
        val ankleGapToHipRatio = if (lowerConf >= 0.55f) {
            abs(la.first - ra.first) / hipWidth
        } else {
            null
        }

        // Normalized ankle speed across frames
        var ankleSpeedTorsoPerSec: Float? = null
        val prevL = prevLeftAnkle
        val prevR = prevRightAnkle
        if (lowerConf >= 0.55f && prevL != null && prevR != null && timestampMs > prevAnkleTimeMs) {
            val dtSec = ((timestampMs - prevAnkleTimeMs) / 1000.0f).coerceIn(0.05f, 1.0f)
            val dL = hypot(la.first - prevL.first, la.second - prevL.second)
            val dR = hypot(ra.first - prevR.first, ra.second - prevR.second)
            ankleSpeedTorsoPerSec = (dL + dR) / (2.0f * torsoLen * dtSec)
        }
        if (lowerConf >= 0.55f) {
            prevLeftAnkle = la
            prevRightAnkle = ra
            prevAnkleTimeMs = timestampMs
        }

        var worldKneeAngle: Float? = null
        val worldPoses = result.worldLandmarks()
        if (lowerConf >= 0.50f && worldPoses.isNotEmpty() && worldPoses[0].size >= 29) {
            val w = worldPoses[0]
            fun wpt(idx: Int) = Triple(w[idx].x(), w[idx].y(), w[idx].z())
            val lAng = angle3d(wpt(23), wpt(25), wpt(27))
            val rAng = angle3d(wpt(24), wpt(26), wpt(28))
            worldKneeAngle = (lAng + rAng) * 0.5f
        }

        val points = lm.map { p ->
            NormalizedLandmarkPoint(
                x = p.x(),
                y = p.y(),
                visibility = p.visibility().orElse(1.0f)
            )
        }

        onFrameMetrics(
            LivePoseFrameMetrics(
                landmarks = points,
                headConf = headConf,
                torsoConf = torsoConf,
                lowerConf = lowerConf,
                overallConf = overallConf,
                armConf = armConf,
                spineTiltDeg = spineTiltDeg,
                headTiltDeg = headTiltDeg,
                headOffsetRatio = headOffsetRatio,
                headToHipVertical = midHip.second - lm[0].y(),
                midHipY = midHip.second,
                midAnkleY = midAnkleY,
                worldKneeAngle = worldKneeAngle,
                avgWristRelShoulderY = avgWristRelShoulderY,
                avgWristRelHipY = avgWristRelHipY,
                maxWristLateralRatio = maxWristLateralRatio,
                maxElbowAngleDeg = maxElbowAngleDeg,
                ankleGapToHipRatio = ankleGapToHipRatio,
                ankleSpeedTorsoPerSec = ankleSpeedTorsoPerSec,
                faceCapability = latestFaceAssessment.capability,
                smileScore = latestFaceAssessment.smileScore,
                faceConfidence = latestFaceAssessment.confidence
            )
        )
    }

    private fun angle2d(a: Pair<Float, Float>, b: Pair<Float, Float>, c: Pair<Float, Float>): Float {
        val bax = a.first - b.first
        val bay = a.second - b.second
        val bcx = c.first - b.first
        val bcy = c.second - b.second
        val nba = hypot(bax, bay)
        val nbc = hypot(bcx, bcy)
        if (nba < 1e-5f || nbc < 1e-5f) return 180f
        val cos = ((bax * bcx + bay * bcy) / (nba * nbc)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos.toDouble())).toFloat()
    }

    private fun angle3d(a: Triple<Float, Float, Float>, b: Triple<Float, Float, Float>, c: Triple<Float, Float, Float>): Float {
        val bax = a.first - b.first
        val bay = a.second - b.second
        val baz = a.third - b.third
        val bcx = c.first - b.first
        val bcy = c.second - b.second
        val bcz = c.third - b.third
        val nba = sqrt(bax * bax + bay * bay + baz * baz)
        val nbc = sqrt(bcx * bcx + bcy * bcy + bcz * bcz)
        if (nba < 1e-5f || nbc < 1e-5f) return 180f
        val cos = ((bax * bcx + bay * bcy + baz * bcz) / (nba * nbc)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos.toDouble())).toFloat()
    }

    fun close() {
        poseLandmarker?.close()
        poseLandmarker = null
        faceChecker.close()
    }
}
