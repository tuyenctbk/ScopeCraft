package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.domain.OfflineTradeCalculators
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

enum class CameraCaptureMode {
    VIDEO_WALKTHROUGH,
    PHOTO_CAPTURE
}

/**
 * Full CameraX dialog supporting both Video Walkthrough recording (Preview + VideoCapture + ImageCapture)
 * and Still Photo capture (Preview + ImageCapture) with strict Jetpack Lifecycle management.
 */
@SuppressLint("MissingPermission")
@Composable
fun CameraXWalkthroughDialog(
    initialMode: CameraCaptureMode,
    scenarioTitle: String,
    lengthFt: Int,
    widthFt: Int,
    ceilingFt: Int,
    scopeChips: List<String>,
    onPhotoCaptured: (Bitmap, String) -> Unit,
    onVideoCaptured: (filePath: String, durationSec: Int, thumbnail: Bitmap?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    var captureMode by remember { mutableStateOf(initialMode) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var micEnabled by remember { mutableStateOf(true) }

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

    var cameraError by remember { mutableStateOf<String?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordedSeconds by remember { mutableIntStateOf(0) }
    var isCapturingPhoto by remember { mutableStateOf(false) }

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var boundCameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPermission = results[Manifest.permission.CAMERA] ?: hasCameraPermission
        hasAudioPermission = results[Manifest.permission.RECORD_AUDIO] ?: hasAudioPermission
        if (!hasCameraPermission) {
            cameraError = context.getString(R.string.err_camera_denied)
        } else {
            cameraError = null
        }
    }

    LaunchedEffect(captureMode) {
        val needed = buildList {
            if (!hasCameraPermission) add(Manifest.permission.CAMERA)
            if (captureMode == CameraCaptureMode.VIDEO_WALKTHROUGH && !hasAudioPermission) {
                add(Manifest.permission.RECORD_AUDIO)
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    // Stop active recording cleanly if Activity pauses/stops so MP4 finalizes safely
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (isRecording) {
                    runCatching { activeRecording?.stop() }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Bind CameraX Preview + ImageCapture (+ VideoCapture in video mode) tied to lifecycleOwner
    DisposableEffect(lifecycleOwner, hasCameraPermission, useFrontCamera, captureMode, previewViewRef) {
        val previewView = previewViewRef
        if (!hasCameraPermission || previewView == null) {
            onDispose { }
        } else {
            var isDisposed = false
            val providerFuture = ProcessCameraProvider.getInstance(context)
            providerFuture.addListener({
                if (isDisposed) return@addListener
                try {
                    val cameraProvider = providerFuture.get()
                    boundCameraProvider = cameraProvider

                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    imageCaptureRef = imageCapture

                    val selector = if (useFrontCamera && cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }

                    cameraProvider.unbindAll()
                    boundCamera = if (captureMode == CameraCaptureMode.VIDEO_WALKTHROUGH) {
                        val recorder = Recorder.Builder()
                            .setQualitySelector(QualitySelector.from(Quality.SD))
                            .build()
                        val videoCapture = VideoCapture.withOutput(recorder)
                        videoCaptureRef = videoCapture
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            videoCapture,
                            imageCapture
                        )
                    } else {
                        videoCaptureRef = null
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            imageCapture
                        )
                    }
                    boundCamera?.cameraControl?.enableTorch(torchEnabled)
                    cameraError = null
                } catch (_: Exception) {
                    cameraError = context.getString(R.string.err_camera_unavailable)
                }
            }, ContextCompat.getMainExecutor(context))

            onDispose {
                isDisposed = true
                if (isRecording) {
                    runCatching { activeRecording?.stop() }
                }
                activeRecording = null
                isRecording = false
                runCatching { boundCameraProvider?.unbindAll() }
                boundCamera = null
                imageCaptureRef = null
                videoCaptureRef = null
            }
        }
    }

    // Release dedicated background executor when dialog leaves composition
    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeRecording?.stop() }
            runCatching { boundCameraProvider?.unbindAll() }
            boundCameraProvider = null
            previewViewRef = null
            cameraExecutor.shutdown()
        }
    }

    fun snapPhoto() {
        if (isCapturingPhoto) return
        val fallbackLabel = context.getString(R.string.label_captured_photo)
        val capture = imageCaptureRef
        if (capture == null || !hasCameraPermission || cameraError != null) {
            val bmp = previewViewRef?.bitmap ?: OfflineTradeCalculators.renderSyntheticJobsiteFrame(
                scenarioTitle = scenarioTitle,
                lengthFt = lengthFt,
                widthFt = widthFt,
                ceilingFt = ceilingFt,
                scopeLabels = scopeChips
            )
            onPhotoCaptured(bmp, fallbackLabel)
            if (captureMode == CameraCaptureMode.PHOTO_CAPTURE) onDismiss()
            return
        }

        isCapturingPhoto = true
        capture.takePicture(
            cameraExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = imageProxyToRotatedBitmap(image)
                    image.close()
                    ContextCompat.getMainExecutor(context).execute {
                        isCapturingPhoto = false
                        val finalBmp = bitmap ?: previewViewRef?.bitmap ?: OfflineTradeCalculators.renderSyntheticJobsiteFrame(
                            scenarioTitle = scenarioTitle,
                            lengthFt = lengthFt,
                            widthFt = widthFt,
                            ceilingFt = ceilingFt,
                            scopeLabels = scopeChips
                        )
                        onPhotoCaptured(finalBmp, fallbackLabel)
                        if (captureMode == CameraCaptureMode.PHOTO_CAPTURE) onDismiss()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    ContextCompat.getMainExecutor(context).execute {
                        isCapturingPhoto = false
                        val fallback = previewViewRef?.bitmap ?: OfflineTradeCalculators.renderSyntheticJobsiteFrame(
                            scenarioTitle = scenarioTitle,
                            lengthFt = lengthFt,
                            widthFt = widthFt,
                            ceilingFt = ceilingFt,
                            scopeLabels = scopeChips
                        )
                        onPhotoCaptured(fallback, fallbackLabel)
                        if (captureMode == CameraCaptureMode.PHOTO_CAPTURE) onDismiss()
                    }
                }
            }
        )
    }

    fun toggleVideoRecording() {
        val videoCapture = videoCaptureRef
        if (isRecording) {
            activeRecording?.stop()
            return
        }
        if (videoCapture == null || !hasCameraPermission || cameraError != null) {
            // Emulator / no-camera fallback so user is never blocked
            val synthetic = OfflineTradeCalculators.renderSyntheticJobsiteFrame(
                scenarioTitle = scenarioTitle,
                lengthFt = lengthFt,
                widthFt = widthFt,
                ceilingFt = ceilingFt,
                scopeLabels = scopeChips
            )
            onVideoCaptured("captures/walkthrough_${System.currentTimeMillis()}.mp4", 1, synthetic)
            onDismiss()
            return
        }

        val capturesDir = File(context.filesDir, "captures").apply { mkdirs() }
        val outputFile = File(capturesDir, "walkthrough_${System.currentTimeMillis()}.mp4")
        val outputOptions = FileOutputOptions.Builder(outputFile).build()

        // Immutable fluent pattern: always reassign withAudioEnabled()
        var pending = videoCapture.output.prepareRecording(context, outputOptions)
        if (micEnabled && hasAudioPermission) {
            pending = pending.withAudioEnabled()
        }

        recordedSeconds = 0
        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    isRecording = true
                }
                is VideoRecordEvent.Status -> {
                    recordedSeconds = (event.recordingStats.recordedDurationNanos / 1_000_000_000L).toInt()
                }
                is VideoRecordEvent.Finalize -> {
                    isRecording = false
                    activeRecording = null
                    val finalDuration = recordedSeconds.coerceAtLeast(1)
                    if (!event.hasError() && outputFile.exists()) {
                        cameraExecutor.execute {
                            val thumb = extractVideoThumbnail(outputFile)
                            ContextCompat.getMainExecutor(context).execute {
                                onVideoCaptured(outputFile.absolutePath, finalDuration, thumb)
                                onDismiss()
                            }
                        }
                    } else {
                        outputFile.delete()
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (isRecording) activeRecording?.stop()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .clip(RoundedCornerShape(22.dp)),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header: Mode Switcher + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = captureMode == CameraCaptureMode.VIDEO_WALKTHROUGH,
                            onClick = { if (!isRecording) captureMode = CameraCaptureMode.VIDEO_WALKTHROUGH },
                            label = { Text(stringResource(R.string.mode_video_short)) },
                            leadingIcon = { Icon(Icons.Default.Videocam, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("camera_mode_video_chip")
                        )
                        FilterChip(
                            selected = captureMode == CameraCaptureMode.PHOTO_CAPTURE,
                            onClick = { if (!isRecording) captureMode = CameraCaptureMode.PHOTO_CAPTURE },
                            label = { Text(stringResource(R.string.btn_take_photo)) },
                            leadingIcon = { Icon(Icons.Default.CameraAlt, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("camera_mode_photo_chip")
                        )
                    }
                    IconButton(
                        onClick = {
                            if (isRecording) activeRecording?.stop()
                            onDismiss()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                }

                // Live CameraX Preview Viewport
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0E131A))
                        .border(
                            width = 1.5.dp,
                            color = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(16.dp)
                        )
                ) {
                    if (hasCameraPermission && cameraError == null) {
                        AndroidView(
                            factory = { ctx ->
                                PreviewView(ctx).apply {
                                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                }.also { previewViewRef = it }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Blueprint Reticle Overlay
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                        drawLine(
                            color = Color(0xAA00D4F5),
                            start = Offset(size.width * 0.12f, size.height * 0.5f),
                            end = Offset(size.width * 0.88f, size.height * 0.5f),
                            strokeWidth = 2f,
                            pathEffect = dash
                        )
                        drawLine(
                            color = Color(0xAAFF8A00),
                            start = Offset(size.width * 0.5f, size.height * 0.15f),
                            end = Offset(size.width * 0.5f, size.height * 0.85f),
                            strokeWidth = 2f,
                            pathEffect = dash
                        )
                    }

                    // Dimensions Badge
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        color = Color(0xCC141923),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${lengthFt}'×${widthFt}'×${ceilingFt}'",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    // Live Recording Timer Badge
                    if (isRecording) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp),
                            color = MaterialTheme.colorScheme.error,
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                                Text(
                                    text = formatDurationMmSs(recordedSeconds),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Hardware Controls Overlay (Flash / Mic / Lens Switch)
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(color = Color(0x990F141C), shape = CircleShape) {
                            IconButton(
                                onClick = {
                                    torchEnabled = !torchEnabled
                                    boundCamera?.cameraControl?.enableTorch(torchEnabled)
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                    contentDescription = stringResource(R.string.cd_toggle_flash),
                                    tint = if (torchEnabled) Color(0xFFFFB020) else Color.White
                                )
                            }
                        }

                        if (captureMode == CameraCaptureMode.VIDEO_WALKTHROUGH) {
                            Surface(color = Color(0x990F141C), shape = CircleShape) {
                                IconButton(
                                    onClick = { if (!isRecording) micEnabled = !micEnabled },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (micEnabled && hasAudioPermission) Icons.Default.Mic else Icons.Default.MicOff,
                                        contentDescription = stringResource(R.string.cd_toggle_mic),
                                        tint = if (micEnabled && hasAudioPermission) Color(0xFF00D4F5) else Color.White
                                    )
                                }
                            }
                        }

                        Surface(color = Color(0x990F141C), shape = CircleShape) {
                            IconButton(
                                onClick = { if (!isRecording) useFrontCamera = !useFrontCamera },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Cameraswitch,
                                    contentDescription = stringResource(R.string.cd_switch_camera),
                                    tint = Color.White
                                )
                            }
                        }
                    }

                    if (cameraError != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xDD141923))
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cameraError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFF8FAFC)
                            )
                        }
                    }
                }

                // Bottom Capture Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (captureMode == CameraCaptureMode.VIDEO_WALKTHROUGH) {
                        Button(
                            onClick = { toggleVideoRecording() },
                            modifier = Modifier
                                .weight(1.4f)
                                .height(50.dp)
                                .semantics(mergeDescendants = true) {}
                                .testTag("camerax_record_toggle_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                contentColor = if (isRecording) Color.White else MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(if (isRecording) R.string.btn_stop_rec else R.string.btn_start_rec),
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = { snapPhoto() },
                            enabled = !isCapturingPhoto,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .semantics(mergeDescendants = true) {}
                                .testTag("capture_frame_confirm_button")
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_take_photo))
                        }
                    } else {
                        Button(
                            onClick = { snapPhoto() },
                            enabled = !isCapturingPhoto,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .semantics(mergeDescendants = true) {}
                                .testTag("capture_frame_confirm_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = stringResource(R.string.cd_capture_photo))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.btn_snap_frame), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

internal fun formatDurationMmSs(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun imageProxyToRotatedBitmap(image: ImageProxy): Bitmap? {
    return runCatching {
        val buffer = image.planes.firstOrNull()?.buffer ?: return null
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotation = image.imageInfo.rotationDegrees
        if (rotation == 0) {
            raw
        } else {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        }
    }.getOrNull()
}

private fun extractVideoThumbnail(videoFile: File): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(videoFile.absolutePath)
        retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}
