package com.nrityahub.tattaadavu.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.nrityahub.tattaadavu.audio.ReferenceAudioController
import com.nrityahub.tattaadavu.audio.ReferenceAudioUiState
import com.nrityahub.tattaadavu.coaching.LiveCoachingEvaluator
import com.nrityahub.tattaadavu.coaching.LiveCoachingOutput
import com.nrityahub.tattaadavu.coaching.LiveMediaPipePoseAnalyzer
import com.nrityahub.tattaadavu.coaching.PoseSkeletonOverlay
import com.nrityahub.tattaadavu.coaching.PostureFeedbackStatus
import com.nrityahub.tattaadavu.coaching.VoiceCoachSpeaker
import com.nrityahub.tattaadavu.data.IsolatedBackendClient
import com.nrityahub.tattaadavu.ui.components.BharatanatyamCard
import com.nrityahub.tattaadavu.ui.theme.IvoryCard
import com.nrityahub.tattaadavu.ui.theme.LocalNrityaColors
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraPracticeScreen(
    baseUrl: String,
    referenceVideoUrl: String,
    requestHeaders: Map<String, String> = emptyMap(),
    isEvaluating: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onSubmitVideo: (File) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val extra = LocalNrityaColors.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasCameraPermission = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission || !hasAudioPermission) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    var useFrontCamera by remember { mutableStateOf(true) }
    var countdown by remember { mutableIntStateOf(0) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var recordedFile by remember { mutableStateOf<File?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }

    var isVoiceCoachMuted by remember { mutableStateOf(false) }
    var liveCoachOutput by remember {
        mutableStateOf(
            LiveCoachingOutput(
                status = PostureFeedbackStatus.NEUTRAL,
                statusMessage = "Step clearly into view",
                speechCue = null,
                landmarks = emptyList(),
                araimandiBaselineValidated = false
            )
        )
    }

    val currentFront by rememberUpdatedState(useFrontCamera)
    val currentRecording by rememberUpdatedState(isRecording)
    val currentVoiceMuted by rememberUpdatedState(isVoiceCoachMuted)

    var audioState by remember { mutableStateOf(ReferenceAudioUiState()) }
    val currentAudioEnabled by rememberUpdatedState(audioState.enabled)

    val resolvedRefUrl = remember(baseUrl, referenceVideoUrl) {
        IsolatedBackendClient.resolveUrl(baseUrl, referenceVideoUrl)
    }

    val audioController = remember(resolvedRefUrl, requestHeaders) {
        ReferenceAudioController(
            context = context,
            referenceVideoUrl = resolvedRefUrl,
            requestHeaders = requestHeaders,
            onPlayingChanged = { playing ->
                audioState = audioState.copy(isPlaying = playing)
            },
            onReadyChanged = { ready ->
                audioState = audioState.copy(isReady = ready)
            }
        )
    }

    val voiceSpeaker = remember { VoiceCoachSpeaker(context) }
    val coachingEvaluator = remember { LiveCoachingEvaluator() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }

    val poseAnalyzer = remember {
        LiveMediaPipePoseAnalyzer(
            context = context,
            isFrontCamera = { currentFront },
            onFrameMetrics = { metrics ->
                val result = coachingEvaluator.evaluateFrame(
                    metrics = metrics,
                    timestampMs = SystemClock.uptimeMillis(),
                    isRecording = currentRecording,
                    isVoiceMuted = currentVoiceMuted
                )
                mainExecutor.execute {
                    liveCoachOutput = result
                    result.speechCue?.let { cue ->
                        voiceSpeaker.speak(cue)
                    }
                }
            }
        )
    }

    DisposableEffect(audioController, voiceSpeaker, poseAnalyzer, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                audioController.pause()
                voiceSpeaker.stop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioController.release()
            voiceSpeaker.shutdown()
            poseAnalyzer.close()
            analysisExecutor.shutdown()
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (isRecording) {
                delay(1000)
                recordingSeconds += 1
            }
        }
    }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(850)
            countdown -= 1
            if (countdown == 0) {
                coachingEvaluator.reset()
                val cap = videoCapture ?: return@LaunchedEffect
                val outFile = File(context.cacheDir, "tatta_l1_${System.currentTimeMillis()}.mp4")
                val outputOpts = FileOutputOptions.Builder(outFile).build()
                var pending = cap.output.prepareRecording(context, outputOpts)
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    pending = pending.withAudioEnabled()
                }
                isRecording = true
                activeRecording = pending.start(mainExecutor) { event ->
                    when (event) {
                        is VideoRecordEvent.Start -> {
                            if (currentAudioEnabled) {
                                audioController.startFromBeginning()
                            }
                        }

                        is VideoRecordEvent.Finalize -> {
                            isRecording = false
                            activeRecording = null
                            audioController.stopAndReset()
                            voiceSpeaker.stop()
                            if (!event.hasError() && outFile.exists() && outFile.length() > 1024L) {
                                recordedFile = outFile
                            }
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Practice Camera", color = IvoryCard) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            audioController.stopAndReset()
                            voiceSpeaker.stop()
                            activeRecording?.stop()
                            onBack()
                        },
                        enabled = !isEvaluating
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = IvoryCard)
                    }
                },
                actions = {
                    if (recordedFile == null) {
                        IconButton(
                            onClick = {
                                val nextMuted = !isVoiceCoachMuted
                                isVoiceCoachMuted = nextMuted
                                voiceSpeaker.setMuted(nextMuted)
                                if (!nextMuted) {
                                    voiceSpeaker.speak("Voice guide on.")
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (isVoiceCoachMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.Default.RecordVoiceOver,
                                contentDescription = if (isVoiceCoachMuted) "Unmute Voice Guide" else "Mute Voice Guide",
                                tint = IvoryCard
                            )
                        }
                    }
                    if (recordedFile == null && !isRecording) {
                        IconButton(onClick = {
                            coachingEvaluator.reset()
                            useFrontCamera = !useFrontCamera
                        }) {
                            Icon(Icons.Default.Cameraswitch, contentDescription = "Switch Camera", tint = IvoryCard)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = extra.headerMaroon)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!hasCameraPermission) {
                BharatanatyamCard(borderColor = extra.goldAccent) {
                    Text("Camera & Microphone Permission", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Please allow camera and microphone access to record your Tatta Adavu practice.")
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        )
                    }) {
                        Text("Allow Permissions")
                    }
                }
            } else if (recordedFile == null) {
                val previewView = remember {
                    PreviewView(context).apply {
                        scaleType = PreviewView.ScaleType.FIT_CENTER
                    }
                }

                DisposableEffect(useFrontCamera, hasCameraPermission) {
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                    var boundProvider: ProcessCameraProvider? = null

                    cameraProviderFuture.addListener({
                        val provider = cameraProviderFuture.get()
                        boundProvider = provider
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val recorder = Recorder.Builder()
                            .setQualitySelector(
                                QualitySelector.from(
                                    Quality.SD,
                                    FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                                )
                            )
                            .setTargetVideoEncodingBitRate(1_500_000)
                            .build()
                        val vc = VideoCapture.withOutput(recorder)
                        videoCapture = vc

                        val resSelector = ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(480, 640),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                )
                            )
                            .build()
                        val imageAnalysis = ImageAnalysis.Builder()
                            .setResolutionSelector(resSelector)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                            .build().also {
                                it.setAnalyzer(analysisExecutor, poseAnalyzer)
                            }

                        val selector = if (useFrontCamera) {
                            CameraSelector.DEFAULT_FRONT_CAMERA
                        } else {
                            CameraSelector.DEFAULT_BACK_CAMERA
                        }
                        try {
                            provider.unbindAll()
                            provider.bindToLifecycle(lifecycleOwner, selector, preview, vc, imageAnalysis)
                        } catch (_: Exception) {
                            // Fallback cleanly if device does not support 3 concurrent streams
                            try {
                                provider.unbindAll()
                                provider.bindToLifecycle(lifecycleOwner, selector, preview, vc)
                            } catch (_: Exception) {
                                try {
                                    provider.unbindAll()
                                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, vc)
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }, mainExecutor)

                    onDispose {
                        activeRecording?.stop()
                        boundProvider?.unbindAll()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black)
                ) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )

                    PoseSkeletonOverlay(
                        landmarks = liveCoachOutput.landmarks,
                        status = liveCoachOutput.status,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Live posture guidance indicator pill
                    val dotColor = when (liveCoachOutput.status) {
                        PostureFeedbackStatus.GOOD -> Color(0xFF2FA86B)
                        PostureFeedbackStatus.SLIGHT_CORRECTION -> Color(0xFFE89A2C)
                        PostureFeedbackStatus.NEEDS_ATTENTION -> Color(0xFFD94A4A)
                        PostureFeedbackStatus.NEUTRAL -> Color(0xFFEADBC8)
                    }
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp),
                        color = Color.Black.copy(alpha = 0.64f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(dotColor, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = liveCoachOutput.statusMessage,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    if (isRecording) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp),
                            color = Color(0xFFB42318),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(Color.White, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                val m = recordingSeconds / 60
                                val s = recordingSeconds % 60
                                Text(
                                    text = "%02d:%02d".format(m, s),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    if (countdown > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = countdown.toString(),
                                color = IvoryCard,
                                fontSize = 72.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp),
                        color = Color.Black.copy(alpha = 0.60f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (isVoiceCoachMuted) {
                                "Voice guide muted • Full posture in view"
                            } else {
                                "Voice guide active • Full posture in view"
                            },
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                // Play Thalam & Sollukattu Card
                BharatanatyamCard(borderColor = extra.goldAccent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = extra.goldAccent
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Play Thalam & Sollukattu",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (audioState.enabled) {
                                        "Starts when recording begins"
                                    } else {
                                        "Audio off"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = audioState.enabled,
                            onCheckedChange = { checked ->
                                audioState = audioState.copy(enabled = checked)
                                if (!checked) {
                                    audioController.stopAndReset()
                                } else if (isRecording) {
                                    audioController.playOrResume()
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = IvoryCard,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }

                    if (audioState.enabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (audioState.isPlaying) {
                                        audioController.pause()
                                    } else {
                                        audioController.playOrResume()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (audioState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (audioState.isPlaying) "Pause" else "Play")
                            }
                            OutlinedButton(
                                onClick = { audioController.restart() },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Replay,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Restart")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Volume",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Slider(
                                value = audioState.volume,
                                onValueChange = { v ->
                                    val updated = audioState.withClampedVolume(v)
                                    audioState = updated
                                    audioController.setVolume(updated.volume)
                                },
                                modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = extra.goldAccent
                                )
                            )
                        }
                    }
                }

                if (!hasAudioPermission) {
                    OutlinedButton(
                        onClick = {
                            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Allow Microphone for Recording Audio")
                    }
                }

                if (!isRecording && countdown == 0) {
                    Button(
                        onClick = {
                            audioController.pause()
                            voiceSpeaker.stop()
                            countdown = 3
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.FiberManualRecord, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start Recording")
                    }
                } else if (isRecording) {
                    Button(
                        onClick = {
                            audioController.stopAndReset()
                            voiceSpeaker.stop()
                            activeRecording?.stop()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB42318)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Stop Recording")
                    }
                }
            } else {
                val file = recordedFile!!
                val playbackPlayer = remember(file) {
                    ExoPlayer.Builder(context).build().apply {
                        setMediaItem(MediaItem.fromUri(file.toURI().toString()))
                        prepare()
                        playWhenReady = false
                    }
                }
                DisposableEffect(playbackPlayer) {
                    onDispose { playbackPlayer.release() }
                }

                BharatanatyamCard(borderColor = extra.goldAccent) {
                    Text("Review Your Recording", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = playbackPlayer
                                useController = true
                            }
                        },
                        update = { it.player = playbackPlayer },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(3f / 4f)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }

                if (errorMessage != null) {
                    BharatanatyamCard(
                        containerColor = extra.retryContainer,
                        borderColor = extra.retryColor
                    ) {
                        Text(errorMessage, color = extra.retryColor, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (isEvaluating) {
                    BharatanatyamCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            Column {
                                Text("Reviewing your practice...", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Preparing your feedback and stars.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                playbackPlayer.pause()
                                file.delete()
                                recordedFile = null
                                coachingEvaluator.reset()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Replay, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Practise Again")
                        }
                        Button(
                            onClick = {
                                playbackPlayer.pause()
                                onSubmitVideo(file)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Submit Practice")
                        }
                    }
                }
            }
        }
    }
}
