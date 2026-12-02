package com.example.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ai.AdvisorMessage
import com.example.ai.AdvisorQuickAction
import com.example.ai.AiCapabilityTier
import com.example.ai.AiFeatureType
import com.example.ai.AiModelConfig
import com.example.ai.ByokGeminiClient
import com.example.ai.FinishPreviewPreset
import com.example.ai.FinishPreviewStudio
import com.example.ai.FinishPreviewUiState
import com.example.ai.LocalScopeReflexEngine
import com.example.ai.RequestFingerprintCache
import com.example.ai.ScopeAdvisorUiState
import com.example.ai.SlidingContextWindow
import com.example.ai.UsageQuotaManager
import com.example.ai.UsageQuotaSnapshot
import com.example.billing.ProBillingManager
import com.example.billing.ProBillingState
import com.example.data.CaptureTier
import com.example.data.ContractorProfileEntity
import com.example.data.DEFAULT_SCOPE_EXCLUSIONS
import com.example.data.DimensionSource
import com.example.data.JOBSITE_SCOPE_CHIPS
import com.example.data.JobWalkthrough
import com.example.data.MaterialQualityTier
import com.example.data.PriceBookItemEntity
import com.example.data.QuoteEntity
import com.example.data.QuoteLineItem
import com.example.data.QuoteStatus
import com.example.data.RoomPreset
import com.example.data.ScopeCraftRepository
import com.example.data.TradeTemplateType
import com.example.data.WalkthroughStatus
import com.example.domain.DEMO_WALKTHROUGH_SCENARIOS
import com.example.domain.JobsiteWalkthroughScenario
import com.example.domain.OfflineTradeCalculators
import com.example.donation.DonationTipTier
import com.example.engagement.AppEventType
import com.example.engagement.AppUpdateChecker
import com.example.engagement.InAppSuggestionManager
import com.example.engagement.InAppSuggestionType
import com.example.engagement.LoggedAppEvent
import com.example.engagement.SuggestionRuntimeContext
import com.example.engagement.SuggestionStateSnapshot
import com.example.sync.WalkthroughSyncScheduler
import com.example.sync.WalkthroughSyncUiState
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private const val TAG = "ScopeCraftViewModel"

enum class AppScreen {
    CAPTURE_HUB,
    SANITY_CHECK_EDITOR,
    SEND_AND_CLOSE,
    PRICE_BOOK_SETTINGS,
    UPGRADE_TO_PRO
}

sealed interface AiGenerationState {
    data object Idle : AiGenerationState
    data class Loading(val stageMessage: UiText) : AiGenerationState
    data class Success(val quoteId: Long, val summary: String) : AiGenerationState
    data class Error(val message: UiText, val canRetryTextFallback: Boolean = true) : AiGenerationState
    data class QuotaRecovery(
        val reason: UiText,
        val isRateLimit: Boolean = false,
        val canRetryEcoLite: Boolean = true
    ) : AiGenerationState
}

data class CaptureDraftState(
    val title: String = "Guest Bedroom Wall Skim & Repaint",
    val clientName: String = "Elena Rostova",
    val clientPhone: String = "(512) 555-0182",
    val jobAddress: String = "2914 Barton Creek Blvd, Austin TX",
    val tradeType: TradeTemplateType = TradeTemplateType.INTERIOR_PAINT,
    val captureTier: CaptureTier = CaptureTier.VIDEO_WALKTHROUGH,
    val lengthFt: Int = 14,
    val widthFt: Int = 12,
    val ceilingHeightFt: Int = 8,
    val dimensionSource: DimensionSource = DimensionSource.AI_VISUAL_EST,
    val materialTier: MaterialQualityTier = MaterialQualityTier.STANDARD,
    val voiceTranscript: String = DEMO_WALKTHROUGH_SCENARIOS.first().transcript,
    val selectedScopeChips: List<String> = DEMO_WALKTHROUGH_SCENARIOS.first().scopeChips,
    val capturedFrameLabels: List<String> = DEMO_WALKTHROUGH_SCENARIOS.first().frameDescriptions,
    val capturedBitmaps: List<Bitmap> = emptyList(),
    val recordedVideoPath: String? = null,
    val recordedVideoDurationSec: Int = 0,
    val arCornerPointsCount: Int = 0
)

class ScopeCraftViewModel(
    applicationContext: Context,
    private val repository: ScopeCraftRepository,
    private val quotaManager: UsageQuotaManager,
    private val suggestionManager: InAppSuggestionManager
) : ViewModel() {

    private val appContext = applicationContext.applicationContext
    private val dedupCache = RequestFingerprintCache()

    private val billingManager = ProBillingManager(
        context = appContext,
        onProEntitlementChanged = { active -> applyBillingProEntitlement(active) },
        onCreditPackPurchased = { credits -> applyBillingCreditPack(credits) },
        onDonationCompleted = { productId -> handleDonationCompleted(productId) },
        onBillingFeedback = { uiText -> _statusBannerMessage.value = uiText }
    )

    val quotaState: StateFlow<UsageQuotaSnapshot> = quotaManager.quotaState
    val billingState: StateFlow<ProBillingState> = billingManager.billingState
    val backgroundSyncState: StateFlow<WalkthroughSyncUiState> =
        WalkthroughSyncScheduler.observeSyncState(appContext)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WalkthroughSyncUiState())
    val activeAutoPrompt: StateFlow<InAppSuggestionType?> = suggestionManager.activeSuggestion
    val suggestionState: StateFlow<SuggestionStateSnapshot> = suggestionManager.state
    val recentAppEvents: StateFlow<List<LoggedAppEvent>> = suggestionManager.recentEvents
    val activeMilestone: StateFlow<Int?> = suggestionManager.activeMilestone
    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()
    private var isSplashVisible: Boolean = true
    private var previousScreenBeforeUpgrade: AppScreen = AppScreen.CAPTURE_HUB

    // Define strict JSON Schema using Schema.obj (NEVER Schema.object)
    private val estimateResponseSchema = Schema.obj(
        properties = mapOf(
            "projectTitle" to Schema.string(description = "Concise residential job title"),
            "inferredLengthFt" to Schema.integer(description = "Room length in feet extracted from speech or 80-inch door scale"),
            "inferredWidthFt" to Schema.integer(description = "Room width in feet extracted from speech or visual scale"),
            "inferredCeilingFt" to Schema.integer(description = "Ceiling height in feet (typically 8, 9, or 10)"),
            "surfaceInspectionSummary" to Schema.string(description = "Technical summary of wall condition, cracks, stains, trim, and sq ft calculations"),
            "lineItems" to Schema.array(
                description = "List of material and labor line items required for the scope",
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Clear material or labor task name"),
                        "category" to Schema.enumeration(
                            values = listOf("MATERIAL", "LABOR"),
                            description = "MATERIAL or LABOR"
                        ),
                        "skuCode" to Schema.string(description = "Matching catalog SKU code if applicable, e.g., PNT-WALL-EGG, DRY-MUD-45G, TRM-BASE-MDF4, or LAB-TASK"),
                        "quantity" to Schema.double(description = "Numeric quantity of gallons, sheets, linear feet, or labor hours"),
                        "unit" to Schema.string(description = "Unit such as gal, sheet, bucket, lf, sqft, kit, or hrs"),
                        "unitPrice" to Schema.double(description = "Unit cost in USD"),
                        "notes" to Schema.string(description = "Brief calculation basis or surface prep detail")
                    )
                )
            ),
            "scopeExclusions" to Schema.array(
                description = "3 to 5 scope creep protection assumptions and exclusions",
                items = Schema.string()
            )
        )
    )

    // Lazy initialization of model-agnostic Tier 1 (Primary) & Tier 2 (Eco Lite) models
    private val primaryEstimateModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelConfig.PRIMARY_REASONING_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = estimateResponseSchema
            }
        )
    }

    private val economyLiteEstimateModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelConfig.ECONOMY_LITE_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = estimateResponseSchema
            }
        )
    }

    private val primaryAdvisorModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelConfig.PRIMARY_REASONING_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 512
                temperature = 0.35f
            }
        )
    }

    private val ecoLiteAdvisorModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelConfig.ECONOMY_LITE_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 512
                temperature = 0.35f
            }
        )
    }

    private val primaryImagePreviewModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelConfig.PRIMARY_IMAGE_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private val ecoLiteImagePreviewModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelConfig.ECONOMY_IMAGE_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    val allQuotes: StateFlow<List<QuoteEntity>> = repository.allQuotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allWalkthroughs: StateFlow<List<JobWalkthrough>> = repository.allWalkthroughs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingOfflineWalkthroughs: StateFlow<List<JobWalkthrough>> = repository.pendingOfflineWalkthroughs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val priceBook: StateFlow<List<PriceBookItemEntity>> = repository.priceBook
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val contractorProfile: StateFlow<ContractorProfileEntity> = repository.contractorProfile
        .map { it ?: ContractorProfileEntity() }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            ContractorProfileEntity()
        )

    private val _currentScreen = MutableStateFlow(AppScreen.CAPTURE_HUB)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _captureDraft = MutableStateFlow(CaptureDraftState())
    val captureDraft: StateFlow<CaptureDraftState> = _captureDraft.asStateFlow()

    private val _activeQuote = MutableStateFlow<QuoteEntity?>(null)
    val activeQuote: StateFlow<QuoteEntity?> = _activeQuote.asStateFlow()

    private val _aiState = MutableStateFlow<AiGenerationState>(AiGenerationState.Idle)
    val aiState: StateFlow<AiGenerationState> = _aiState.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<UiText?>(null)
    val statusBannerMessage: StateFlow<UiText?> = _statusBannerMessage.asStateFlow()

    private val uiPrefs = appContext.getSharedPreferences("scopecraft_ui_prefs", Context.MODE_PRIVATE)

    private val _isDarkTheme = MutableStateFlow(uiPrefs.getBoolean("is_dark_theme", true))
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _showProUpgradeDialog = MutableStateFlow(false)
    val showProUpgradeDialog: StateFlow<Boolean> = _showProUpgradeDialog.asStateFlow()

    private val _showDonationDialog = MutableStateFlow(false)
    val showDonationDialog: StateFlow<Boolean> = _showDonationDialog.asStateFlow()

    private val _advisorState = MutableStateFlow(ScopeAdvisorUiState())
    val advisorState: StateFlow<ScopeAdvisorUiState> = _advisorState.asStateFlow()

    private val _finishPreviewState = MutableStateFlow<FinishPreviewUiState>(FinishPreviewUiState.Idle)
    val finishPreviewState: StateFlow<FinishPreviewUiState> = _finishPreviewState.asStateFlow()

    init {
        suggestionManager.recordAppLaunch()
        billingManager.startConnection()
        WalkthroughSyncScheduler.schedulePeriodicSafetyNetSync(appContext)
        viewModelScope.launch {
            repository.ensureSeeded()
            val seededProfile = repository.getOrInitProfile()
            quotaManager.setProActive(seededProfile.isProSubscribed)
            allQuotes.collect { list ->
                val current = _activeQuote.value
                if (current == null && list.isNotEmpty()) {
                    _activeQuote.value = list.first()
                } else if (current != null) {
                    val refreshed = list.find { it.id == current.id }
                    _activeQuote.value = refreshed ?: list.firstOrNull()
                }
            }
        }
        viewModelScope.launch {
            repository.pendingOfflineWalkthroughs.collect { pending ->
                if (pending.isNotEmpty()) {
                    WalkthroughSyncScheduler.enqueuePendingSync(appContext, forceReplace = false)
                }
            }
        }
        viewModelScope.launch {
            // Wait for DataStore to hydrate before enforcing the 24h auto-update throttle
            runCatching {
                withTimeout(5_000L) {
                    suggestionManager.state.first { it.firstInstallMs > 0L || it.sessionCount > 0 }
                }
            }
            checkForAppUpdate(manual = false)
        }
    }

    override fun onCleared() {
        billingManager.release()
        super.onCleared()
    }

    fun refreshBillingOnResume() {
        billingManager.refreshOnResume()
    }

    private fun currentPromptContext(): SuggestionRuntimeContext {
        val quota = quotaState.value
        val profile = contractorProfile.value
        return SuggestionRuntimeContext(
            isSplashVisible = isSplashVisible,
            isAiBusy = _aiState.value is AiGenerationState.Loading,
            hasBlockingModalOpen = _showProUpgradeDialog.value ||
                _showDonationDialog.value ||
                suggestionManager.activeMilestone.value != null ||
                _currentScreen.value == AppScreen.UPGRADE_TO_PRO,
            isProOrByokActive = profile.isProSubscribed || quota.isProActive || quota.hasByokKey,
            isQuotaNearOrExhausted = quota.isNearSoftLimit || quota.isExhausted
        )
    }

    fun setSplashVisible(visible: Boolean) {
        isSplashVisible = visible
    }

    fun logEngagementEvent(type: AppEventType, detail: String = "") {
        suggestionManager.logEvent(type = type, detail = detail, runtime = currentPromptContext())
    }

    fun onAutoPromptAccepted(type: InAppSuggestionType) {
        suggestionManager.onSuggestionAccepted(type)
    }

    fun onAutoPromptDismissed(type: InAppSuggestionType) {
        suggestionManager.onSuggestionDismissed(type)
    }

    fun onAutoPromptNeverAsk(type: InAppSuggestionType) {
        suggestionManager.onSuggestionNeverAsk(type)
    }

    fun setAutoSuggestionsEnabled(enabled: Boolean) {
        suggestionManager.setAutoSuggestionsEnabled(enabled)
    }

    fun remainingSuggestionCooldownDays(): Int {
        return suggestionManager.remainingCooldownDaysNow()
    }

    fun checkForAppUpdate(manual: Boolean = false, onOpenPlayStore: (() -> Unit)? = null) {
        if (_isCheckingUpdate.value) return
        val now = System.currentTimeMillis()
        val lastCheck = suggestionState.value.lastUpdateCheckMs
        if (!manual && lastCheck > 0L && (now - lastCheck) < 86_400_000L) {
            return
        }
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            try {
                val result = AppUpdateChecker.checkLatestVersion(appContext)
                if (result.updateAvailable) {
                    suggestionManager.setAvailableUpdateVersionSuspend(
                        versionCode = result.remoteVersionCode,
                        versionName = result.remoteVersionName
                    )
                    if (manual) {
                        _statusBannerMessage.value = UiText(
                            R.string.msg_update_available_format,
                            listOf(result.remoteVersionName)
                        )
                        onOpenPlayStore?.invoke()
                    }
                } else {
                    suggestionManager.recordUpdateCheckTimestamp(
                        if (result.checkedOnline) "up_to_date=${result.remoteVersionName}" else "offline"
                    )
                    if (manual) {
                        _statusBannerMessage.value = if (result.checkedOnline) {
                            UiText(R.string.msg_up_to_date_format, listOf(result.remoteVersionName))
                        } else {
                            UiText(R.string.msg_update_offline)
                        }
                    }
                }
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }

    fun openDonationDialog(source: String = "manual") {
        _showDonationDialog.value = true
        suggestionManager.dismissActiveMilestone()
        logEngagementEvent(AppEventType.DONATION_OPENED, source)
    }

    fun dismissDonationDialog() {
        _showDonationDialog.value = false
    }

    fun dismissDonationBanner() {
        suggestionManager.dismissDonationBanner()
    }

    fun dismissActiveMilestone() {
        suggestionManager.dismissActiveMilestone()
    }

    fun dismissProUpgradeDialog() {
        _showProUpgradeDialog.value = false
        if (_currentScreen.value == AppScreen.UPGRADE_TO_PRO) {
            _currentScreen.value = previousScreenBeforeUpgrade
        }
    }

    fun openProUpgradeDialog() {
        if (_currentScreen.value != AppScreen.UPGRADE_TO_PRO) {
            previousScreenBeforeUpgrade = _currentScreen.value
        }
        _showProUpgradeDialog.value = false
        _currentScreen.value = AppScreen.UPGRADE_TO_PRO
        logEngagementEvent(AppEventType.SCREEN_VIEW, AppScreen.UPGRADE_TO_PRO.name)
    }

    fun navigateBackFromUpgrade() {
        _currentScreen.value = previousScreenBeforeUpgrade
    }

    fun toggleTheme() {
        _isDarkTheme.update { current ->
            val next = !current
            uiPrefs.edit().putBoolean("is_dark_theme", next).apply()
            next
        }
    }

    fun navigateTo(screen: AppScreen) {
        if (screen == AppScreen.UPGRADE_TO_PRO && _currentScreen.value != AppScreen.UPGRADE_TO_PRO) {
            previousScreenBeforeUpgrade = _currentScreen.value
        }
        _currentScreen.value = screen
        logEngagementEvent(AppEventType.SCREEN_VIEW, screen.name)
    }

    fun clearBannerMessage() {
        _statusBannerMessage.value = null
    }

    fun dismissAiError() {
        _aiState.value = AiGenerationState.Idle
    }

    fun selectQuoteForEditing(quote: QuoteEntity, targetScreen: AppScreen = AppScreen.SANITY_CHECK_EDITOR) {
        if (_activeQuote.value?.id != quote.id) {
            _finishPreviewState.value = FinishPreviewUiState.Idle
        }
        _activeQuote.value = quote
        _currentScreen.value = targetScreen
    }

    fun deleteQuote(quoteId: Long) {
        viewModelScope.launch {
            repository.deleteQuote(quoteId)
            dedupCache.clear()
            if (_activeQuote.value?.id == quoteId) {
                _activeQuote.value = allQuotes.value.firstOrNull { it.id != quoteId }
            }
            _statusBannerMessage.value = UiText(R.string.msg_deleted)
        }
    }

    // --- Capture Hub Updates ---
    fun loadWalkthroughScenario(scenario: JobsiteWalkthroughScenario) {
        val syntheticFrame = OfflineTradeCalculators.renderSyntheticJobsiteFrame(
            scenarioTitle = scenario.title,
            lengthFt = scenario.lengthFt,
            widthFt = scenario.widthFt,
            ceilingFt = scenario.ceilingFt,
            scopeLabels = scenario.scopeChips
        )
        _captureDraft.update {
            it.copy(
                title = scenario.title,
                clientName = scenario.clientName,
                clientPhone = scenario.clientPhone,
                jobAddress = scenario.jobAddress,
                tradeType = scenario.tradeType,
                lengthFt = scenario.lengthFt,
                widthFt = scenario.widthFt,
                ceilingHeightFt = scenario.ceilingFt,
                dimensionSource = DimensionSource.AI_VISUAL_EST,
                voiceTranscript = scenario.transcript,
                selectedScopeChips = scenario.scopeChips,
                capturedFrameLabels = scenario.frameDescriptions,
                capturedBitmaps = listOf(syntheticFrame)
            )
        }
        _statusBannerMessage.value = UiText(R.string.msg_loaded_format, listOf(scenario.title))
    }

    fun updateCaptureTier(tier: CaptureTier) {
        _captureDraft.update { it.copy(captureTier = tier) }
    }

    fun updateTradeTemplate(trade: TradeTemplateType) {
        _captureDraft.update { it.copy(tradeType = trade) }
    }

    fun updateDraftClientDetails(title: String, clientName: String, clientPhone: String, jobAddress: String) {
        _captureDraft.update {
            it.copy(
                title = title,
                clientName = clientName,
                clientPhone = clientPhone,
                jobAddress = jobAddress
            )
        }
    }

    fun updateVoiceTranscript(text: String) {
        _captureDraft.update { it.copy(voiceTranscript = text) }
    }

    fun appendVoiceDictation(spokenChunk: String) {
        if (spokenChunk.isBlank()) return
        _captureDraft.update { current ->
            val separator = if (current.voiceTranscript.isBlank()) "" else " "
            current.copy(voiceTranscript = current.voiceTranscript + separator + spokenChunk.trim())
        }
    }

    fun toggleDraftScopeChip(chipId: String) {
        _captureDraft.update { current ->
            val existing = current.selectedScopeChips.toMutableList()
            if (chipId in existing) existing.remove(chipId) else existing.add(chipId)
            current.copy(selectedScopeChips = existing)
        }
    }

    fun applyDraftRoomPreset(preset: RoomPreset) {
        _captureDraft.update {
            it.copy(
                lengthFt = preset.lengthFt,
                widthFt = preset.widthFt,
                ceilingHeightFt = preset.ceilingFt,
                dimensionSource = DimensionSource.ROOM_PRESET
            )
        }
    }

    fun updateDraftDimensions(lengthFt: Int, widthFt: Int, ceilingFt: Int, source: DimensionSource) {
        _captureDraft.update {
            it.copy(
                lengthFt = lengthFt.coerceIn(4, 80),
                widthFt = widthFt.coerceIn(4, 80),
                ceilingHeightFt = ceilingFt.coerceIn(7, 20),
                dimensionSource = source
            )
        }
    }

    fun recordArTapMeasurement(measuredLengthFt: Int, measuredWidthFt: Int) {
        _captureDraft.update {
            it.copy(
                lengthFt = measuredLengthFt.coerceIn(4, 80),
                widthFt = measuredWidthFt.coerceIn(4, 80),
                dimensionSource = DimensionSource.ARCORE_TAP,
                arCornerPointsCount = 4
            )
        }
        _statusBannerMessage.value = UiText(R.string.msg_ar_locked_format, listOf(measuredLengthFt, measuredWidthFt))
        logEngagementEvent(AppEventType.AR_MEASURED, "${measuredLengthFt}x${measuredWidthFt}")
    }

    fun addCapturedPhotoBitmap(bitmap: Bitmap, label: String) {
        _captureDraft.update { current ->
            // Scale bitmap to safe dimensions (<=800px) to stretch free-tier token budgets & stay <20MB
            val scaled = scaleBitmapForAi(bitmap, AiModelConfig.MAX_UPLOAD_BITMAP_DIMENSION_PX)
            current.copy(
                capturedBitmaps = (current.capturedBitmaps + scaled).takeLast(4),
                capturedFrameLabels = (current.capturedFrameLabels + label).takeLast(6)
            )
        }
        _statusBannerMessage.value = UiText(R.string.msg_photo_added)
        logEngagementEvent(AppEventType.WALKTHROUGH_CAPTURED, label)
    }

    fun recordWalkthroughVideo(filePath: String, durationSec: Int, thumbnail: Bitmap?) {
        _captureDraft.update { current ->
            val updatedBitmaps = if (thumbnail != null) {
                (current.capturedBitmaps + scaleBitmapForAi(thumbnail, AiModelConfig.MAX_UPLOAD_BITMAP_DIMENSION_PX)).takeLast(4)
            } else {
                current.capturedBitmaps
            }
            val label = appContext.getString(R.string.label_walkthrough_sec_format, durationSec)
            current.copy(
                captureTier = CaptureTier.VIDEO_WALKTHROUGH,
                recordedVideoPath = filePath,
                recordedVideoDurationSec = durationSec,
                capturedBitmaps = updatedBitmaps,
                capturedFrameLabels = (current.capturedFrameLabels + label).takeLast(6)
            )
        }
        _statusBannerMessage.value = UiText(R.string.msg_video_saved_format, listOf(durationSec))
        logEngagementEvent(AppEventType.WALKTHROUGH_CAPTURED, "video_${durationSec}s")
    }

    private fun scaleBitmapForAi(source: Bitmap, maxDimension: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= maxDimension && h <= maxDimension) return source
        val ratio = w.toFloat() / h.toFloat()
        val (targetW, targetH) = if (w > h) {
            maxDimension to (maxDimension / ratio).roundToInt().coerceAtLeast(1)
        } else {
            (maxDimension * ratio).roundToInt().coerceAtLeast(1) to maxDimension
        }
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private suspend fun buildJobWalkthroughFromDraft(
        draft: CaptureDraftState,
        status: WalkthroughStatus,
        linkedQuoteId: Long? = null
    ): JobWalkthrough {
        val ts = System.currentTimeMillis()
        val persistedPaths = withContext(Dispatchers.IO) {
            buildList {
                if (!draft.recordedVideoPath.isNullOrBlank()) {
                    add(draft.recordedVideoPath)
                }
                if (draft.capturedBitmaps.isNotEmpty()) {
                    val capturesDir = File(appContext.filesDir, "captures").apply { mkdirs() }
                    draft.capturedBitmaps.forEachIndexed { index, bmp ->
                        val file = File(capturesDir, "frame_${ts}_$index.jpg")
                        val saved = runCatching {
                            FileOutputStream(file).use { out ->
                                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                            }
                            true
                        }.getOrDefault(false)
                        if (saved) add(file.absolutePath)
                    }
                }
                if (isEmpty()) {
                    if (draft.captureTier == CaptureTier.VIDEO_WALKTHROUGH) {
                        add("captures/walkthrough_${ts}_480p.mp4")
                    }
                    draft.capturedFrameLabels.forEachIndexed { index, _ ->
                        add("captures/frame_${ts}_$index.jpg")
                    }
                }
            }
        }
        return JobWalkthrough(
            timestamp = ts,
            status = status,
            filePaths = JobWalkthrough.encodeFilePaths(persistedPaths),
            transcript = draft.voiceTranscript,
            length = draft.lengthFt.toFloat(),
            width = draft.widthFt.toFloat(),
            height = draft.ceilingHeightFt.toFloat(),
            title = draft.title.ifBlank { "${draft.tradeType.shortLabel} Walkthrough" },
            clientName = draft.clientName,
            jobAddress = draft.jobAddress,
            tradeType = draft.tradeType.name,
            captureTier = draft.captureTier.name,
            measurementSource = draft.dimensionSource.name,
            scopeChips = draft.selectedScopeChips,
            linkedQuoteId = linkedQuoteId
        )
    }

    // --- Layer 1 & Layer 4: Primary Multimodal Gemini AI Generation with Tier 1 -> Tier 2 Auto-Cascade ---
    fun generateMultimodalAiEstimate(
        forceEcoLite: Boolean = false,
        replacingQuoteId: Long? = null
    ) {
        if (_aiState.value is AiGenerationState.Loading) return
        val draft = _captureDraft.value
        val profile = contractorProfile.value
        val quota = quotaManager.refreshRollover()

        if (profile.simulateOfflineDeadZone) {
            _aiState.value = AiGenerationState.Error(
                message = UiText(R.string.err_offline_active),
                canRetryTextFallback = false
            )
            return
        }

        // Fingerprint deduplication (40s TTL) to prevent double-tap token burn
        val fingerprint = dedupCache.buildFingerprint(
            replacingQuoteId?.toString().orEmpty(),
            draft.title,
            draft.tradeType.name,
            "${draft.lengthFt}x${draft.widthFt}x${draft.ceilingHeightFt}",
            draft.materialTier.name,
            draft.voiceTranscript.trim(),
            draft.selectedScopeChips.sorted().joinToString(","),
            draft.capturedBitmaps.joinToString(",") { "${it.width}x${it.height}:${it.generationId}" }
        )
        val cachedHit = if (replacingQuoteId == null) dedupCache.getIfFresh(fingerprint) else null
        if (cachedHit != null) {
            val (cachedQuoteId, cachedSummary) = cachedHit
            val existingInMemory = allQuotes.value.find { it.id == cachedQuoteId }
            if (existingInMemory != null) {
                _activeQuote.value = existingInMemory
                _aiState.value = AiGenerationState.Success(cachedQuoteId, cachedSummary)
                _statusBannerMessage.value = UiText(R.string.msg_cached_quote)
                _currentScreen.value = AppScreen.SANITY_CHECK_EDITOR
                return
            } else {
                dedupCache.clear()
            }
        }

        // Stage 2 Smart Quota Recovery instead of a hard paywall dead-end
        if (quota.isExhausted) {
            logEngagementEvent(AppEventType.QUOTA_THRESHOLD_HIT, "exhausted")
            _aiState.value = AiGenerationState.QuotaRecovery(
                reason = UiText(R.string.err_quota_reached_format, listOf(quota.totalCloudUsed, quota.effectiveDailyLimit)),
                isRateLimit = false,
                canRetryEcoLite = false
            )
            return
        }

        val resolvedRoute = AiModelConfig.resolveEstimateRoute(
            snapshot = quota,
            forceEcoLite = forceEcoLite,
            isOffline = false
        )
        val featureType = if (resolvedRoute.tier == AiCapabilityTier.ECONOMY_LITE_CLOUD) {
            AiFeatureType.TEXT_ESTIMATE
        } else {
            AiFeatureType.VISION_ESTIMATE
        }

        if (!quotaManager.reserveCredit(featureType)) {
            _aiState.value = AiGenerationState.QuotaRecovery(
                reason = UiText(R.string.err_quota_reached_format, listOf(quota.totalCloudUsed, quota.effectiveDailyLimit)),
                isRateLimit = false,
                canRetryEcoLite = false
            )
            return
        }

        _aiState.value = AiGenerationState.Loading(
            UiText(
                if (resolvedRoute.tier == AiCapabilityTier.ECONOMY_LITE_CLOUD) {
                    R.string.ai_stage_eco_lite
                } else {
                    R.string.ai_stage_analyzing
                }
            )
        )

        viewModelScope.launch {
            val existingQuote = replacingQuoteId?.let { repository.getQuoteById(it) }
            val existingWalkthrough = replacingQuoteId?.let { repository.getWalkthroughByQuoteId(it) }
            // Offline-first durability: persist raw JobWalkthrough to Room before calling cloud AI
            val walkthroughId = if (existingWalkthrough != null) {
                repository.updateWalkthroughStatus(
                    walkthroughId = existingWalkthrough.id,
                    status = WalkthroughStatus.PROCESSING,
                    linkedQuoteId = replacingQuoteId
                )
                existingWalkthrough.id
            } else {
                repository.saveWalkthrough(
                    buildJobWalkthroughFromDraft(draft, WalkthroughStatus.PROCESSING, linkedQuoteId = replacingQuoteId)
                )
            }
            var creditCharged = true
            try {
                val catalog = repository.getAllPriceBookItems()
                val catalogContext = catalog.joinToString("\n") { item ->
                    "- SKU ${item.skuCode}: ${item.name} | Unit: ${item.unit} | Price: $${item.priceForTier(draft.materialTier)} (${item.coverageInfo})"
                }
                val selectedChipLabels = JOBSITE_SCOPE_CHIPS
                    .filter { it.id in draft.selectedScopeChips }
                    .joinToString(", ") { "${it.label} (${it.promptHint})" }

                // Ensure at least one visual walkthrough frame bitmap is sent for multimodal inspection
                val framesToAnalyze = if (draft.capturedBitmaps.isNotEmpty()) {
                    draft.capturedBitmaps
                } else {
                    listOf(
                        OfflineTradeCalculators.renderSyntheticJobsiteFrame(
                            scenarioTitle = draft.title,
                            lengthFt = draft.lengthFt,
                            widthFt = draft.widthFt,
                            ceilingFt = draft.ceilingHeightFt,
                            scopeLabels = draft.selectedScopeChips
                        )
                    )
                }

                val promptText = """
                    You are ScopeCraft AI, an expert residential trade estimator for solo contractors.
                    Analyze the attached jobsite walkthrough frame(s), the contractor's spoken walkthrough transcript, and the selected scope chips to build an accurate, itemized client quote.
                    
                    JOBSITE CONTEXT:
                    - Project Title: ${draft.title}
                    - Trade Focus: ${draft.tradeType.title}
                    - Capture Mode: ${draft.captureTier.title}
                    - Room Dimensions (Contractor / Anchor Estimate): ${draft.lengthFt} ft Length x ${draft.widthFt} ft Width x ${draft.ceilingHeightFt} ft Ceiling Height
                      (Net Paintable Wall Area: ${2 * (draft.lengthFt + draft.widthFt) * draft.ceilingHeightFt - 35} sq ft, Ceiling/Floor: ${draft.lengthFt * draft.widthFt} sq ft, Perimeter: ${2 * (draft.lengthFt + draft.widthFt)} linear ft)
                    - Selected Scope Chips: ${selectedChipLabels.ifBlank { "Infer from voice transcript" }}
                    - Contractor Voice Narration: "${draft.voiceTranscript}"
                    - Contractor Labor Rate: $${profile.hourlyLaborRate}/hr
                    - Selected Material Quality Tier: ${draft.materialTier.label}
                    
                    REGIONAL PRO PRICE BOOK SKUS (Prefer matching these SKU codes & prices for MATERIALS):
                    $catalogContext
                    
                    INSTRUCTIONS:
                    1. Visually inspect the walkthrough frame(s) for surface conditions, drywall cracks, 80-inch door scale anchors, trim profile, and room proportions.
                    2. Calculate realistic material quantities (e.g., 350-375 sq ft/gal per coat of paint, 32 sq ft per drywall sheet, perimeter + 10% waste for baseboards/shoe molding).
                    3. Include separate MATERIAL and LABOR line items. Set LABOR unit to "hrs" and unitPrice to ${profile.hourlyLaborRate}.
                    4. Include 4 clear scopeExclusions to protect the contractor from hidden damage or scope creep.
                """.trimIndent()

                val trimmedByok = quota.byokApiKey.trim()
                var usedModelLabel = resolvedRoute.displayLabel

                suspend fun runEstimateCall(useLite: Boolean): String {
                    return if (trimmedByok.isNotEmpty()) {
                        val modelName = if (useLite) AiModelConfig.ECONOMY_LITE_MODEL else AiModelConfig.PRIMARY_REASONING_MODEL
                        ByokGeminiClient.generateStructuredEstimateJson(
                            apiKey = trimmedByok,
                            modelName = modelName,
                            promptText = promptText,
                            bitmaps = framesToAnalyze
                        )
                    } else {
                        val model = if (useLite) economyLiteEstimateModel else primaryEstimateModel
                        val resp = model.generateContent(
                            content {
                                framesToAnalyze.forEach { bmp -> image(bmp) }
                                text(promptText)
                            }
                        )
                        resp.text.orEmpty()
                    }
                }

                val rawJson = try {
                    withTimeout(AiModelConfig.AI_TIMEOUT_MS) {
                        runEstimateCall(useLite = resolvedRoute.tier == AiCapabilityTier.ECONOMY_LITE_CLOUD)
                    }
                } catch (primaryError: Exception) {
                    if (primaryError is CancellationException) throw primaryError
                    if (resolvedRoute.tier == AiCapabilityTier.PRIMARY_CLOUD &&
                        AiModelConfig.isRateLimitError(primaryError)
                    ) {
                        // Auto-Cascade Tier 1 -> Tier 2 (Economy Flash-Lite) on 429 RESOURCE_EXHAUSTED
                        quotaManager.recordCascadeToLite()
                        usedModelLabel = if (trimmedByok.isNotEmpty()) {
                            "BYOK Auto-Cascaded Eco Lite (${AiModelConfig.ECONOMY_LITE_MODEL})"
                        } else {
                            "Auto-Cascaded Eco Lite (${AiModelConfig.ECONOMY_LITE_MODEL})"
                        }
                        _aiState.value = AiGenerationState.Loading(UiText(R.string.ai_stage_cascading))
                        withTimeout(AiModelConfig.AI_TIMEOUT_MS) {
                            runEstimateCall(useLite = true)
                        }
                    } else {
                        throw primaryError
                    }
                }

                if (rawJson.isBlank()) {
                    throw IllegalStateException("Gemini returned an empty response.")
                }

                val parsedQuote = parseAiJsonToQuoteEntity(
                    jsonString = rawJson,
                    draft = draft,
                    profile = profile,
                    priceBook = catalog,
                    status = QuoteStatus.AI_GENERATED,
                    bannerNote = appContext.getString(R.string.banner_ai_generated_format, usedModelLabel, framesToAnalyze.size)
                )
                val createdQuote = if (existingQuote != null) {
                    parsedQuote.copy(
                        id = existingQuote.id,
                        createdAt = existingQuote.createdAt
                    )
                } else {
                    parsedQuote
                }

                val savedId = repository.saveQuote(createdQuote)
                repository.updateWalkthroughStatus(
                    walkthroughId = walkthroughId,
                    status = WalkthroughStatus.READY,
                    linkedQuoteId = savedId
                )
                repository.incrementQuotesUsed()
                val savedQuote = repository.getQuoteById(savedId) ?: createdQuote.copy(id = savedId)
                dedupCache.put(fingerprint, savedId, savedQuote.aiInspectionSummary)
                _finishPreviewState.value = FinishPreviewUiState.Idle
                _activeQuote.value = savedQuote
                _aiState.value = AiGenerationState.Success(savedId, savedQuote.aiInspectionSummary)
                _currentScreen.value = AppScreen.SANITY_CHECK_EDITOR
                logEngagementEvent(AppEventType.QUOTE_GENERATED_AI, "quoteId=$savedId")
            } catch (e: TimeoutCancellationException) {
                if (creditCharged) {
                    quotaManager.refundCredit(featureType)
                    creditCharged = false
                }
                Log.e(TAG, "Multimodal AI generation timed out", e)
                repository.updateWalkthroughStatus(walkthroughId, WalkthroughStatus.PENDING, replacingQuoteId)
                WalkthroughSyncScheduler.enqueuePendingSync(appContext, forceReplace = false)
                _aiState.value = AiGenerationState.Error(
                    message = UiText(R.string.err_ai_timeout),
                    canRetryTextFallback = true
                )
                logEngagementEvent(AppEventType.ERROR_OCCURRED, "ai_timeout")
            } catch (e: CancellationException) {
                if (creditCharged) {
                    quotaManager.refundCredit(featureType)
                }
                withContext(NonCancellable) {
                    runCatching {
                        repository.updateWalkthroughStatus(walkthroughId, WalkthroughStatus.PENDING, replacingQuoteId)
                    }
                }
                throw e
            } catch (e: Exception) {
                if (creditCharged) {
                    quotaManager.refundCredit(featureType)
                    creditCharged = false
                }
                Log.e(TAG, "Multimodal AI generation failed", e)
                repository.updateWalkthroughStatus(walkthroughId, WalkthroughStatus.PENDING, replacingQuoteId)
                WalkthroughSyncScheduler.enqueuePendingSync(appContext, forceReplace = false)
                if (AiModelConfig.isRateLimitError(e)) {
                    _aiState.value = AiGenerationState.QuotaRecovery(
                        reason = UiText(R.string.err_rate_limited),
                        isRateLimit = true,
                        canRetryEcoLite = true
                    )
                } else {
                    _aiState.value = AiGenerationState.Error(
                        message = UiText(R.string.err_ai_failed),
                        canRetryTextFallback = true
                    )
                }
                logEngagementEvent(AppEventType.ERROR_OCCURRED, "ai_error")
            }
        }
    }

    // --- Layer 4 Fallback A: Tier 2 Eco Lite Text-Only Retry (<2 KB payload) ---
    fun generateLightTextOnlyFallbackEstimate() {
        if (_aiState.value is AiGenerationState.Loading) return
        val draft = _captureDraft.value
        val profile = contractorProfile.value
        val quota = quotaManager.refreshRollover()

        if (profile.simulateOfflineDeadZone) {
            _aiState.value = AiGenerationState.Error(
                message = UiText(R.string.err_offline_active),
                canRetryTextFallback = false
            )
            return
        }

        if (quota.isExhausted) {
            _aiState.value = AiGenerationState.QuotaRecovery(
                reason = UiText(R.string.err_quota_reached_format, listOf(quota.totalCloudUsed, quota.effectiveDailyLimit)),
                isRateLimit = false,
                canRetryEcoLite = false
            )
            return
        }

        if (!quotaManager.reserveCredit(AiFeatureType.TEXT_ESTIMATE)) {
            _aiState.value = AiGenerationState.QuotaRecovery(
                reason = UiText(R.string.err_quota_reached_format, listOf(quota.totalCloudUsed, quota.effectiveDailyLimit)),
                isRateLimit = false,
                canRetryEcoLite = false
            )
            return
        }

        viewModelScope.launch {
            _aiState.value = AiGenerationState.Loading(UiText(R.string.ai_stage_eco_lite))
            var creditCharged = true
            try {
                val catalog = repository.getAllPriceBookItems()
                val compactCatalog = catalog.joinToString("; ") {
                    "${it.skuCode}:${it.name}($${it.priceForTier(draft.materialTier)}/${it.unit})"
                }
                val selectedChipLabels = JOBSITE_SCOPE_CHIPS
                    .filter { it.id in draft.selectedScopeChips }
                    .joinToString(", ") { it.label }

                val compactPrompt = """
                    Build a residential contractor quote in JSON for: ${draft.title} (${draft.tradeType.title}).
                    Room: ${draft.lengthFt}x${draft.widthFt}x${draft.ceilingHeightFt} ft.
                    Voice Note: "${draft.voiceTranscript}".
                    Tasks: $selectedChipLabels.
                    Labor Rate: $${profile.hourlyLaborRate}/hr.
                    Catalog SKUs: $compactCatalog.
                """.trimIndent()

                val trimmedByok = quota.byokApiKey.trim()
                val rawJson = withTimeout(AiModelConfig.AI_TIMEOUT_MS) {
                    if (trimmedByok.isNotEmpty()) {
                        ByokGeminiClient.generateStructuredEstimateJson(
                            apiKey = trimmedByok,
                            modelName = AiModelConfig.ECONOMY_LITE_MODEL,
                            promptText = compactPrompt,
                            bitmaps = emptyList()
                        )
                    } else {
                        economyLiteEstimateModel.generateContent(compactPrompt).text.orEmpty()
                    }
                }
                if (rawJson.isBlank()) throw IllegalStateException("Model returned empty text.")
                val createdQuote = parseAiJsonToQuoteEntity(
                    jsonString = rawJson,
                    draft = draft,
                    profile = profile,
                    priceBook = catalog,
                    status = QuoteStatus.TEXT_AI_FALLBACK,
                    bannerNote = if (trimmedByok.isNotEmpty()) {
                        appContext.getString(R.string.banner_byok_eco_short)
                    } else {
                        appContext.getString(R.string.banner_eco_lite_short)
                    }
                )

                val savedId = repository.saveQuote(createdQuote)
                repository.incrementQuotesUsed()
                val savedQuote = repository.getQuoteById(savedId) ?: createdQuote.copy(id = savedId)
                _activeQuote.value = savedQuote
                _aiState.value = AiGenerationState.Success(savedId, savedQuote.aiInspectionSummary)
                _currentScreen.value = AppScreen.SANITY_CHECK_EDITOR
                logEngagementEvent(AppEventType.QUOTE_GENERATED_AI, "ecoLite=$savedId")
            } catch (e: TimeoutCancellationException) {
                if (creditCharged) {
                    quotaManager.refundCredit(AiFeatureType.TEXT_ESTIMATE)
                    creditCharged = false
                }
                Log.e(TAG, "Eco Lite text fallback timed out", e)
                _aiState.value = AiGenerationState.Error(
                    message = UiText(R.string.err_ai_timeout),
                    canRetryTextFallback = false
                )
                logEngagementEvent(AppEventType.ERROR_OCCURRED, "eco_timeout")
            } catch (e: CancellationException) {
                if (creditCharged) {
                    quotaManager.refundCredit(AiFeatureType.TEXT_ESTIMATE)
                }
                throw e
            } catch (e: Exception) {
                if (creditCharged) {
                    quotaManager.refundCredit(AiFeatureType.TEXT_ESTIMATE)
                    creditCharged = false
                }
                Log.e(TAG, "Eco Lite text fallback failed", e)
                _aiState.value = AiGenerationState.Error(
                    message = UiText(R.string.err_ai_failed),
                    canRetryTextFallback = false
                )
                logEngagementEvent(AppEventType.ERROR_OCCURRED, "eco_error")
            }
        }
    }

    // --- Layer 4 Fallback B: Tier 3 Guaranteed Offline Deterministic Trade Calculators (<50ms, 0 Cloud Tokens) ---
    fun generateOfflineDeterministicEstimate(queueForLaterSync: Boolean = false) {
        viewModelScope.launch {
            val draft = _captureDraft.value
            val profile = contractorProfile.value
            val catalog = repository.getAllPriceBookItems()

            val status = if (queueForLaterSync) QuoteStatus.QUEUED_OFFLINE else QuoteStatus.TEMPLATE_FALLBACK
            val banner = if (queueForLaterSync) {
                appContext.getString(R.string.banner_offline_queue_short)
            } else {
                appContext.getString(R.string.banner_offline_calc_short)
            }

            val quote = OfflineTradeCalculators.generateDeterministicQuote(
                title = draft.title,
                clientName = draft.clientName,
                clientPhone = draft.clientPhone,
                jobAddress = draft.jobAddress,
                tradeType = draft.tradeType,
                captureTier = draft.captureTier,
                lengthFt = draft.lengthFt,
                widthFt = draft.widthFt,
                ceilingHeightFt = draft.ceilingHeightFt,
                dimensionSource = draft.dimensionSource,
                materialTier = draft.materialTier,
                hourlyLaborRate = profile.hourlyLaborRate,
                materialMarkupPercent = profile.materialMarkupPercent,
                taxRatePercent = profile.taxRatePercent,
                voiceTranscript = draft.voiceTranscript,
                selectedScopeChips = draft.selectedScopeChips,
                capturedFrames = draft.capturedFrameLabels,
                priceBook = catalog,
                statusOverride = status,
                fallbackBanner = banner
            )

            val savedId = repository.saveQuote(quote)
            repository.saveWalkthrough(
                buildJobWalkthroughFromDraft(
                    draft = draft,
                    status = if (queueForLaterSync) WalkthroughStatus.PENDING else WalkthroughStatus.READY,
                    linkedQuoteId = savedId
                )
            )
            if (queueForLaterSync) {
                WalkthroughSyncScheduler.enqueuePendingSync(appContext, forceReplace = false)
            }
            quotaManager.recordOfflineQuoteBuilt()
            val savedQuote = repository.getQuoteById(savedId) ?: quote.copy(id = savedId)
            _activeQuote.value = savedQuote
            _aiState.value = AiGenerationState.Idle
            _statusBannerMessage.value = UiText(
                if (queueForLaterSync) R.string.msg_queued_offline else R.string.msg_offline_ready
            )
            _currentScreen.value = AppScreen.SANITY_CHECK_EDITOR
            logEngagementEvent(AppEventType.QUOTE_GENERATED_OFFLINE, "queued=$queueForLaterSync")
        }
    }

    private fun parseAiJsonToQuoteEntity(
        jsonString: String,
        draft: CaptureDraftState,
        profile: ContractorProfileEntity,
        priceBook: List<PriceBookItemEntity>,
        status: QuoteStatus,
        bannerNote: String
    ): QuoteEntity {
        // Parse directly without regex or markdown fence stripping per firebase-ai-logic-android mandate
        val json = JSONObject(jsonString)
        val priceMap = priceBook.associateBy { it.skuCode }

        val title = json.optString("projectTitle", draft.title).ifBlank { draft.title }
        val inferredL = json.optInt("inferredLengthFt", draft.lengthFt).coerceIn(4, 80)
        val inferredW = json.optInt("inferredWidthFt", draft.widthFt).coerceIn(4, 80)
        val inferredH = json.optInt("inferredCeilingFt", draft.ceilingHeightFt).coerceIn(7, 20)
        val inspectionSummary = json.optString(
            "surfaceInspectionSummary",
            "Analyzed jobsite walkthrough and computed material & labor breakdown."
        )

        val lineItemsArray = json.optJSONArray("lineItems")
        val parsedItems = mutableListOf<QuoteLineItem>()
        if (lineItemsArray != null) {
            for (i in 0 until lineItemsArray.length()) {
                val obj = lineItemsArray.getJSONObject(i)
                val category = obj.optString("category", "MATERIAL").uppercase()
                val skuCode = obj.optString("skuCode", "")
                val catalogMatch = priceMap[skuCode]
                val rawPrice = obj.optDouble("unitPrice", 35.0)
                    .takeIf { it.isFinite() }?.coerceAtLeast(1.0) ?: 35.0
                val rawQty = obj.optDouble("quantity", 1.0)
                    .takeIf { it.isFinite() }?.coerceAtLeast(0.5) ?: 1.0
                val unitPrice = when {
                    category == "LABOR" -> profile.hourlyLaborRate
                    catalogMatch != null -> catalogMatch.priceForTier(draft.materialTier)
                    else -> rawPrice
                }
                val cleanUnitPrice = ((unitPrice * 100.0).roundToInt() / 100.0)
                parsedItems.add(
                    QuoteLineItem(
                        id = UUID.randomUUID().toString(),
                        name = obj.optString("name", "Scope Item").ifBlank { "Scope Item" },
                        category = if (category == "LABOR") "LABOR" else "MATERIAL",
                        skuCode = skuCode,
                        quantity = ((rawQty * 10.0).roundToInt() / 10.0).coerceAtLeast(0.5),
                        unit = obj.optString("unit", if (category == "LABOR") "hrs" else "ea").ifBlank {
                            if (category == "LABOR") "hrs" else "ea"
                        },
                        unitPrice = cleanUnitPrice,
                        budgetPrice = catalogMatch?.budgetPrice ?: ((cleanUnitPrice * 0.80 * 100.0).roundToInt() / 100.0),
                        standardPrice = catalogMatch?.standardPrice ?: cleanUnitPrice,
                        proPrice = catalogMatch?.proPrice ?: ((cleanUnitPrice * 1.28 * 100.0).roundToInt() / 100.0),
                        notes = obj.optString("notes", ""),
                        isCustomPriceSaved = catalogMatch?.isCustomOverride == true
                    )
                )
            }
        }

        if (parsedItems.isEmpty()) {
            throw IllegalStateException("Gemini AI returned zero line items. Retry or run the Offline Trade Calculator.")
        }

        val exclusionsArray = json.optJSONArray("scopeExclusions")
        val parsedExclusions = if (exclusionsArray != null && exclusionsArray.length() > 0) {
            (0 until exclusionsArray.length())
                .map { exclusionsArray.optString(it, "").trim() }
                .filter { it.isNotBlank() }
                .ifEmpty { DEFAULT_SCOPE_EXCLUSIONS.take(4) }
        } else {
            DEFAULT_SCOPE_EXCLUSIONS.take(4)
        }

        // Keep AR or Preset measurements if user explicitly verified them; otherwise use AI inferred dimensions
        val finalL = if (draft.dimensionSource == DimensionSource.AI_VISUAL_EST) inferredL else draft.lengthFt
        val finalW = if (draft.dimensionSource == DimensionSource.AI_VISUAL_EST) inferredW else draft.widthFt
        val finalH = if (draft.dimensionSource == DimensionSource.AI_VISUAL_EST) inferredH else draft.ceilingHeightFt

        return QuoteEntity(
            title = title,
            clientName = draft.clientName,
            clientPhone = draft.clientPhone,
            jobAddress = draft.jobAddress,
            tradeType = draft.tradeType.name,
            captureTier = draft.captureTier.name,
            status = status.name,
            lengthFt = finalL,
            widthFt = finalW,
            ceilingHeightFt = finalH,
            dimensionSource = draft.dimensionSource.name,
            materialTier = draft.materialTier.name,
            hourlyLaborRate = profile.hourlyLaborRate,
            materialMarkupPercent = profile.materialMarkupPercent,
            taxRatePercent = profile.taxRatePercent,
            voiceTranscript = draft.voiceTranscript,
            aiInspectionSummary = inspectionSummary,
            fallbackBannerNote = bannerNote,
            scopeChipsJson = QuoteEntity.encodeStringList(draft.selectedScopeChips),
            lineItemsJson = QuoteEntity.encodeLineItems(parsedItems),
            exclusionsJson = QuoteEntity.encodeStringList(parsedExclusions),
            capturedFramesJson = QuoteEntity.encodeStringList(draft.capturedFrameLabels)
        )
    }

    // --- Screen 2: 10-Second Sanity Check (The Editable Draft) Controls ---
    fun updateActiveQuoteDimensions(
        newLengthFt: Int,
        newWidthFt: Int,
        newCeilingFt: Int,
        source: DimensionSource
    ) {
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            val rescaled = OfflineTradeCalculators.rescaleQuoteForNewDimensions(
                quote = current,
                newLengthFt = newLengthFt.coerceIn(4, 80),
                newWidthFt = newWidthFt.coerceIn(4, 80),
                newCeilingFt = newCeilingFt.coerceIn(7, 20),
                newSource = source
            )
            repository.saveQuote(rescaled)
            _activeQuote.value = rescaled
        }
    }

    fun updateActiveQuoteMaterialTier(newTier: MaterialQualityTier) {
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            val catalog = repository.getAllPriceBookItems()
            val repriced = OfflineTradeCalculators.repriceQuoteForMaterialTier(
                quote = current,
                newTier = newTier,
                priceBook = catalog
            )
            repository.saveQuote(repriced)
            _activeQuote.value = repriced
            _statusBannerMessage.value = UiText(R.string.msg_tier_switched_format, listOf(UiText(newTier.labelRes())))
        }
    }

    fun stepLineItemQuantity(itemId: String, delta: Double) {
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            val items = current.parseLineItems().map { item ->
                if (item.id == itemId) {
                    val step = if (item.category == "LABOR") 0.5 else 1.0
                    val adjustedDelta = if (delta > 0) step else -step
                    val newQty = ((item.quantity + adjustedDelta) * 10.0).roundToInt() / 10.0
                    item.copy(quantity = newQty.coerceAtLeast(0.5))
                } else {
                    item
                }
            }
            val updated = current.copy(lineItemsJson = QuoteEntity.encodeLineItems(items))
            repository.saveQuote(updated)
            _activeQuote.value = updated
        }
    }

    fun updateLineItemPriceAndQuantity(
        itemId: String,
        newName: String,
        newQuantity: Double,
        newUnitPrice: Double,
        saveToMyPriceBook: Boolean
    ) {
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            var targetItem: QuoteLineItem? = null
            val items = current.parseLineItems().map { item ->
                if (item.id == itemId) {
                    val safePrice = newUnitPrice.coerceAtLeast(0.0)
                    val edited = item.copy(
                        name = newName.ifBlank { item.name },
                        quantity = newQuantity.coerceAtLeast(0.5),
                        unitPrice = safePrice,
                        budgetPrice = if (item.category == "LABOR") safePrice else ((safePrice * 0.80 * 100.0).roundToInt() / 100.0),
                        standardPrice = safePrice,
                        proPrice = if (item.category == "LABOR") safePrice else ((safePrice * 1.28 * 100.0).roundToInt() / 100.0),
                        isCustomPriceSaved = saveToMyPriceBook || item.isCustomPriceSaved
                    )
                    targetItem = edited
                    edited
                } else {
                    item
                }
            }
            val updated = current.copy(lineItemsJson = QuoteEntity.encodeLineItems(items))
            repository.saveQuote(updated)
            _activeQuote.value = updated

            val savedTarget = targetItem
            if (saveToMyPriceBook && savedTarget != null && savedTarget.category == "MATERIAL") {
                repository.saveCustomPriceOverride(
                    skuCode = savedTarget.skuCode,
                    name = savedTarget.name,
                    tradeCategory = current.tradeType,
                    unit = savedTarget.unit,
                    newStandardPrice = newUnitPrice.coerceAtLeast(0.0)
                )
                _statusBannerMessage.value = UiText(
                    R.string.msg_price_saved_format,
                    listOf(String.format(Locale.US, "%.2f", newUnitPrice.coerceAtLeast(0.0)))
                )
            }
        }
    }

    fun deleteLineItem(itemId: String) {
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            val items = current.parseLineItems().filterNot { it.id == itemId }
            val updated = current.copy(lineItemsJson = QuoteEntity.encodeLineItems(items))
            repository.saveQuote(updated)
            _activeQuote.value = updated
        }
    }

    fun addCatalogOrCustomLineItem(
        name: String,
        category: String,
        skuCode: String,
        quantity: Double,
        unit: String,
        unitPrice: Double,
        notes: String
    ) {
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            val catalogMatch = if (skuCode.isNotBlank() && category == "MATERIAL") {
                priceBook.value.find { it.skuCode == skuCode }
            } else {
                null
            }
            val safePrice = unitPrice.coerceAtLeast(0.0)
            val newItem = QuoteLineItem(
                name = name,
                category = category,
                skuCode = skuCode,
                quantity = quantity.coerceAtLeast(0.5),
                unit = unit,
                unitPrice = safePrice,
                budgetPrice = catalogMatch?.budgetPrice ?: if (category == "LABOR") safePrice else ((safePrice * 0.78 * 100.0).roundToInt() / 100.0),
                standardPrice = catalogMatch?.standardPrice ?: safePrice,
                proPrice = catalogMatch?.proPrice ?: if (category == "LABOR") safePrice else ((safePrice * 1.32 * 100.0).roundToInt() / 100.0),
                notes = notes,
                isCustomPriceSaved = catalogMatch?.isCustomOverride == true
            )
            val items = current.parseLineItems() + newItem
            val updated = current.copy(lineItemsJson = QuoteEntity.encodeLineItems(items))
            repository.saveQuote(updated)
            _activeQuote.value = updated
            _statusBannerMessage.value = UiText(R.string.msg_item_added_format, listOf(name))
        }
    }

    fun toggleActiveQuoteExclusion(exclusionText: String) {
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            val currentExclusions = current.parseExclusions().toMutableList()
            if (exclusionText in currentExclusions) {
                currentExclusions.remove(exclusionText)
            } else {
                currentExclusions.add(exclusionText)
            }
            val updated = current.copy(
                exclusionsJson = QuoteEntity.encodeStringList(currentExclusions)
            )
            repository.saveQuote(updated)
            _activeQuote.value = updated
        }
    }

    fun addCustomExclusionToActiveQuote(exclusionText: String) {
        if (exclusionText.isBlank()) return
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            val updatedList = (current.parseExclusions() + exclusionText.trim()).distinct()
            val updated = current.copy(
                exclusionsJson = QuoteEntity.encodeStringList(updatedList)
            )
            repository.saveQuote(updated)
            _activeQuote.value = updated
        }
    }

    fun updateActiveQuoteRates(laborRate: Double, markupPercent: Double, taxPercent: Double) {
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            // Also update LABOR line items to reflect the new hourly labor rate
            val updatedItems = current.parseLineItems().map { item ->
                if (item.category == "LABOR") {
                    item.copy(
                        unitPrice = laborRate,
                        budgetPrice = laborRate,
                        standardPrice = laborRate,
                        proPrice = laborRate
                    )
                } else {
                    item
                }
            }
            val updated = current.copy(
                hourlyLaborRate = laborRate,
                materialMarkupPercent = markupPercent,
                taxRatePercent = taxPercent,
                lineItemsJson = QuoteEntity.encodeLineItems(updatedItems)
            )
            repository.saveQuote(updated)
            _activeQuote.value = updated
        }
    }

    fun markActiveQuoteStatus(status: QuoteStatus, showToast: Boolean = true) {
        val current = _activeQuote.value ?: return
        viewModelScope.launch {
            val updated = current.copy(status = status.name)
            repository.saveQuote(updated)
            _activeQuote.value = updated
            if (showToast) {
                _statusBannerMessage.value = UiText(R.string.msg_status_updated_format, listOf(UiText(status.labelRes())))
            }
            if (status == QuoteStatus.APPROVED) {
                logEngagementEvent(AppEventType.QUOTE_APPROVED, "quoteId=${current.id}")
            }
        }
    }

    // --- Price Book & Contractor Profile Settings ---
    fun updatePriceBookSkuPrice(item: PriceBookItemEntity, newStandardPrice: Double) {
        viewModelScope.launch {
            repository.saveCustomPriceOverride(
                skuCode = item.skuCode,
                name = item.name,
                tradeCategory = item.tradeCategory,
                unit = item.unit,
                newStandardPrice = newStandardPrice
            )
            _statusBannerMessage.value = UiText(R.string.msg_sku_updated_format, listOf(item.skuCode))
            logEngagementEvent(AppEventType.PRICE_BOOK_UPDATED, item.skuCode)
        }
    }

    fun resetPriceBookSku(skuCode: String) {
        viewModelScope.launch {
            repository.resetPriceBookItem(skuCode)
            _statusBannerMessage.value = UiText(R.string.msg_sku_reset_format, listOf(skuCode))
        }
    }

    fun saveContractorProfile(
        companyName: String,
        contractorName: String,
        phone: String,
        licenseNumber: String,
        hourlyLaborRate: Double,
        materialMarkupPercent: Double,
        taxRatePercent: Double
    ) {
        viewModelScope.launch {
            val current = repository.getOrInitProfile()
            repository.updateProfile(
                current.copy(
                    companyName = companyName,
                    contractorName = contractorName,
                    phone = phone,
                    licenseNumber = licenseNumber,
                    hourlyLaborRate = hourlyLaborRate,
                    materialMarkupPercent = materialMarkupPercent,
                    taxRatePercent = taxRatePercent
                )
            )
            _statusBannerMessage.value = UiText(R.string.msg_profile_saved)
            logEngagementEvent(AppEventType.PROFILE_SAVED)
        }
    }

    fun toggleSimulateOfflineDeadZone() {
        viewModelScope.launch {
            val current = repository.getOrInitProfile()
            val nextState = !current.simulateOfflineDeadZone
            repository.updateProfile(current.copy(simulateOfflineDeadZone = nextState))
            if (!nextState && repository.getPendingWalkthroughs().isNotEmpty()) {
                WalkthroughSyncScheduler.enqueuePendingSync(appContext, forceReplace = true)
            }
            _statusBannerMessage.value = UiText(
                if (nextState) R.string.msg_offline_on else R.string.msg_offline_off
            )
        }
    }

    fun triggerBackgroundSyncNow() {
        val profile = contractorProfile.value
        if (profile.simulateOfflineDeadZone) {
            _statusBannerMessage.value = UiText(R.string.msg_disable_offline_to_sync)
            return
        }
        WalkthroughSyncScheduler.enqueuePendingSync(appContext, forceReplace = true)
        _statusBannerMessage.value = UiText(R.string.msg_bg_sync_queued)
    }

    fun syncQueuedQuoteWithAi(queuedQuote: QuoteEntity) {
        val profile = contractorProfile.value
        if (profile.simulateOfflineDeadZone) {
            _statusBannerMessage.value = UiText(R.string.msg_disable_offline_to_sync)
            return
        }
        val parsedTrade = runCatching { TradeTemplateType.valueOf(queuedQuote.tradeType) }
            .getOrDefault(TradeTemplateType.INTERIOR_PAINT)
        val parsedTier = runCatching { CaptureTier.valueOf(queuedQuote.captureTier) }
            .getOrDefault(CaptureTier.OFFLINE_CALCULATOR)
        val parsedDimSource = runCatching { DimensionSource.valueOf(queuedQuote.dimensionSource) }
            .getOrDefault(DimensionSource.ROOM_PRESET)
        val parsedMatTier = runCatching { MaterialQualityTier.valueOf(queuedQuote.materialTier) }
            .getOrDefault(MaterialQualityTier.STANDARD)

        _captureDraft.value = CaptureDraftState(
            title = queuedQuote.title,
            clientName = queuedQuote.clientName,
            clientPhone = queuedQuote.clientPhone,
            jobAddress = queuedQuote.jobAddress,
            tradeType = parsedTrade,
            captureTier = parsedTier,
            lengthFt = queuedQuote.lengthFt,
            widthFt = queuedQuote.widthFt,
            ceilingHeightFt = queuedQuote.ceilingHeightFt,
            dimensionSource = parsedDimSource,
            materialTier = parsedMatTier,
            voiceTranscript = queuedQuote.voiceTranscript.ifBlank {
                "Queued offline walkthrough for ${queuedQuote.title} (${queuedQuote.lengthFt}x${queuedQuote.widthFt}x${queuedQuote.ceilingHeightFt} ft)."
            },
            selectedScopeChips = queuedQuote.parseScopeChips(),
            capturedFrameLabels = queuedQuote.parseCapturedFrames()
        )
        generateMultimodalAiEstimate(replacingQuoteId = queuedQuote.id)
    }

    // --- Self-Serve Quota Recovery, Eco Lite Mode, Credit Packs & BYOK ---
    fun claimGraceCredits() {
        val claimed = quotaManager.claimDailyGraceCredits()
        if (claimed) {
            if (_aiState.value is AiGenerationState.QuotaRecovery) {
                _aiState.value = AiGenerationState.Idle
            }
            _showProUpgradeDialog.value = false
            _statusBannerMessage.value = UiText(R.string.msg_credits_added_format, listOf(UsageQuotaSnapshot.GRACE_CREDITS_GRANT))
        } else {
            _statusBannerMessage.value = UiText(R.string.msg_grace_claimed_format, listOf(quotaState.value.resetCountdownText()))
        }
    }

    fun toggleEcoLiteMode(enabled: Boolean? = null) {
        val next = enabled ?: !quotaState.value.ecoLiteMode
        quotaManager.setEcoLiteMode(next)
        _statusBannerMessage.value = UiText(if (next) R.string.msg_eco_on else R.string.msg_eco_off)
    }

    fun saveByokApiKey(rawKey: String) {
        quotaManager.saveByokApiKey(rawKey)
        if (_aiState.value is AiGenerationState.QuotaRecovery) {
            _aiState.value = AiGenerationState.Idle
        }
        _statusBannerMessage.value = UiText(
            if (rawKey.isBlank()) R.string.msg_byok_cleared else R.string.msg_byok_saved
        )
    }

    fun launchProSubscriptionPurchase(activity: Activity?) {
        billingManager.launchProSubscriptionPurchase(activity)
    }

    fun launchCreditPackPurchase(activity: Activity?) {
        billingManager.launchCreditPackPurchase(activity)
    }

    fun launchDonationTip(activity: Activity?, tier: DonationTipTier) {
        billingManager.launchDonationPurchase(activity, tier)
    }

    fun restorePurchases() {
        billingManager.restorePurchases()
    }

    fun openPlaySubscriptionsManagement(context: Context) {
        billingManager.openPlaySubscriptionsManagement(context)
    }

    private fun handleDonationCompleted(productId: String) {
        suggestionManager.markActiveSupporter(productId)
        _showDonationDialog.value = false
        _statusBannerMessage.value = UiText(R.string.donate_msg_thanks)
    }

    private fun applyBillingProEntitlement(active: Boolean) {
        viewModelScope.launch {
            val current = repository.getOrInitProfile()
            if (current.isProSubscribed != active) {
                repository.updateProfile(current.copy(isProSubscribed = active))
            }
            quotaManager.setProActive(active)
            if (active && _aiState.value is AiGenerationState.QuotaRecovery) {
                _aiState.value = AiGenerationState.Idle
            }
        }
    }

    private fun applyBillingCreditPack(credits: Int) {
        quotaManager.addPurchasedCreditPack(credits)
        if (_aiState.value is AiGenerationState.QuotaRecovery) {
            _aiState.value = AiGenerationState.Idle
        }
        _statusBannerMessage.value = UiText(R.string.msg_credits_added_format, listOf(credits))
    }

    // --- High-Value AI Feature A: Quote Scope Advisor (3-Tier + Streaming + Sliding Context) ---
    fun runScopeAdvisorAction(action: AdvisorQuickAction) {
        val prompt = when (action) {
            AdvisorQuickAction.CLIENT_PITCH -> "Draft a short, warm SMS pitch for this quote ready to text the homeowner."
            AdvisorQuickAction.AUDIT_SCOPE -> "Audit this quote for any commonly missed prep materials, labor items, or scope exclusions."
            AdvisorQuickAction.PRICE_OBJECTION -> "Write a calm, professional reply if the homeowner asks why the quote costs this much."
        }
        askScopeAdvisorInternal(prompt, quickAction = action)
    }

    fun askScopeAdvisor(question: String) {
        val cleaned = question.trim()
        if (cleaned.isEmpty()) return
        askScopeAdvisorInternal(cleaned, quickAction = null)
    }

    fun clearScopeAdvisorHistory() {
        _advisorState.value = ScopeAdvisorUiState(quoteId = _activeQuote.value?.id)
    }

    private fun askScopeAdvisorInternal(
        userPrompt: String,
        quickAction: AdvisorQuickAction?
    ) {
        if (_advisorState.value.isGenerating) return
        val quote = _activeQuote.value ?: return
        val profile = contractorProfile.value
        val quota = quotaManager.refreshRollover()
        val route = AiModelConfig.resolveAdvisorRoute(
            snapshot = quota,
            forceEcoLite = false,
            isOffline = profile.simulateOfflineDeadZone
        )

        val baseMessages = if (_advisorState.value.quoteId == quote.id) {
            _advisorState.value.messages
        } else {
            emptyList()
        }
        val userMsg = AdvisorMessage(isUser = true, text = userPrompt)

        val localizedRouteBadge = when (route.tier) {
            AiCapabilityTier.LOCAL_DETERMINISTIC -> appContext.getString(R.string.badge_local_reflex)
            AiCapabilityTier.ECONOMY_LITE_CLOUD -> if (quota.hasByokKey) {
                appContext.getString(R.string.badge_byok_lite)
            } else {
                appContext.getString(R.string.badge_eco_lite)
            }
            AiCapabilityTier.PRIMARY_CLOUD -> if (quota.hasByokKey) {
                appContext.getString(R.string.badge_byok_direct)
            } else {
                appContext.getString(R.string.badge_primary_ai)
            }
        }
        val localReflexBadge = appContext.getString(R.string.badge_local_reflex)

        // Tier 3 Zero-Cost Local Reflex Engine (0 cloud tokens — never blocks contractor!)
        if (route.tier == AiCapabilityTier.LOCAL_DETERMINISTIC) {
            val localReply = if (quickAction != null) {
                LocalScopeReflexEngine.answerForAction(quickAction, quote, profile)
            } else {
                LocalScopeReflexEngine.answerFreeQuestion(userPrompt, quote, profile)
            }
            val replyMsg = AdvisorMessage(
                isUser = false,
                text = localReply,
                tierBadge = localReflexBadge
            )
            _advisorState.value = ScopeAdvisorUiState(
                quoteId = quote.id,
                messages = (baseMessages + userMsg + replyMsg).takeLast(12),
                isGenerating = false,
                activeTierBadge = localReflexBadge
            )
            return
        }

        if (!quotaManager.reserveCredit(AiFeatureType.SCOPE_ADVISOR)) {
            val localReply = if (quickAction != null) {
                LocalScopeReflexEngine.answerForAction(quickAction, quote, profile)
            } else {
                LocalScopeReflexEngine.answerFreeQuestion(userPrompt, quote, profile)
            }
            _advisorState.value = ScopeAdvisorUiState(
                quoteId = quote.id,
                messages = (baseMessages + userMsg + AdvisorMessage(
                    isUser = false,
                    text = localReply,
                    tierBadge = localReflexBadge
                )).takeLast(12),
                isGenerating = false,
                activeTierBadge = localReflexBadge
            )
            return
        }

        val streamingId = UUID.randomUUID().toString()
        val historyTurns = SlidingContextWindow.trimHistory(baseMessages)
        val systemContext = SlidingContextWindow.buildCompactQuoteContext(quote, profile)

        _advisorState.value = ScopeAdvisorUiState(
            quoteId = quote.id,
            messages = (baseMessages + userMsg + AdvisorMessage(
                id = streamingId,
                isUser = false,
                text = "",
                tierBadge = localizedRouteBadge,
                isStreaming = true
            )).takeLast(12),
            isGenerating = true,
            activeTierBadge = localizedRouteBadge
        )

        viewModelScope.launch {
            var creditCharged = true
            try {
                val trimmedByok = quota.byokApiKey.trim()
                var usedBadge = localizedRouteBadge
                val useLiteInitial = route.tier == AiCapabilityTier.ECONOMY_LITE_CLOUD

                suspend fun runCloudAdvisor(useLite: Boolean): String {
                    return if (trimmedByok.isNotEmpty()) {
                        val modelName = if (useLite) AiModelConfig.ECONOMY_LITE_MODEL else AiModelConfig.PRIMARY_REASONING_MODEL
                        ByokGeminiClient.generateAdvisorReply(
                            apiKey = trimmedByok,
                            modelName = modelName,
                            systemContext = systemContext,
                            historyTurns = historyTurns,
                            userMessage = userPrompt
                        )
                    } else {
                        val model = if (useLite) ecoLiteAdvisorModel else primaryAdvisorModel
                        val fullPrompt = buildString {
                            appendLine(systemContext)
                            if (historyTurns.isNotEmpty()) {
                                appendLine("RECENT CONVERSATION:")
                                historyTurns.forEach { (role, msgText) ->
                                    appendLine("$role: $msgText")
                                }
                            }
                            appendLine("CONTRACTOR REQUEST: $userPrompt")
                        }
                        val sb = StringBuilder()
                        model.generateContentStream(fullPrompt).collect { chunk ->
                            val delta = chunk.text.orEmpty()
                            if (delta.isNotEmpty()) {
                                sb.append(delta)
                                val partial = sb.toString()
                                _advisorState.update { st ->
                                    st.copy(
                                        messages = st.messages.map { m ->
                                            if (m.id == streamingId) m.copy(text = partial, tierBadge = usedBadge) else m
                                        }
                                    )
                                }
                            }
                        }
                        sb.toString()
                    }
                }

                val finalText = try {
                    withTimeout(AiModelConfig.AI_TIMEOUT_MS) {
                        runCloudAdvisor(useLite = useLiteInitial)
                    }
                } catch (primaryErr: Exception) {
                    if (primaryErr is CancellationException) throw primaryErr
                    if (!useLiteInitial && AiModelConfig.isRateLimitError(primaryErr)) {
                        quotaManager.recordCascadeToLite()
                        usedBadge = if (trimmedByok.isNotEmpty()) {
                            appContext.getString(R.string.badge_byok_lite)
                        } else {
                            appContext.getString(R.string.badge_eco_lite)
                        }
                        withTimeout(AiModelConfig.AI_TIMEOUT_MS) {
                            runCloudAdvisor(useLite = true)
                        }
                    } else {
                        throw primaryErr
                    }
                }

                if (finalText.isBlank()) {
                    throw IllegalStateException("Advisor returned an empty reply.")
                }

                creditCharged = false
                logEngagementEvent(AppEventType.SCOPE_ADVISOR_USED, usedBadge)
                _advisorState.update { st ->
                    st.copy(
                        messages = st.messages.map { m ->
                            if (m.id == streamingId) {
                                m.copy(text = finalText.trim(), tierBadge = usedBadge, isStreaming = false)
                            } else {
                                m
                            }
                        },
                        isGenerating = false,
                        lastError = null,
                        activeTierBadge = usedBadge
                    )
                }
            } catch (e: CancellationException) {
                if (creditCharged) quotaManager.refundCredit(AiFeatureType.SCOPE_ADVISOR)
                throw e
            } catch (e: Exception) {
                if (creditCharged) {
                    quotaManager.refundCredit(AiFeatureType.SCOPE_ADVISOR)
                    creditCharged = false
                }
                Log.e(TAG, "Scope Advisor cloud request failed; falling back to Local Reflex", e)
                logEngagementEvent(AppEventType.ERROR_OCCURRED, "advisor_error")
                val localReply = if (quickAction != null) {
                    LocalScopeReflexEngine.answerForAction(quickAction, quote, profile)
                } else {
                    LocalScopeReflexEngine.answerFreeQuestion(userPrompt, quote, profile)
                }
                _advisorState.update { st ->
                    st.copy(
                        messages = st.messages.map { m ->
                            if (m.id == streamingId) {
                                m.copy(text = localReply, tierBadge = localReflexBadge, isStreaming = false)
                            } else {
                                m
                            }
                        },
                        isGenerating = false,
                        lastError = e.localizedMessage,
                        activeTierBadge = localReflexBadge
                    )
                }
            }
        }
    }

    // --- High-Value AI Feature B: Before & After Finish Preview Studio ---
    fun buildLocalFinishSpecCard(preset: FinishPreviewPreset) {
        val quote = _activeQuote.value ?: return
        val sourceBmp = _captureDraft.value.capturedBitmaps.firstOrNull()
        val card = FinishPreviewStudio.renderLocalFinishSpecCard(sourceBmp, quote, preset, appContext)
        _finishPreviewState.value = FinishPreviewUiState.LocalSpecCardSuccess(card, preset)
    }

    fun generateFinishPreview(
        preset: FinishPreviewPreset,
        forceEcoLite: Boolean = false
    ) {
        if (_finishPreviewState.value is FinishPreviewUiState.Loading) return
        val quote = _activeQuote.value ?: return
        val profile = contractorProfile.value
        val quota = quotaManager.refreshRollover()

        if (profile.simulateOfflineDeadZone) {
            _finishPreviewState.value = FinishPreviewUiState.Error(
                message = appContext.getString(R.string.err_offline_active),
                canRetryEcoLite = false,
                isQuotaExhausted = false
            )
            return
        }

        val route = AiModelConfig.resolveImageRoute(
            snapshot = quota,
            forceEcoLite = forceEcoLite,
            isOffline = false
        )
        if (route.tier == AiCapabilityTier.LOCAL_DETERMINISTIC) {
            _finishPreviewState.value = FinishPreviewUiState.Error(
                message = appContext.getString(
                    R.string.err_preview_quota_format,
                    AiFeatureType.FINISH_PREVIEW.creditCost
                ),
                canRetryEcoLite = false,
                isQuotaExhausted = true
            )
            return
        }

        if (!quotaManager.reserveCredit(AiFeatureType.FINISH_PREVIEW)) {
            _finishPreviewState.value = FinishPreviewUiState.Error(
                message = appContext.getString(
                    R.string.err_preview_quota_format,
                    AiFeatureType.FINISH_PREVIEW.creditCost
                ),
                canRetryEcoLite = false,
                isQuotaExhausted = true
            )
            return
        }

        val sourceBmp = _captureDraft.value.capturedBitmaps.firstOrNull()
        val fullInstruction = buildString {
            append(preset.editPrompt)
            append(" Room: ${quote.title} (${quote.lengthFt}x${quote.widthFt}x${quote.ceilingHeightFt} ft).")
            append(" Photorealistic residential interior contractor finished result, natural daylight, no text overlays.")
        }

        _finishPreviewState.value = FinishPreviewUiState.Loading(route.displayLabel)

        viewModelScope.launch {
            var creditCharged = true
            try {
                val trimmedByok = quota.byokApiKey.trim()
                var usedLabel = route.displayLabel
                val useLiteInitial = route.tier == AiCapabilityTier.ECONOMY_LITE_CLOUD

                suspend fun runImageCall(useLite: Boolean): Bitmap? {
                    return if (trimmedByok.isNotEmpty()) {
                        val modelName = if (useLite) AiModelConfig.ECONOMY_IMAGE_MODEL else AiModelConfig.PRIMARY_IMAGE_MODEL
                        ByokGeminiClient.generateEditedImage(
                            apiKey = trimmedByok,
                            modelName = modelName,
                            inputBitmap = sourceBmp,
                            editInstruction = fullInstruction
                        )
                    } else {
                        val model = if (useLite) ecoLiteImagePreviewModel else primaryImagePreviewModel
                        val response = if (sourceBmp != null) {
                            model.generateContent(
                                content {
                                    image(sourceBmp)
                                    text(fullInstruction)
                                }
                            )
                        } else {
                            model.generateContent(fullInstruction)
                        }
                        response.candidates.firstOrNull()
                            ?.content?.parts?.filterIsInstance<ImagePart>()
                            ?.firstOrNull()
                            ?.image
                    }
                }

                val generated = try {
                    withTimeout(AiModelConfig.AI_TIMEOUT_MS) {
                        runImageCall(useLite = useLiteInitial)
                    }
                } catch (primaryErr: Exception) {
                    if (primaryErr is CancellationException) throw primaryErr
                    if (!useLiteInitial && AiModelConfig.isRateLimitError(primaryErr)) {
                        quotaManager.recordCascadeToLite()
                        usedLabel = appContext.getString(
                            if (trimmedByok.isNotEmpty()) R.string.badge_byok_eco_img else R.string.badge_eco_img
                        )
                        _finishPreviewState.value = FinishPreviewUiState.Loading(usedLabel)
                        withTimeout(AiModelConfig.AI_TIMEOUT_MS) {
                            runImageCall(useLite = true)
                        }
                    } else {
                        throw primaryErr
                    }
                }

                if (generated == null) {
                    throw IllegalStateException("No image was returned by the model.")
                }

                creditCharged = false
                logEngagementEvent(AppEventType.FINISH_PREVIEW_GENERATED, preset.name)
                _finishPreviewState.value = FinishPreviewUiState.CloudAiSuccess(
                    bitmap = generated,
                    preset = preset,
                    tierLabel = usedLabel
                )
            } catch (e: TimeoutCancellationException) {
                if (creditCharged) {
                    quotaManager.refundCredit(AiFeatureType.FINISH_PREVIEW)
                    creditCharged = false
                }
                Log.e(TAG, "Finish preview image generation timed out", e)
                logEngagementEvent(AppEventType.ERROR_OCCURRED, "preview_timeout")
                _finishPreviewState.value = FinishPreviewUiState.Error(
                    message = appContext.getString(R.string.err_ai_timeout),
                    canRetryEcoLite = true,
                    isQuotaExhausted = false
                )
            } catch (e: CancellationException) {
                if (creditCharged) quotaManager.refundCredit(AiFeatureType.FINISH_PREVIEW)
                throw e
            } catch (e: Exception) {
                if (creditCharged) {
                    quotaManager.refundCredit(AiFeatureType.FINISH_PREVIEW)
                    creditCharged = false
                }
                Log.e(TAG, "Finish preview image generation failed", e)
                logEngagementEvent(AppEventType.ERROR_OCCURRED, "preview_error")
                val isRateLimit = AiModelConfig.isRateLimitError(e)
                _finishPreviewState.value = FinishPreviewUiState.Error(
                    message = e.localizedMessage ?: appContext.getString(R.string.err_ai_failed),
                    canRetryEcoLite = !forceEcoLite,
                    isQuotaExhausted = isRateLimit
                )
            }
        }
    }

    class Factory(
        private val applicationContext: Context,
        private val repository: ScopeCraftRepository,
        private val quotaManager: UsageQuotaManager,
        private val suggestionManager: InAppSuggestionManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ScopeCraftViewModel(applicationContext, repository, quotaManager, suggestionManager) as T
        }
    }
}
