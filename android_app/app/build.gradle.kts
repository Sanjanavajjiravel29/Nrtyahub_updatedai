plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.nrityahub.tattaadavu"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.nrityahub.tattaadavu"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val configuredBackendUrl = ((project.findProperty("backendBaseUrl") as String?) ?: "")
            .trim()
            .trimEnd('/')
        val debugBackendUrl = configuredBackendUrl.ifEmpty { "http://127.0.0.1:8010" }
        val configuredAppToken = ((project.findProperty("appApiToken") as String?) ?: "").trim()

        buildConfigField("String", "APP_API_TOKEN", "\"$configuredAppToken\"")
    }

    androidResources {
        noCompress += "task"
    }

    buildTypes {
        val configuredBackendUrl = ((project.findProperty("backendBaseUrl") as String?) ?: "")
            .trim()
            .trimEnd('/')
        val debugBackendUrl = configuredBackendUrl.ifEmpty { "http://127.0.0.1:8010" }

        debug {
            buildConfigField("String", "BACKEND_BASE_URL", "\"$debugBackendUrl\"")
        }

        release {
            val isBuildingRelease = gradle.startParameter.taskNames.any {
                it.contains("Release", ignoreCase = true)
            }
            if (isBuildingRelease) {
                val lower = configuredBackendUrl.lowercase()
                val isLocal = lower.contains("127.0.0.1") || lower.contains("localhost")
                if (!lower.startsWith("https://") || isLocal) {
                    throw GradleException(
                        "Release builds require an HTTPS cloud URL via -PbackendBaseUrl=https://<your-render-service>.onrender.com"
                    )
                }
            }
            val releaseBackendUrl = configuredBackendUrl.ifEmpty { "https://CONFIGURE_RENDER_URL_AT_BUILD" }
            buildConfigField("String", "BACKEND_BASE_URL", "\"$releaseBackendUrl\"")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // CameraX for live preview & video recording
    val cameraxVersion = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-video:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")

    // Media3 ExoPlayer for reference video & recorded take playback
    val media3Version = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")

    // OkHttp for isolated FastAPI communication
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // MediaPipe Tasks Vision for live CameraX PoseLandmarker coaching
    implementation("com.google.mediapipe:tasks-vision:0.10.29")

    // Unit tests
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
