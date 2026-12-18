package com.nrityahub.tattaadavu.data

import com.nrityahub.tattaadavu.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class IsolatedBackendClient {

    companion object {
        val DEFAULT_BASE_URL: String
            get() = BuildConfig.BACKEND_BASE_URL

        val DEFAULT_APP_TOKEN: String
            get() = BuildConfig.APP_API_TOKEN

        private const val MAX_UPLOAD_BYTES = 50L * 1024L * 1024L

        fun normalizeBaseUrl(raw: String): String =
            raw.trim().trimEnd('/').ifEmpty { DEFAULT_BASE_URL }

        fun isHttpsUrl(url: String): Boolean =
            url.trim().lowercase().startsWith("https://")

        fun resolveUrl(baseUrl: String, pathOrUrl: String): String {
            val cleanBase = normalizeBaseUrl(baseUrl)
            return if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
                pathOrUrl
            } else {
                val cleanPath = if (pathOrUrl.startsWith("/")) pathOrUrl else "/$pathOrUrl"
                "$cleanBase$cleanPath"
            }
        }

        fun defaultHeaders(
            studentId: String = "",
            appToken: String = DEFAULT_APP_TOKEN
        ): Map<String, String> {
            val map = linkedMapOf<String, String>()
            val cleanStudent = studentId.trim()
            if (cleanStudent.isNotEmpty()) {
                map["X-Student-Id"] = cleanStudent
            }
            val cleanToken = appToken.trim()
            if (cleanToken.isNotEmpty()) {
                map["X-App-Token"] = cleanToken
            }
            return map
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()

    private fun Request.Builder.applyHeaders(studentId: String): Request.Builder {
        defaultHeaders(studentId = studentId).forEach { (k, v) ->
            header(k, v)
        }
        return this
    }

    suspend fun checkHealth(baseUrl: String, studentId: String = ""): HealthStatus = withContext(Dispatchers.IO) {
        val url = resolveUrl(baseUrl, "/api/health")
        val req = Request.Builder().url(url).applyHeaders(studentId).get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Backend health check failed (${resp.code}): ${extractDetail(body)}")
            }
            JsonParsers.parseHealth(body)
        }
    }

    suspend fun fetchCurriculum(baseUrl: String, studentId: String = ""): CurriculumResponse = withContext(Dispatchers.IO) {
        val url = resolveUrl(baseUrl, "/api/curriculum")
        val req = Request.Builder().url(url).applyHeaders(studentId).get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Could not load curriculum (${resp.code}): ${extractDetail(body)}")
            }
            JsonParsers.parseCurriculum(body)
        }
    }

    suspend fun evaluateVideo(
        baseUrl: String,
        lessonNumber: Int,
        videoFile: File,
        studentId: String = ""
    ): EvaluationApiResponse = withContext(Dispatchers.IO) {
        if (!videoFile.exists() || videoFile.length() < 1024L) {
            throw IOException("Recorded video is empty or unavailable.")
        }
        if (videoFile.length() > MAX_UPLOAD_BYTES) {
            throw IOException("Recorded video is too large. Please keep the clip shorter.")
        }
        val url = resolveUrl(baseUrl, "/api/evaluate?lesson_number=$lessonNumber")
        val mediaType = "video/mp4".toMediaType()
        val req = Request.Builder()
            .url(url)
            .applyHeaders(studentId)
            .header("X-Filename", videoFile.name)
            .post(videoFile.asRequestBody(mediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Evaluation failed (${resp.code}): ${extractDetail(body)}")
            }
            JsonParsers.parseEvaluationResponse(body)
        }
    }

    suspend fun fetchBytes(
        baseUrl: String,
        relativeOrFullUrl: String,
        studentId: String = ""
    ): ByteArray = withContext(Dispatchers.IO) {
        val url = resolveUrl(baseUrl, relativeOrFullUrl)
        val req = Request.Builder().url(url).applyHeaders(studentId).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Failed loading media (${resp.code})")
            }
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun extractDetail(rawBody: String): String {
        if (rawBody.isBlank()) return "Empty server response"
        return try {
            JSONObject(rawBody).optString("detail", rawBody)
        } catch (_: Exception) {
            rawBody
        }
    }
}
