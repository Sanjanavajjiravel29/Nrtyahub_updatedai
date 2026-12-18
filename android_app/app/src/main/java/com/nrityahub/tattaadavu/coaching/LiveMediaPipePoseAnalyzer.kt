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
 * Live CameraX ImageAnalysis analyzer running MediaPipe PoseLandmarker in LIVE_STREAM mode.
 */
class LiveMediaPipePoseAnalyzer(
    context: Context,
    private val isFrontCamera: () -> Boolean,
    private val onFrameMetrics: (LivePoseFrameMetrics?) -> Unit,
    private val onModelError: (String) -> Unit = {}
) : ImageAnalysis.Analyzer {

    private var poseLandmarker: PoseLandmarker? = null
    private var lastAnalyzedMs = 0L
    private var currentFrontMirror = true
    private var currentAspect = 0.75f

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
                    handleResult(result)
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
            landmarker.detectAsync(mpImage, nowMs)
        } catch (_: Exception) {
            // Never allow frame-level analysis glitches to disrupt VideoCapture
        } finally {
            imageProxy.close()
        }
    }

    private fun handleResult(result: PoseLandmarkerResult) {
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
        val overallConf = listOf(0, 2, 5, 11, 12, 23, 24, 25, 26, 27, 28)
            .map { vis(it) }
            .average()
            .toFloat()

        val nose = pt(0)
        val lEye = pt(2)
        val rEye = pt(5)
        val ls = pt(11)
        val rs = pt(12)
        val lh = pt(23)
        val rh = pt(24)
        val la = pt(27)
        val ra = pt(28)

        val midShoulder = ((ls.first + rs.first) * 0.5f) to ((ls.second + rs.second) * 0.5f)
        val midHip = ((lh.first + rh.first) * 0.5f) to ((lh.second + rh.second) * 0.5f)
        val midAnkleY = (la.second + ra.second) * 0.5f

        val torsoLen = hypot(midShoulder.first - midHip.first, midShoulder.second - midHip.second)
            .coerceAtLeast(0.04f)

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
                spineTiltDeg = spineTiltDeg,
                headTiltDeg = headTiltDeg,
                headOffsetRatio = headOffsetRatio,
                headToHipVertical = midHip.second - lm[0].y(),
                midHipY = midHip.second,
                midAnkleY = midAnkleY,
                worldKneeAngle = worldKneeAngle
            )
        )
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
    }
}
