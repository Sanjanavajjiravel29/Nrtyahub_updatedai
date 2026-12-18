package com.nrityahub.tattaadavu.ui

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nrityahub.tattaadavu.BuildConfig
import com.nrityahub.tattaadavu.data.CurriculumResponse
import com.nrityahub.tattaadavu.data.EvaluationApiResponse
import com.nrityahub.tattaadavu.data.IsolatedBackendClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class AppScreen {
    CurriculumHome,
    LessonReference,
    CameraPractice,
    EvaluationResult
}

enum class ThemePreference {
    SYSTEM, LIGHT, DARK
}

data class PracticeUiState(
    val currentScreen: AppScreen = AppScreen.CurriculumHome,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val isLoadingCurriculum: Boolean = false,
    val isEvaluating: Boolean = false,
    val curriculum: CurriculumResponse? = null,
    val lastEvaluation: EvaluationApiResponse? = null,
    val errorMessage: String? = null
)

class PracticeViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("ai_updated_prefs", Context.MODE_PRIVATE)
    private val client = IsolatedBackendClient()

    // Internal configuration for development/production backend URL; never exposed to students.
    internal val internalBaseUrl: String = IsolatedBackendClient.normalizeBaseUrl(BuildConfig.BACKEND_BASE_URL)
    internal val studentId: String = prefs.getString("student_id", null)?.takeIf { it.isNotBlank() }
        ?: UUID.randomUUID().toString().also { id -> prefs.edit().putString("student_id", id).apply() }
    internal val requestHeaders: Map<String, String> = IsolatedBackendClient.defaultHeaders(studentId = studentId)

    private val _uiState = MutableStateFlow(
        PracticeUiState(
            themePreference = ThemePreference.entries.getOrElse(
                prefs.getInt("theme_pref", 0)
            ) { ThemePreference.SYSTEM }
        )
    )
    val uiState: StateFlow<PracticeUiState> = _uiState.asStateFlow()

    init {
        refreshCurriculum()
    }

    fun cycleThemePreference() {
        val next = when (_uiState.value.themePreference) {
            ThemePreference.SYSTEM -> ThemePreference.LIGHT
            ThemePreference.LIGHT -> ThemePreference.DARK
            ThemePreference.DARK -> ThemePreference.SYSTEM
        }
        prefs.edit().putInt("theme_pref", next.ordinal).apply()
        _uiState.update { it.copy(themePreference = next) }
    }

    fun navigateTo(screen: AppScreen) {
        _uiState.update { it.copy(currentScreen = screen, errorMessage = null) }
    }

    fun refreshCurriculum() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingCurriculum = true, errorMessage = null) }
            try {
                val curr = client.fetchCurriculum(internalBaseUrl, studentId = studentId)
                _uiState.update {
                    it.copy(
                        isLoadingCurriculum = false,
                        curriculum = curr,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                Log.e("PracticeViewModel", "Failed to load curriculum from $internalBaseUrl", e)
                _uiState.update {
                    it.copy(
                        isLoadingCurriculum = false,
                        errorMessage = IsolatedBackendClient.formatUserErrorMessage(
                            action = "Unable to load lessons",
                            baseUrl = internalBaseUrl,
                            error = e
                        )
                    )
                }
            }
        }
    }

    fun evaluateRecording(videoFile: File) {
        viewModelScope.launch {
            _uiState.update { it.copy(isEvaluating = true, errorMessage = null) }
            try {
                val response = client.evaluateVideo(internalBaseUrl, lessonNumber = 1, videoFile = videoFile, studentId = studentId)
                val currentCurr = _uiState.value.curriculum
                val updatedCurr = currentCurr?.copy(
                    lessons = response.lessons,
                    lesson1Progress = response.progress,
                    recentAttempts = response.recentAttempts
                ) ?: runCatching { client.fetchCurriculum(internalBaseUrl, studentId = studentId) }.getOrNull()

                _uiState.update {
                    it.copy(
                        isEvaluating = false,
                        lastEvaluation = response,
                        curriculum = updatedCurr,
                        currentScreen = AppScreen.EvaluationResult,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                Log.e("PracticeViewModel", "Failed to evaluate recording at $internalBaseUrl", e)
                _uiState.update {
                    it.copy(
                        isEvaluating = false,
                        errorMessage = IsolatedBackendClient.formatUserErrorMessage(
                            action = "Could not evaluate recording",
                            baseUrl = internalBaseUrl,
                            error = e
                        )
                    )
                }
            }
        }
    }
}
