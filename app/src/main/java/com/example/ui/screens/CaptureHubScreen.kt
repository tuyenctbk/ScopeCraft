package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.UsageQuotaSnapshot
import com.example.data.CaptureTier
import com.example.data.ContractorProfileEntity
import com.example.data.DEFAULT_ROOM_PRESETS
import com.example.data.DimensionSource
import com.example.data.JOBSITE_SCOPE_CHIPS
import com.example.data.QuoteEntity
import com.example.data.QuoteStatus
import com.example.data.TradeTemplateType
import com.example.domain.DEMO_WALKTHROUGH_SCENARIOS
import com.example.engagement.SuggestionDecisionEngine
import com.example.ui.AiGenerationState
import com.example.ui.CaptureDraftState
import com.example.ui.ScopeCraftViewModel
import com.example.ui.components.AiFallbackErrorBanner
import com.example.ui.components.AiProgressScannerCard
import com.example.ui.components.ArCornerTapMeasureDialog
import com.example.ui.components.CameraCaptureMode
import com.example.ui.components.CameraXWalkthroughDialog
import com.example.ui.components.EcoLiteSoftNudgeBanner
import com.example.ui.components.HomeDonationCompactBanner
import com.example.ui.components.SmartQuotaRecoveryCard
import com.example.ui.components.formatDurationMmSs
import com.example.ui.labelRes
import com.example.ui.scopeChipLabelRes
import com.example.ui.shortLabelRes
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaptureHubScreen(
    draft: CaptureDraftState,
    profile: ContractorProfileEntity,
    quota: UsageQuotaSnapshot,
    allQuotes: List<QuoteEntity>,
    aiState: AiGenerationState,
    viewModel: ScopeCraftViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val pendingWalkthroughs by viewModel.pendingOfflineWalkthroughs.collectAsStateWithLifecycle()
    val backgroundSyncState by viewModel.backgroundSyncState.collectAsStateWithLifecycle()
    val suggestionState by viewModel.suggestionState.collectAsStateWithLifecycle()
    val showDonationBanner = remember(suggestionState) {
        SuggestionDecisionEngine.shouldShowDonationBanner(
            state = suggestionState,
            nowMs = System.currentTimeMillis()
        )
    }

    var activeCameraMode by remember { mutableStateOf<CameraCaptureMode?>(null) }
    var showArMeasureDialog by remember { mutableStateOf(false) }
    var expandClientInfo by remember { mutableStateOf(false) }
    var voiceStatusHint by remember { mutableStateOf<String?>(null) }

    val statusPulseTransition = rememberInfiniteTransition(label = "hero_status_pulse")
    val statusDotScale by statusPulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "status_dot_scale"
    )

    val hasSyncBanner = pendingWalkthroughs.isNotEmpty() || backgroundSyncState.isRunning
    val hasSoftNudge = !profile.simulateOfflineDeadZone && (quota.isNearSoftLimit || quota.ecoLiteMode)
    val hasAiStatusBanner = aiState is AiGenerationState.Loading ||
        aiState is AiGenerationState.QuotaRecovery ||
        aiState is AiGenerationState.Error
    val dimensionsCardIndex = 1 +
        (if (showDonationBanner) 1 else 0) +
        (if (hasSyncBanner) 1 else 0) +
        (if (hasSoftNudge) 1 else 0) +
        (if (hasAiStatusBanner) 1 else 0) +
        2 // Capture buttons + Presets strip

    // Play Policy Compliant Zero-Permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()?.let { bitmap ->
                viewModel.addCapturedPhotoBitmap(bitmap, context.getString(R.string.label_gallery_photo))
            }
        }
    }

    // Native Android Voice Dictation for Photos + Voice / Walkthrough Narration
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.appendVoiceDictation(spoken)
                voiceStatusHint = context.getString(R.string.hint_voice_note_added)
            }
        }
    }

    // Lifecycle-managed CameraX Dialog for both Video Walkthrough & Photo Capture
    activeCameraMode?.let { mode ->
        CameraXWalkthroughDialog(
            initialMode = mode,
            scenarioTitle = draft.title,
            lengthFt = draft.lengthFt,
            widthFt = draft.widthFt,
            ceilingFt = draft.ceilingHeightFt,
            scopeChips = draft.selectedScopeChips,
            onPhotoCaptured = { bmp, label ->
                viewModel.addCapturedPhotoBitmap(bmp, label)
            },
            onVideoCaptured = { path, durationSec, thumb ->
                viewModel.recordWalkthroughVideo(path, durationSec, thumb)
            },
            onDismiss = { activeCameraMode = null }
        )
    }

    if (showArMeasureDialog) {
        ArCornerTapMeasureDialog(
            initialLengthFt = draft.lengthFt,
            initialWidthFt = draft.widthFt,
            onMeasured = { measuredL, measuredW ->
                viewModel.recordArTapMeasurement(measuredL, measuredW)
            },
            onDismiss = { showArMeasureDialog = false }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Compact Blueprint Hero Header (minimal text: status + quota + title)
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            RoundedCornerShape(20.dp)
                        )
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_scopecraft_hero_1795755665484),
                            contentDescription = stringResource(R.string.cd_hero_banner),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color(0xAA0F141C), Color(0xE00F141C))
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = if (profile.simulateOfflineDeadZone) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                                    } else {
                                        Color(0xCC082E22)
                                    },
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .scale(if (profile.simulateOfflineDeadZone) 1f else statusDotScale)
                                                .clip(CircleShape)
                                                .background(
                                                    if (profile.simulateOfflineDeadZone) Color.White else Color(0xFF10B981)
                                                )
                                        )
                                        Text(
                                            text = when {
                                                profile.simulateOfflineDeadZone -> stringResource(R.string.status_offline)
                                                quota.ecoLiteMode -> stringResource(R.string.status_eco_lite_pill)
                                                else -> stringResource(R.string.status_ai_ready)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }

                                Surface(
                                    color = Color(0xCC3B2305),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .clickable { viewModel.openProUpgradeDialog() }
                                        .testTag("quota_status_pill")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.WorkspacePremium,
                                            contentDescription = stringResource(R.string.cd_plan_quota),
                                            tint = Color(0xFFFF8A00),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = when {
                                                quota.isProActive -> stringResource(R.string.plan_pro)
                                                quota.hasByokKey -> stringResource(R.string.plan_byok)
                                                else -> stringResource(
                                                    R.string.quota_left_format,
                                                    quota.remainingCredits,
                                                    quota.effectiveDailyLimit
                                                )
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFFFDDB8)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = stringResource(R.string.hero_title),
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 1a-0. Home Screen Compact Donation Banner (3+ ops, 3+ launches, 2+ days; X silences 14 days)
            if (showDonationBanner) {
                item {
                    HomeDonationCompactBanner(
                        onSupportClick = { viewModel.openDonationDialog("home_banner") },
                        onDismiss = { viewModel.dismissDonationBanner() }
                    )
                }
            }

            // 1a. Offline-First Background Sync Queue Banner (WorkManager)
            if (pendingWalkthroughs.isNotEmpty() || backgroundSyncState.isRunning) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
                                RoundedCornerShape(14.dp)
                            )
                            .testTag("pending_walkthrough_sync_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (backgroundSyncState.isRunning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.CloudSync,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = when {
                                        backgroundSyncState.isRunning && backgroundSyncState.totalCount > 0 ->
                                            stringResource(
                                                R.string.sync_running_progress_format,
                                                backgroundSyncState.syncedCount,
                                                backgroundSyncState.totalCount
                                            )
                                        backgroundSyncState.isRunning ->
                                            stringResource(R.string.sync_running_label)
                                        else ->
                                            stringResource(R.string.sync_pending_format, pendingWalkthroughs.size)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!backgroundSyncState.isRunning) {
                                TextButton(
                                    onClick = { viewModel.triggerBackgroundSyncNow() },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("bg_sync_now_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.btn_sync_now),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 1b. Soft Quota Nudge Banner (only when >=80% or Eco Lite active)
            if (!profile.simulateOfflineDeadZone && (quota.isNearSoftLimit || quota.ecoLiteMode)) {
                item {
                    EcoLiteSoftNudgeBanner(
                        quota = quota,
                        onSwitchToEcoLite = { viewModel.toggleEcoLiteMode(true) },
                        onOpenQuotaSheet = { viewModel.openProUpgradeDialog() }
                    )
                }
            }

            // 2. Live AI Progress, Quota Recovery, or Fallback Banner
            if (aiState is AiGenerationState.Loading) {
                item { AiProgressScannerCard(stageMessage = aiState.stageMessage.resolve(context)) }
            } else if (aiState is AiGenerationState.QuotaRecovery) {
                item {
                    SmartQuotaRecoveryCard(
                        reason = aiState.reason.resolve(context),
                        canRetryEcoLite = aiState.canRetryEcoLite,
                        quota = quota,
                        onClaimGraceCredits = { viewModel.claimGraceCredits() },
                        onRetryEcoLite = { viewModel.generateLightTextOnlyFallbackEstimate() },
                        onBuildOfflineNow = { viewModel.generateOfflineDeterministicEstimate(false) },
                        onQueueWalkthrough = { viewModel.generateOfflineDeterministicEstimate(true) },
                        onOpenUpgradeSheet = { viewModel.openProUpgradeDialog() },
                        onDismiss = { viewModel.dismissAiError() }
                    )
                }
            } else if (aiState is AiGenerationState.Error) {
                item {
                    AiFallbackErrorBanner(
                        errorMessage = aiState.message.resolve(context),
                        canRetryTextFallback = aiState.canRetryTextFallback,
                        onRetryLightTextAi = { viewModel.generateLightTextOnlyFallbackEstimate() },
                        onRunOfflineCalculator = { viewModel.generateOfflineDeterministicEstimate(false) },
                        onQueueOffline = { viewModel.generateOfflineDeterministicEstimate(true) },
                        onDismiss = { viewModel.dismissAiError() }
                    )
                }
            }

            // 3. 3-Button Capture UI: Record Walkthrough, Photos + Voice, Manual Template
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CaptureActionTile(
                            icon = Icons.Default.Videocam,
                            label = stringResource(R.string.capture_record_walkthrough),
                            selected = draft.captureTier == CaptureTier.VIDEO_WALKTHROUGH,
                            accentPrimary = true,
                            testTag = "capture_btn_record_walkthrough",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.updateCaptureTier(CaptureTier.VIDEO_WALKTHROUGH)
                                activeCameraMode = CameraCaptureMode.VIDEO_WALKTHROUGH
                            },
                            modifier = Modifier.weight(1f)
                        )

                        CaptureActionTile(
                            icon = Icons.Default.AddAPhoto,
                            label = stringResource(R.string.mode_truck_photos_voice),
                            selected = draft.captureTier == CaptureTier.TRUCK_MODE_PHOTOS,
                            accentPrimary = false,
                            testTag = "capture_btn_photos_voice",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.updateCaptureTier(CaptureTier.TRUCK_MODE_PHOTOS)
                                activeCameraMode = CameraCaptureMode.PHOTO_CAPTURE
                            },
                            modifier = Modifier.weight(1f)
                        )

                        CaptureActionTile(
                            icon = Icons.Default.Tune,
                            label = stringResource(R.string.capture_manual_template),
                            selected = draft.captureTier == CaptureTier.OFFLINE_CALCULATOR,
                            accentPrimary = false,
                            testTag = "capture_btn_manual_template",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.updateCaptureTier(CaptureTier.OFFLINE_CALCULATOR)
                                scope.launch { listState.animateScrollToItem(index = dimensionsCardIndex) }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Compact Media & Voice Utility Strip
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(0.92f)
                                        .height(48.dp)
                                        .testTag("pick_gallery_photo_button"),
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    )
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.btn_photos),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = { showArMeasureDialog = true },
                                    modifier = Modifier
                                        .weight(1.04f)
                                        .height(48.dp)
                                        .testTag("open_ar_measure_button"),
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    )
                                ) {
                                    Icon(
                                        Icons.Default.Straighten,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.btn_ar_measure),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                                            putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.speech_prompt))
                                        }
                                        try {
                                            speechLauncher.launch(intent)
                                        } catch (_: Exception) {
                                            voiceStatusHint = context.getString(R.string.hint_speech_unavailable)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1.04f)
                                        .height(48.dp)
                                        .testTag("record_voice_memo_button"),
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    )
                                ) {
                                    Icon(
                                        Icons.Default.Mic,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.btn_voice_memo),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Recorded Video & Frame Count Pill Row
                            if (draft.recordedVideoPath != null || draft.capturedFrameLabels.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (draft.recordedVideoPath != null) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Videocam,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = stringResource(
                                                        R.string.video_saved_format,
                                                        formatDurationMmSs(draft.recordedVideoDurationSec)
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = stringResource(R.string.frames_count_format, draft.capturedFrameLabels.size),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }

                            if (voiceStatusHint != null) {
                                Text(
                                    text = voiceStatusHint.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }

                            if (draft.capturedBitmaps.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    draft.capturedBitmaps.forEachIndexed { idx, bmp ->
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = stringResource(R.string.cd_captured_frame_format, idx + 1),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(width = 104.dp, height = 64.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .border(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f),
                                                    RoundedCornerShape(10.dp)
                                                )
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = draft.voiceTranscript,
                                onValueChange = { viewModel.updateVoiceTranscript(it) },
                                label = { Text(stringResource(R.string.label_voice_notes)) },
                                minLines = 2,
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("voice_transcript_input")
                            )
                        }
                    }
                }
            }

            // 4. Quick Presets Strip
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DEMO_WALKTHROUGH_SCENARIOS.forEach { scenario ->
                        val isSelected = draft.title == scenario.title
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.loadWalkthroughScenario(scenario)
                            },
                            label = { Text(stringResource(scenario.tradeType.shortLabelRes())) },
                            leadingIcon = if (isSelected) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }

            // 5. Room Dimensions (Presets & Steppers)
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.label_room_dimensions),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Surface(
                                color = if (draft.dimensionSource.isEstimated) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = stringResource(draft.dimensionSource.labelRes()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (draft.dimensionSource.isEstimated) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DEFAULT_ROOM_PRESETS.forEach { preset ->
                                val active = draft.lengthFt == preset.lengthFt &&
                                    draft.widthFt == preset.widthFt &&
                                    draft.ceilingHeightFt == preset.ceilingFt
                                FilterChip(
                                    selected = active,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.applyDraftRoomPreset(preset)
                                    },
                                    label = { Text(preset.labelRes()?.let { stringResource(it) } ?: preset.label) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CompactDimensionStepper(
                                label = stringResource(R.string.dim_length),
                                valueFt = draft.lengthFt,
                                onStep = { delta ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.updateDraftDimensions(
                                        draft.lengthFt + delta,
                                        draft.widthFt,
                                        draft.ceilingHeightFt,
                                        DimensionSource.MANUAL_STEPPER
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            CompactDimensionStepper(
                                label = stringResource(R.string.dim_width),
                                valueFt = draft.widthFt,
                                onStep = { delta ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.updateDraftDimensions(
                                        draft.lengthFt,
                                        draft.widthFt + delta,
                                        draft.ceilingHeightFt,
                                        DimensionSource.MANUAL_STEPPER
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            CompactDimensionStepper(
                                label = stringResource(R.string.dim_ceiling),
                                valueFt = draft.ceilingHeightFt,
                                onStep = { delta ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.updateDraftDimensions(
                                        draft.lengthFt,
                                        draft.widthFt,
                                        draft.ceilingHeightFt + delta,
                                        DimensionSource.MANUAL_STEPPER
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val wallSqFt = (2 * (draft.lengthFt + draft.widthFt) * draft.ceilingHeightFt - 35).coerceAtLeast(40)
                        val floorSqFt = draft.lengthFt * draft.widthFt
                        val perimLf = 2 * (draft.lengthFt + draft.widthFt)
                        Text(
                            text = stringResource(R.string.dim_summary_format, wallSqFt, floorSqFt, perimLf),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 6. Trade & Scope Chips
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.section_scope),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TradeTemplateType.entries.forEach { trade ->
                                FilterChip(
                                    selected = draft.tradeType == trade,
                                    onClick = { viewModel.updateTradeTemplate(trade) },
                                    label = { Text(stringResource(trade.shortLabelRes())) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            JOBSITE_SCOPE_CHIPS.forEach { chip ->
                                val isSelected = chip.id in draft.selectedScopeChips
                                val chipLabel = scopeChipLabelRes(chip.id)?.let { stringResource(it) } ?: chip.label
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.toggleDraftScopeChip(chip.id)
                                    },
                                    label = { Text(chipLabel, style = MaterialTheme.typography.bodySmall) },
                                    leadingIcon = if (isSelected) {
                                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }

            // 7. Collapsible Client & Project Info
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expandClientInfo = !expandClientInfo },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.section_client_job),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${draft.clientName} • ${draft.title}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = if (expandClientInfo) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = stringResource(R.string.cd_toggle_client_details)
                            )
                        }
                        AnimatedVisibility(visible = expandClientInfo) {
                            Column(
                                modifier = Modifier.padding(top = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = draft.title,
                                    onValueChange = {
                                        viewModel.updateDraftClientDetails(it, draft.clientName, draft.clientPhone, draft.jobAddress)
                                    },
                                    label = { Text(stringResource(R.string.label_job_title)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = draft.clientName,
                                    onValueChange = {
                                        viewModel.updateDraftClientDetails(draft.title, it, draft.clientPhone, draft.jobAddress)
                                    },
                                    label = { Text(stringResource(R.string.label_client)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = draft.clientPhone,
                                        onValueChange = {
                                            viewModel.updateDraftClientDetails(draft.title, draft.clientName, it, draft.jobAddress)
                                        },
                                        label = { Text(stringResource(R.string.label_phone)) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = draft.jobAddress,
                                        onValueChange = {
                                            viewModel.updateDraftClientDetails(draft.title, draft.clientName, draft.clientPhone, it)
                                        },
                                        label = { Text(stringResource(R.string.label_address)) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1.3f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 8. Primary Quote Action Cluster
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.generateMultimodalAiEstimate()
                        },
                        enabled = aiState !is AiGenerationState.Loading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("generate_ai_quote_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.btn_generate_ai_quote),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.generateOfflineDeterministicEstimate(queueForLaterSync = false)
                            },
                            modifier = Modifier
                                .weight(1.3f)
                                .height(48.dp)
                                .testTag("quick_offline_template_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.OfflineBolt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_offline_calc), maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.generateOfflineDeterministicEstimate(queueForLaterSync = true)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("queue_dead_zone_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_queue), maxLines = 1)
                        }
                    }
                }
            }

            // 9. Recent Quotes
            if (allQuotes.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.section_recent_quotes_format, allQuotes.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(allQuotes, key = { it.id }) { quote ->
                    val statusEnum = runCatching { QuoteStatus.valueOf(quote.status) }.getOrDefault(QuoteStatus.DRAFT)
                    Card(
                        onClick = { viewModel.selectQuoteForEditing(quote) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .testTag("saved_quote_card_${quote.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = quote.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${quote.clientName} • ${quote.lengthFt}'×${quote.widthFt}'",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = String.format(Locale.US, "$%,.2f", quote.grandTotal),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = when (statusEnum) {
                                        QuoteStatus.APPROVED -> MaterialTheme.colorScheme.tertiaryContainer
                                        QuoteStatus.QUEUED_OFFLINE -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = stringResource(statusEnum.labelRes()),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (statusEnum == QuoteStatus.QUEUED_OFFLINE) {
                                        TextButton(
                                            onClick = { viewModel.syncQueuedQuoteWithAi(quote) },
                                            modifier = Modifier.testTag("sync_queued_ai_${quote.id}")
                                        ) {
                                            Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(stringResource(R.string.btn_sync_ai))
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteQuote(quote.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = stringResource(R.string.cd_delete_quote),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun CaptureActionTile(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accentPrimary: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "capture_tile_scale"
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            selected && accentPrimary -> MaterialTheme.colorScheme.primary
            selected -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = tween(200),
        label = "capture_tile_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected && accentPrimary -> MaterialTheme.colorScheme.onPrimary
            selected -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(200),
        label = "capture_tile_fg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        },
        animationSpec = tween(200),
        label = "capture_tile_border"
    )

    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = modifier
            .height(92.dp)
            .scale(pressScale)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
            .semantics(mergeDescendants = true) {}
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (!selected && accentPrimary) MaterialTheme.colorScheme.primary else contentColor,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CompactDimensionStepper(
    label: String,
    valueFt: Int,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.border(
            1.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            RoundedCornerShape(12.dp)
        )
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = { onStep(-1) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(
                        Icons.Default.Remove,
                        contentDescription = stringResource(R.string.cd_decrease_format, label),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = "${valueFt}'",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
                IconButton(
                    onClick = { onStep(1) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = stringResource(R.string.cd_increase_format, label),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
