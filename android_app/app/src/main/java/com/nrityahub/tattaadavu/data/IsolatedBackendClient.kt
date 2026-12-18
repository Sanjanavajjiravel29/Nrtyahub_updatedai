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

        fun normalizeBaseUrl(raw: String): String =
            raw.trim().trimEnd('/').ifEmpty { DEFAULT_BASE_URL }

        fun resolveUrl(baseUrl: String, pathOrUrl: String): String {
            val cleanBase = normalizeBaseUrl(baseUrl)
            return if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
                pathOrUrl
            } else {
                val cleanPath = if (pathOrUrl.startsWith("/")) pathOrUrl else "/$pathOrUrl"
                "$cleanBase$cleanPath"
            }
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .build()

    suspend fun checkHealth(baseUrl: String): HealthStatus = withContext(Dispatchers.IO) {
        val url = resolveUrl(baseUrl, "/api/health")
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Backend health check failed (${resp.code}): ${extractDetail(body)}")
            }
            JsonParsers.parseHealth(body)
        }
    }

    suspend fun fetchCurriculum(baseUrl: String): CurriculumResponse = withContext(Dispatchers.IO) {
        val url = resolveUrl(baseUrl, "/api/curriculum")
        val req = Request.Builder().url(url).get().build()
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
        videoFile: File
    ): EvaluationApiResponse = withContext(Dispatchers.IO) {
        val url = resolveUrl(baseUrl, "/api/evaluate?lesson_number=$lessonNumber")
        val mediaType = "video/mp4".toMediaType()
        val req = Request.Builder()
            .url(url)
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

    suspend fun fetchBytes(baseUrl: String, relativeOrFullUrl: String): ByteArray = withContext(Dispatchers.IO) {
        val url = resolveUrl(baseUrl, relativeOrFullUrl)
        val req = Request.Builder().url(url).get().build()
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
