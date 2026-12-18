package com.nrityahub.tattaadavu

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nrityahub.tattaadavu.ui.AppScreen
import com.nrityahub.tattaadavu.ui.PracticeViewModel
import com.nrityahub.tattaadavu.ui.ThemePreference
import com.nrityahub.tattaadavu.ui.screens.CameraPracticeScreen
import com.nrityahub.tattaadavu.ui.screens.CurriculumHomeScreen
import com.nrityahub.tattaadavu.ui.screens.EvaluationResultScreen
import com.nrityahub.tattaadavu.ui.screens.LessonReferenceScreen
import com.nrityahub.tattaadavu.ui.theme.NrityaHubTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: PracticeViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()

            val isDark = when (state.themePreference) {
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
                ThemePreference.LIGHT -> false
                ThemePreference.DARK -> true
            }

            NrityaHubTheme(darkTheme = isDark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    BackHandler(enabled = state.currentScreen != AppScreen.CurriculumHome && !state.isEvaluating) {
                        vm.navigateTo(AppScreen.CurriculumHome)
                    }

                    when (state.currentScreen) {
                        AppScreen.CurriculumHome -> CurriculumHomeScreen(
                            state = state,
                            onWatchLesson1 = { vm.navigateTo(AppScreen.LessonReference) },
                            onOpenCameraDirect = { vm.navigateTo(AppScreen.CameraPractice) },
                            onRefresh = { vm.refreshCurriculum() },
                            onToggleTheme = { vm.cycleThemePreference() }
                        )

                        AppScreen.LessonReference -> {
                            val active = state.curriculum?.activeLesson
                            if (active != null) {
                                LessonReferenceScreen(
                                    baseUrl = vm.internalBaseUrl,
                                    lesson = active,
                                    requestHeaders = vm.requestHeaders,
                                    onBack = { vm.navigateTo(AppScreen.CurriculumHome) },
                                    onPractiseWithCamera = { vm.navigateTo(AppScreen.CameraPractice) }
                                )
                            } else {
                                vm.navigateTo(AppScreen.CurriculumHome)
                            }
                        }

                        AppScreen.CameraPractice -> CameraPracticeScreen(
                            baseUrl = vm.internalBaseUrl,
                            referenceVideoUrl = state.curriculum?.activeLesson?.referenceVideoUrl
                                ?: "/reference_videos/Tatta_Adavu_1.mp4",
                            requestHeaders = vm.requestHeaders,
                            isEvaluating = state.isEvaluating,
                            errorMessage = state.errorMessage,
                            onBack = { vm.navigateTo(AppScreen.CurriculumHome) },
                            onSubmitVideo = { file -> vm.evaluateRecording(file) }
                        )

                        AppScreen.EvaluationResult -> {
                            val eval = state.lastEvaluation
                            if (eval != null) {
                                EvaluationResultScreen(
                                    response = eval,
                                    onRetryLesson = { vm.navigateTo(AppScreen.CameraPractice) },
                                    onBackToCurriculum = {
                                        vm.refreshCurriculum()
                                        vm.navigateTo(AppScreen.CurriculumHome)
                                    }
                                )
                            } else {
                                vm.navigateTo(AppScreen.CurriculumHome)
                            }
                        }
                    }
                }
            }
        }
    }
}
