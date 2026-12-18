package com.nrityahub.tattaadavu.data

import android.util.Log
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
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import java.util.concurrent.TimeUnit

class BackendHttpException(
    val statusCode: Int,
    val endpoint: String,
    detail: String
) : IOException("HTTP $statusCode from $endpoint: $detail")

class BackendParseException(
    val endpoint: String,
    cause: Throwable
) : IOException("Failed to parse $endpoint response: ${cause.message}", cause)

class IsolatedBackendClient {

    companion object {
        private const val TAG = "NrityaHubAPI"

        val DEFAULT_BASE_URL: String
            get() = BuildConfig.BACKEND_BASE_URL

        val DEFAULT_APP_TOKEN: String
            get() = BuildConfig.APP_API_TOKEN

        private const val MAX_UPLOAD_BYTES = 100L * 1024L * 1024L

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

        fun formatUserErrorMessage(action: String, baseUrl: String, error: Throwable): String {
            val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
            return when (error) {
                is BackendHttpException -> "$action (${error.statusCode}): $detail"
                is BackendParseException -> "$action — response parse error: $detail"
                is UnknownServiceException ->
                    "$action — network policy blocked $baseUrl ($detail). Ensure HTTPS or debug build."
                is ConnectException, is SocketTimeoutException, is UnknownHostException -> {
                    val hint = if (baseUrl.contains("127.0.0.1") || baseUrl.contains("localhost")) {
                        " Run `adb reverse tcp:8010 tcp:8010` for USB debugging or verify backend server."
                    } else {
                        " Check internet access and backend URL."
                    }
                    "$action — could not reach $baseUrl (${error.javaClass.simpleName}: $detail).$hint"
                }
                else -> "$action (${error.javaClass.simpleName}: $detail)"
            }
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
        val endpoint = "/api/health"
        val url = resolveUrl(baseUrl, endpoint)
        safeLogInfo("GET $url")
        val req = Request.Builder().url(url).applyHeaders(studentId).get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            safeLogInfo("HTTP ${resp.code} from $endpoint (${body.length} chars)")
            if (!resp.isSuccessful) {
                val detail = extractDetail(body)
                safeLogError("Health check failed (${resp.code}): $detail")
                throw BackendHttpException(resp.code, endpoint, detail)
            }
            try {
                JsonParsers.parseHealth(body)
            } catch (e: Exception) {
                safeLogError("Health parse error (${body.take(180)}): ${e.message}", e)
                throw BackendParseException(endpoint, e)
            }
        }
    }

    suspend fun fetchCurriculum(baseUrl: String, studentId: String = ""): CurriculumResponse = withContext(Dispatchers.IO) {
        val endpoint = "/api/curriculum"
        val url = resolveUrl(baseUrl, endpoint)
        safeLogInfo("GET $url")
        val req = Request.Builder().url(url).applyHeaders(studentId).get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            safeLogInfo("HTTP ${resp.code} from $endpoint (${body.length} chars)")
            if (!resp.isSuccessful) {
                val detail = extractDetail(body)
                safeLogError("Curriculum fetch failed (${resp.code}): $detail")
                throw BackendHttpException(resp.code, endpoint, detail)
            }
            try {
                JsonParsers.parseCurriculum(body)
            } catch (e: Exception) {
                safeLogError("Curriculum parse error (preview=${body.take(200)}): ${e.message}", e)
                throw BackendParseException(endpoint, e)
            }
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
            val sizeMb = videoFile.length() / (1024L * 1024L)
            throw IOException("Recorded video ($sizeMb MB) is too large (max 100 MB). Please keep the clip shorter.")
        }
        val endpoint = "/api/evaluate?lesson_number=$lessonNumber"
        val url = resolveUrl(baseUrl, endpoint)
        safeLogInfo("POST $url (${videoFile.length()} bytes)")
        val mediaType = "video/mp4".toMediaType()
        val req = Request.Builder()
            .url(url)
            .applyHeaders(studentId)
            .header("X-Filename", videoFile.name)
            .post(videoFile.asRequestBody(mediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            safeLogInfo("HTTP ${resp.code} from $endpoint (${body.length} chars)")
            if (!resp.isSuccessful) {
                val detail = extractDetail(body)
                safeLogError("Evaluation failed (${resp.code}): $detail")
                throw BackendHttpException(resp.code, endpoint, detail)
            }
            try {
                JsonParsers.parseEvaluationResponse(body)
            } catch (e: Exception) {
                safeLogError("Evaluation parse error (preview=${body.take(200)}): ${e.message}", e)
                throw BackendParseException(endpoint, e)
            }
        }
    }

    suspend fun fetchBytes(
        baseUrl: String,
        relativeOrFullUrl: String,
        studentId: String = ""
    ): ByteArray = withContext(Dispatchers.IO) {
        val url = resolveUrl(baseUrl, relativeOrFullUrl)
        safeLogInfo("GET bytes $url")
        val req = Request.Builder().url(url).applyHeaders(studentId).get().build()
        client.newCall(req).execute().use { resp ->
            safeLogInfo("HTTP ${resp.code} from $url")
            if (!resp.isSuccessful) {
                val body = resp.body?.string().orEmpty()
                throw BackendHttpException(resp.code, relativeOrFullUrl, extractDetail(body))
            }
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun safeLogInfo(msg: String) {
        runCatching { Log.i(TAG, msg) }
    }

    private fun safeLogError(msg: String, tr: Throwable? = null) {
        runCatching {
            if (tr != null) Log.e(TAG, msg, tr) else Log.e(TAG, msg)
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
