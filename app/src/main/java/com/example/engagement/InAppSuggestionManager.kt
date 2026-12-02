package com.example.engagement

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import kotlin.math.min

private const val TAG = "InAppSuggestionManager"
private const val DATASTORE_NAME = "scopecraft_in_app_suggestions"
private const val MAX_EVENT_LOG_SIZE = 120
private const val MAX_PROMPT_HISTORY_SIZE = 12
private const val MS_PER_SECOND = 1_000L
private const val MS_PER_MINUTE = 60_000L
private const val MS_PER_DAY = 86_400_000L

private val Context.inAppSuggestionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DATASTORE_NAME
)

enum class AppEventType(
    val isPositiveDelight: Boolean = false,
    val isShareableWin: Boolean = false,
    val isProIntentSignal: Boolean = false,
    val delightWeight: Int = 0
) {
    APP_OPEN,
    SCREEN_VIEW,
    WALKTHROUGH_CAPTURED,
    AR_MEASURED,
    SCOPE_ADVISOR_USED(delightWeight = 6),
    FINISH_PREVIEW_GENERATED(delightWeight = 8),
    QUOTE_GENERATED_AI(isPositiveDelight = true, isProIntentSignal = true, delightWeight = 18),
    QUOTE_GENERATED_OFFLINE(isPositiveDelight = true, delightWeight = 14),
    QUOTE_EXPORTED_PDF(isPositiveDelight = true, isShareableWin = true, isProIntentSignal = true, delightWeight = 25),
    QUOTE_SENT_SMS(isPositiveDelight = true, isShareableWin = true, delightWeight = 22),
    QUOTE_COPIED(isPositiveDelight = true, delightWeight = 16),
    QUOTE_APPROVED(isPositiveDelight = true, isShareableWin = true, isProIntentSignal = true, delightWeight = 25),
    QUOTA_THRESHOLD_HIT(isProIntentSignal = true),
    PRICE_BOOK_UPDATED,
    PROFILE_SAVED,
    UPDATE_CHECKED,
    AUTO_SUGGESTIONS_TOGGLED,
    ERROR_OCCURRED,
    PROMPT_SHOWN,
    PROMPT_ACCEPTED,
    PROMPT_DISMISSED,
    PROMPT_NEVER_ASK,
    DONATION_OPENED,
    DONATION_COMPLETED,
    DONATION_BANNER_DISMISSED,
    MILESTONE_REACHED
}

enum class InAppSuggestionType {
    UPDATE,
    RATE,
    SHARE,
    PRO_UPGRADE,
    DONATE
}

data class LoggedAppEvent(
    val timestampMs: Long,
    val type: AppEventType,
    val detail: String = ""
)

data class SuggestionRuntimeContext(
    val isSplashVisible: Boolean = false,
    val isAiBusy: Boolean = false,
    val hasBlockingModalOpen: Boolean = false,
    val isProOrByokActive: Boolean = false,
    val isQuotaNearOrExhausted: Boolean = false,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE
)

/**
 * Ultra-low-frequency, anti-annoyance scheduling policy for in-app auto pop-up suggestions:
 * - Max 1 auto pop-up per session AND max 1 auto pop-up per rolling 30-day window across ALL types
 * - 21-day base global cooldown, doubling automatically on consecutive dismissals (21d -> 42d -> 84d)
 * - Never triggers on APP_OPEN / cold start, or within the first 30 seconds of a session
 * - 120-minute suppression after any error, PLUS rest-of-session error suppression
 * - Weighted readiness score (>= 65/100) required so prompts only appear at genuine peak satisfaction
 * - Anti-redundancy rotation prevents showing the same suggestion type back-to-back
 * - Strict lifetime caps, permanent completion/opt-out flags, and a global user toggle
 */
data class SuggestionPolicyConfig(
    val globalCooldownDays: Int = 21,
    val maxPromptsPerSession: Int = 1,
    val maxPromptsPer30Days: Int = 1,
    val errorSuppressionMinutes: Int = 120,
    val suppressRestOfSessionOnError: Boolean = true,
    val minSessionElapsedSeconds: Int = 30,
    val minSessionElapsedSecondsForUpdate: Int = 45,
    val minReadinessScore: Int = 65,

    // Rate App policy
    val rateMinDaysSinceInstall: Int = 7,
    val rateMinSessions: Int = 5,
    val rateMinSuccessfulQuotes: Int = 5,
    val rateFirstDismissCooldownDays: Int = 45,
    val rateSecondDismissCooldownDays: Int = 120,
    val rateMaxLifetimeShows: Int = 2,

    // Share App policy
    val shareMinDaysSinceInstall: Int = 14,
    val shareMinSessions: Int = 6,
    val shareMinSuccessfulQuotes: Int = 7,
    val shareFirstDismissCooldownDays: Int = 60,
    val shareSecondDismissCooldownDays: Int = 120,
    val shareMaxLifetimeShows: Int = 2,

    // Pro Upgrade contextual suggestion policy
    val proMinDaysSinceInstall: Int = 10,
    val proMinSessions: Int = 5,
    val proMinSuccessfulQuotes: Int = 6,
    val proFirstDismissCooldownDays: Int = 45,
    val proSecondDismissCooldownDays: Int = 90,
    val proMaxLifetimeShows: Int = 2,

    // Smart Donation Auto-Prompt policy (7+ ops, 30-day cooldown)
    val donationMinDaysSinceInstall: Int = 7,
    val donationMinSessions: Int = 5,
    val donationMinSuccessfulQuotes: Int = 7,
    val donationDismissCooldownDays: Int = 45,
    val donationMaxLifetimeShows: Int = 2,

    // Home Screen Compact Donation Banner policy (3+ ops, 3+ launches, 2+ days, 14-day dismiss cooldown)
    val donationBannerMinDaysSinceInstall: Int = 2,
    val donationBannerMinSessions: Int = 3,
    val donationBannerMinSuccessfulQuotes: Int = 3,
    val donationBannerDismissCooldownDays: Int = 14,

    // App Update policy
    val updateDismissCooldownDays: Int = 14,
    val updateSecondDismissCooldownDays: Int = 30,
    val updateMaxDismissPerVersion: Int = 2,

    // Milestone celebrations (10, 25, 50 completed tasks)
    val milestoneThresholds: List<Int> = listOf(10, 25, 50)
)

data class SuggestionStateSnapshot(
    val autoSuggestionsEnabled: Boolean = true,
    val firstInstallMs: Long = 0L,
    val sessionCount: Int = 0,
    val currentSessionStartMs: Long = 0L,
    val promptsShownThisSession: Int = 0,
    val hadErrorThisSession: Boolean = false,
    val successfulQuoteCount: Int = 0,
    val shareableWinCount: Int = 0,
    val lastErrorMs: Long = 0L,
    val lastAnyPromptMs: Long = 0L,
    val recentPromptTimestampsMs: List<Long> = emptyList(),
    val consecutiveDismissCount: Int = 0,
    val lastShownPromptType: InAppSuggestionType? = null,

    // Rate App state
    val rateCompleted: Boolean = false,
    val rateNeverAsk: Boolean = false,
    val rateShowCount: Int = 0,
    val lastRatePromptMs: Long = 0L,

    // Share App state
    val shareCompleted: Boolean = false,
    val shareNeverAsk: Boolean = false,
    val shareShowCount: Int = 0,
    val lastSharePromptMs: Long = 0L,

    // Pro Upgrade state
    val proUpgradeCompleted: Boolean = false,
    val proUpgradeNeverAsk: Boolean = false,
    val proUpgradeShowCount: Int = 0,
    val lastProUpgradePromptMs: Long = 0L,

    // Donation & Supporter state
    val isActiveSupporter: Boolean = false,
    val donationNeverAsk: Boolean = false,
    val donationShowCount: Int = 0,
    val lastDonationPromptMs: Long = 0L,
    val lastDonationBannerDismissMs: Long = 0L,
    val lastCelebratedMilestone: Int = 0,

    // App Update state
    val availableUpdateVersionCode: Int = 0,
    val availableUpdateVersionName: String = "",
    val lastDismissedUpdateVersionCode: Int = 0,
    val updateDismissCountForVersion: Int = 0,
    val lastUpdatePromptMs: Long = 0L,
    val updateNeverAskForVersionCode: Int = 0,
    val lastUpdateCheckMs: Long = 0L
)

/**
 * Pure, stateless decision engine for contextual in-app suggestions.
 * Combines hard anti-annoyance guardrails, fatigue backoff, rolling 30-day caps,
 * weighted readiness scoring, and anti-redundancy rotation.
 */
object SuggestionDecisionEngine {

    /**
     * Effective global cooldown scales exponentially when a user repeatedly dismisses prompts:
     * 0 dismissals -> 1x (21d), 1 dismissal -> 2x (42d), 2+ dismissals -> 4x (84d).
     */
    fun effectiveGlobalCooldownDays(
        state: SuggestionStateSnapshot,
        config: SuggestionPolicyConfig = SuggestionPolicyConfig()
    ): Int {
        val multiplier = 1 shl min(state.consecutiveDismissCount.coerceAtLeast(0), 2)
        return config.globalCooldownDays * multiplier
    }

    /**
     * Returns remaining cooldown days before another auto pop-up can even be considered.
     */
    fun remainingGlobalCooldownDays(
        state: SuggestionStateSnapshot,
        nowMs: Long,
        config: SuggestionPolicyConfig = SuggestionPolicyConfig()
    ): Int {
        if (state.lastAnyPromptMs <= 0L) return 0
        val effectiveDays = effectiveGlobalCooldownDays(state, config)
        val cooldownEndMs = state.lastAnyPromptMs + effectiveDays * MS_PER_DAY
        val rollingCutoffMs = nowMs - 30L * MS_PER_DAY
        val recentIn30Days = state.recentPromptTimestampsMs.filter { it > rollingCutoffMs }.sorted()
        val rollingEndMs = if (recentIn30Days.size >= config.maxPromptsPer30Days) {
            recentIn30Days.first() + 30L * MS_PER_DAY
        } else {
            0L
        }
        val effectiveEndMs = maxOf(cooldownEndMs, rollingEndMs)
        val remainingMs = (effectiveEndMs - nowMs).coerceAtLeast(0L)
        return ((remainingMs + MS_PER_DAY - 1) / MS_PER_DAY).toInt()
    }

    /**
     * Computes a 0..100 satisfaction & readiness score for deciding whether now is a high-delight moment.
     */
    fun computeReadinessScore(
        state: SuggestionStateSnapshot,
        triggerEvent: AppEventType,
        nowMs: Long
    ): Int {
        val daysSinceInstall = if (state.firstInstallMs > 0L) {
            ((nowMs - state.firstInstallMs) / MS_PER_DAY).coerceAtLeast(0L).toInt()
        } else {
            0
        }
        val installScore = (daysSinceInstall * 3).coerceAtMost(25)
        val sessionScore = (state.sessionCount * 4).coerceAtMost(25)
        val valueScore = (state.successfulQuoteCount * 5).coerceAtMost(30)
        val momentScore = triggerEvent.delightWeight.coerceAtMost(25)
        val fatiguePenalty = (state.consecutiveDismissCount * 10).coerceAtMost(20)
        return (installScore + sessionScore + valueScore + momentScore - fatiguePenalty).coerceIn(0, 100)
    }

    fun decideSuggestion(
        state: SuggestionStateSnapshot,
        triggerEvent: AppEventType,
        nowMs: Long,
        runtime: SuggestionRuntimeContext = SuggestionRuntimeContext(),
        config: SuggestionPolicyConfig = SuggestionPolicyConfig()
    ): InAppSuggestionType? {
        // 1. Respect global user opt-out
        if (!state.autoSuggestionsEnabled) return null

        // 2. Hard UI guardrails: never interrupt splash, AI loading, or blocking modals
        if (runtime.isSplashVisible || runtime.isAiBusy || runtime.hasBlockingModalOpen) {
            return null
        }

        // 3. Never show any popup on cold APP_OPEN / app launch
        if (triggerEvent == AppEventType.APP_OPEN) {
            return null
        }

        // 4. Max 1 prompt per session
        if (state.promptsShownThisSession >= config.maxPromptsPerSession) {
            return null
        }

        // 5. Session warm-up guard: never pop up right after launch
        if (state.currentSessionStartMs > 0L) {
            val elapsedMs = nowMs - state.currentSessionStartMs
            if (elapsedMs < config.minSessionElapsedSeconds * MS_PER_SECOND) {
                return null
            }
        }

        // 6. Suppress after any error (rest of session + 2-hour cooldown window)
        if (config.suppressRestOfSessionOnError && state.hadErrorThisSession) {
            return null
        }
        if (state.lastErrorMs > 0L && (nowMs - state.lastErrorMs) < config.errorSuppressionMinutes * MS_PER_MINUTE) {
            return null
        }

        // 7. Rolling 30-day cap across ALL prompt types
        val rollingCutoffMs = nowMs - 30L * MS_PER_DAY
        val recentPrompts30d = state.recentPromptTimestampsMs.count { it > rollingCutoffMs }
        if (recentPrompts30d >= config.maxPromptsPer30Days) {
            return null
        }

        // 8. Global cooldown with exponential dismiss-fatigue backoff
        val globalCooldownDays = effectiveGlobalCooldownDays(state, config)
        if (state.lastAnyPromptMs > 0L && (nowMs - state.lastAnyPromptMs) < globalCooldownDays * MS_PER_DAY) {
            return null
        }

        // Priority 1: Genuine app update (only when newer version code exists & session is settled)
        if (isUpdateEligible(state, triggerEvent, nowMs, runtime, config)) {
            return InAppSuggestionType.UPDATE
        }

        // Readiness gate for non-update suggestions (Rate, Share, Pro, Donate)
        val readinessScore = computeReadinessScore(state, triggerEvent, nowMs)
        if (readinessScore < config.minReadinessScore) {
            return null
        }

        // Build eligible contextual candidates (prioritize core Rate & Share before Pro/Donate)
        val candidates = buildList {
            if (isRateEligible(state, triggerEvent, nowMs, config)) {
                add(InAppSuggestionType.RATE)
            }
            if (isShareEligible(state, triggerEvent, nowMs, config)) {
                add(InAppSuggestionType.SHARE)
            }
            if (isProUpgradeEligible(state, triggerEvent, nowMs, runtime, config)) {
                add(InAppSuggestionType.PRO_UPGRADE)
            }
            if (isDonatePromptEligible(state, triggerEvent, nowMs, runtime, config)) {
                add(InAppSuggestionType.DONATE)
            }
        }
        if (candidates.isEmpty()) return null

        // Anti-redundancy rotation: prefer a suggestion type different from the last shown one
        val nonRedundant = candidates.firstOrNull { it != state.lastShownPromptType }
        if (nonRedundant != null) return nonRedundant

        return candidates.first()
    }

    /**
     * Home Screen Compact Banner criteria:
     * - Permanently disabled for Active Supporters or Never-Ask users
     * - 3+ successful operations, 3+ app launches, 2+ days since install
     * - Dismissing via X silences for 14 days
     */
    fun shouldShowDonationBanner(
        state: SuggestionStateSnapshot,
        nowMs: Long,
        config: SuggestionPolicyConfig = SuggestionPolicyConfig()
    ): Boolean {
        if (!state.autoSuggestionsEnabled || state.isActiveSupporter || state.donationNeverAsk) return false
        val daysSinceInstall = if (state.firstInstallMs > 0L) (nowMs - state.firstInstallMs) / MS_PER_DAY else 0L
        if (daysSinceInstall < config.donationBannerMinDaysSinceInstall) return false
        if (state.sessionCount < config.donationBannerMinSessions) return false
        if (state.successfulQuoteCount < config.donationBannerMinSuccessfulQuotes) return false
        if (state.lastDonationBannerDismissMs > 0L &&
            (nowMs - state.lastDonationBannerDismissMs) < config.donationBannerDismissCooldownDays * MS_PER_DAY
        ) {
            return false
        }
        return true
    }

    /**
     * Detects newly reached milestone thresholds (10, 25, 50) for non-supporters.
     */
    fun detectUncelebratedMilestone(
        state: SuggestionStateSnapshot,
        config: SuggestionPolicyConfig = SuggestionPolicyConfig()
    ): Int? {
        if (!state.autoSuggestionsEnabled || state.isActiveSupporter || state.donationNeverAsk) return null
        return config.milestoneThresholds
            .filter { state.successfulQuoteCount >= it && it > state.lastCelebratedMilestone }
            .maxOrNull()
    }

    private fun isUpdateEligible(
        state: SuggestionStateSnapshot,
        triggerEvent: AppEventType,
        nowMs: Long,
        runtime: SuggestionRuntimeContext,
        config: SuggestionPolicyConfig
    ): Boolean {
        val targetVer = state.availableUpdateVersionCode
        if (targetVer <= runtime.currentVersionCode) return false
        if (state.updateNeverAskForVersionCode == targetVer) return false
        if (state.sessionCount < 2) return false

        val sessionElapsedMs = if (state.currentSessionStartMs > 0L) nowMs - state.currentSessionStartMs else 0L
        if (sessionElapsedMs < config.minSessionElapsedSecondsForUpdate * MS_PER_SECOND) return false
        if (triggerEvent != AppEventType.SCREEN_VIEW && !triggerEvent.isPositiveDelight) return false

        val sameVersionDismisses = if (state.lastDismissedUpdateVersionCode == targetVer) {
            state.updateDismissCountForVersion
        } else {
            0
        }
        if (sameVersionDismisses >= config.updateMaxDismissPerVersion) return false

        if (state.lastUpdatePromptMs > 0L && state.lastDismissedUpdateVersionCode == targetVer) {
            val cooldownDays = if (sameVersionDismisses <= 1) {
                config.updateDismissCooldownDays
            } else {
                config.updateSecondDismissCooldownDays
            }
            if ((nowMs - state.lastUpdatePromptMs) < cooldownDays * MS_PER_DAY) return false
        }
        return true
    }

    private fun isRateEligible(
        state: SuggestionStateSnapshot,
        triggerEvent: AppEventType,
        nowMs: Long,
        config: SuggestionPolicyConfig
    ): Boolean {
        if (!triggerEvent.isPositiveDelight) return false
        if (state.rateCompleted || state.rateNeverAsk) return false
        if (state.rateShowCount >= config.rateMaxLifetimeShows) return false

        val daysSinceInstall = if (state.firstInstallMs > 0L) (nowMs - state.firstInstallMs) / MS_PER_DAY else 0L
        if (daysSinceInstall < config.rateMinDaysSinceInstall) return false
        if (state.sessionCount < config.rateMinSessions) return false
        if (state.successfulQuoteCount < config.rateMinSuccessfulQuotes) return false

        if (state.lastRatePromptMs > 0L) {
            val cooldownDays = if (state.rateShowCount <= 1) {
                config.rateFirstDismissCooldownDays
            } else {
                config.rateSecondDismissCooldownDays
            }
            if ((nowMs - state.lastRatePromptMs) < cooldownDays * MS_PER_DAY) return false
        }
        return true
    }

    private fun isShareEligible(
        state: SuggestionStateSnapshot,
        triggerEvent: AppEventType,
        nowMs: Long,
        config: SuggestionPolicyConfig
    ): Boolean {
        if (!triggerEvent.isShareableWin) return false
        if (state.shareCompleted || state.shareNeverAsk) return false
        if (state.shareShowCount >= config.shareMaxLifetimeShows) return false

        val daysSinceInstall = if (state.firstInstallMs > 0L) (nowMs - state.firstInstallMs) / MS_PER_DAY else 0L
        if (daysSinceInstall < config.shareMinDaysSinceInstall) return false
        if (state.sessionCount < config.shareMinSessions) return false
        if (state.successfulQuoteCount < config.shareMinSuccessfulQuotes) return false

        if (state.lastSharePromptMs > 0L) {
            val cooldownDays = if (state.shareShowCount <= 1) {
                config.shareFirstDismissCooldownDays
            } else {
                config.shareSecondDismissCooldownDays
            }
            if ((nowMs - state.lastSharePromptMs) < cooldownDays * MS_PER_DAY) return false
        }
        return true
    }

    private fun isProUpgradeEligible(
        state: SuggestionStateSnapshot,
        triggerEvent: AppEventType,
        nowMs: Long,
        runtime: SuggestionRuntimeContext,
        config: SuggestionPolicyConfig
    ): Boolean {
        if (runtime.isProOrByokActive) return false
        if (state.proUpgradeCompleted || state.proUpgradeNeverAsk) return false
        if (state.proUpgradeShowCount >= config.proMaxLifetimeShows) return false
        if (!triggerEvent.isProIntentSignal) return false

        val daysSinceInstall = if (state.firstInstallMs > 0L) (nowMs - state.firstInstallMs) / MS_PER_DAY else 0L
        if (daysSinceInstall < config.proMinDaysSinceInstall) return false
        if (state.sessionCount < config.proMinSessions) return false

        val meetsEngagement = state.successfulQuoteCount >= config.proMinSuccessfulQuotes || runtime.isQuotaNearOrExhausted
        if (!meetsEngagement) return false

        if (state.lastProUpgradePromptMs > 0L) {
            val cooldownDays = if (state.proUpgradeShowCount <= 1) {
                config.proFirstDismissCooldownDays
            } else {
                config.proSecondDismissCooldownDays
            }
            if ((nowMs - state.lastProUpgradePromptMs) < cooldownDays * MS_PER_DAY) return false
        }
        return true
    }

    private fun isDonatePromptEligible(
        state: SuggestionStateSnapshot,
        triggerEvent: AppEventType,
        nowMs: Long,
        runtime: SuggestionRuntimeContext,
        config: SuggestionPolicyConfig
    ): Boolean {
        if (runtime.isProOrByokActive) return false
        if (!triggerEvent.isPositiveDelight) return false
        if (state.isActiveSupporter || state.donationNeverAsk) return false
        if (state.donationShowCount >= config.donationMaxLifetimeShows) return false

        val daysSinceInstall = if (state.firstInstallMs > 0L) (nowMs - state.firstInstallMs) / MS_PER_DAY else 0L
        if (daysSinceInstall < config.donationMinDaysSinceInstall) return false
        if (state.sessionCount < config.donationMinSessions) return false
        if (state.successfulQuoteCount < config.donationMinSuccessfulQuotes) return false

        if (state.lastDonationPromptMs > 0L &&
            (nowMs - state.lastDonationPromptMs) < config.donationDismissCooldownDays * MS_PER_DAY
        ) {
            return false
        }
        return true
    }
}

/**
 * Jetpack Preferences DataStore-backed manager that tracks structured app event logs
 * (launches, screens, quotes, exports, AI features, errors, prompt outcomes) and schedules
 * ultra-low-frequency contextual auto pop-up suggestions (Update, Rate App, Share App, Pro, Donate).
 */
class InAppSuggestionManager internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val config: SuggestionPolicyConfig = SuggestionPolicyConfig()
) {
    constructor(
        context: Context,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        clockMs: () -> Long = { System.currentTimeMillis() },
        config: SuggestionPolicyConfig = SuggestionPolicyConfig()
    ) : this(
        dataStore = context.applicationContext.inAppSuggestionDataStore,
        scope = scope,
        clockMs = clockMs,
        config = config
    )

    private object Keys {
        val AUTO_SUGGESTIONS_ENABLED = booleanPreferencesKey("auto_suggestions_enabled")
        val FIRST_INSTALL_MS = longPreferencesKey("first_install_ms")
        val SESSION_COUNT = intPreferencesKey("session_count")
        val CURRENT_SESSION_START_MS = longPreferencesKey("current_session_start_ms")
        val SUCCESSFUL_QUOTE_COUNT = intPreferencesKey("successful_quote_count")
        val SHAREABLE_WIN_COUNT = intPreferencesKey("shareable_win_count")
        val LAST_ERROR_MS = longPreferencesKey("last_error_ms")
        val LAST_ANY_PROMPT_MS = longPreferencesKey("last_any_prompt_ms")
        val RECENT_PROMPT_TIMESTAMPS = stringPreferencesKey("recent_prompt_timestamps")
        val CONSECUTIVE_DISMISS_COUNT = intPreferencesKey("consecutive_dismiss_count")
        val LAST_SHOWN_PROMPT_TYPE = stringPreferencesKey("last_shown_prompt_type")

        val RATE_COMPLETED = booleanPreferencesKey("rate_completed")
        val RATE_NEVER_ASK = booleanPreferencesKey("rate_never_ask")
        val RATE_SHOW_COUNT = intPreferencesKey("rate_show_count")
        val LAST_RATE_PROMPT_MS = longPreferencesKey("last_rate_prompt_ms")

        val SHARE_COMPLETED = booleanPreferencesKey("share_completed")
        val SHARE_NEVER_ASK = booleanPreferencesKey("share_never_ask")
        val SHARE_SHOW_COUNT = intPreferencesKey("share_show_count")
        val LAST_SHARE_PROMPT_MS = longPreferencesKey("last_share_prompt_ms")

        val PRO_COMPLETED = booleanPreferencesKey("pro_completed")
        val PRO_NEVER_ASK = booleanPreferencesKey("pro_never_ask")
        val PRO_SHOW_COUNT = intPreferencesKey("pro_show_count")
        val LAST_PRO_PROMPT_MS = longPreferencesKey("last_pro_prompt_ms")

        val IS_ACTIVE_SUPPORTER = booleanPreferencesKey("is_active_supporter")
        val DONATION_NEVER_ASK = booleanPreferencesKey("donation_never_ask")
        val DONATION_SHOW_COUNT = intPreferencesKey("donation_show_count")
        val LAST_DONATION_PROMPT_MS = longPreferencesKey("last_donation_prompt_ms")
        val LAST_DONATION_BANNER_DISMISS_MS = longPreferencesKey("last_donation_banner_dismiss_ms")
        val LAST_CELEBRATED_MILESTONE = intPreferencesKey("last_celebrated_milestone")

        val AVAIL_UPDATE_CODE = intPreferencesKey("avail_update_code")
        val AVAIL_UPDATE_NAME = stringPreferencesKey("avail_update_name")
        val LAST_DISMISSED_UPDATE_CODE = intPreferencesKey("last_dismissed_update_code")
        val UPDATE_DISMISS_COUNT = intPreferencesKey("update_dismiss_count")
        val LAST_UPDATE_PROMPT_MS = longPreferencesKey("last_update_prompt_ms")
        val UPDATE_NEVER_ASK_CODE = intPreferencesKey("update_never_ask_code")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")

        val EVENT_LOG_SERIALIZED = stringPreferencesKey("event_log_serialized")
    }

    private val mutex = Mutex()

    @Volatile
    private var promptsShownThisSession: Int = 0

    @Volatile
    private var hadErrorThisSession: Boolean = false

    private val _state = MutableStateFlow(SuggestionStateSnapshot())
    val state: StateFlow<SuggestionStateSnapshot> = _state.asStateFlow()

    private val _activeSuggestion = MutableStateFlow<InAppSuggestionType?>(null)
    val activeSuggestion: StateFlow<InAppSuggestionType?> = _activeSuggestion.asStateFlow()

    private val _activeMilestone = MutableStateFlow<Int?>(null)
    val activeMilestone: StateFlow<Int?> = _activeMilestone.asStateFlow()

    private val _recentEvents = MutableStateFlow<List<LoggedAppEvent>>(emptyList())
    val recentEvents: StateFlow<List<LoggedAppEvent>> = _recentEvents.asStateFlow()

    init {
        scope.launch {
            dataStore.data
                .catch { ex ->
                    if (ex is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw ex
                    }
                }
                .map { prefs -> prefsToSnapshot(prefs) to decodeEventLog(prefs[Keys.EVENT_LOG_SERIALIZED]) }
                .collect { (snapshot, events) ->
                    _state.value = snapshot
                    _recentEvents.value = events
                }
        }
    }

    fun recordAppLaunch() {
        scope.launch { recordAppLaunchSuspend() }
    }

    suspend fun recordAppLaunchSuspend() = mutex.withLock {
        val now = clockMs()
        promptsShownThisSession = 0
        hadErrorThisSession = false
        dataStore.edit { prefs ->
            val currentInstall = prefs[Keys.FIRST_INSTALL_MS] ?: 0L
            if (currentInstall <= 0L) {
                prefs[Keys.FIRST_INSTALL_MS] = now
            }
            val nextSession = (prefs[Keys.SESSION_COUNT] ?: 0) + 1
            prefs[Keys.SESSION_COUNT] = nextSession
            prefs[Keys.CURRENT_SESSION_START_MS] = now
            appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.APP_OPEN, "launch=$nextSession"))
        }
        refreshMemorySnapshot()
    }

    fun setAutoSuggestionsEnabled(enabled: Boolean) {
        scope.launch { setAutoSuggestionsEnabledSuspend(enabled) }
    }

    suspend fun setAutoSuggestionsEnabledSuspend(enabled: Boolean) = mutex.withLock {
        val now = clockMs()
        dataStore.edit { prefs ->
            prefs[Keys.AUTO_SUGGESTIONS_ENABLED] = enabled
            appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.AUTO_SUGGESTIONS_TOGGLED, "enabled=$enabled"))
        }
        if (!enabled) {
            _activeSuggestion.value = null
            _activeMilestone.value = null
        }
        refreshMemorySnapshot()
    }

    fun setAvailableUpdateVersion(versionCode: Int, versionName: String) {
        scope.launch { setAvailableUpdateVersionSuspend(versionCode, versionName) }
    }

    suspend fun setAvailableUpdateVersionSuspend(versionCode: Int, versionName: String) = mutex.withLock {
        val now = clockMs()
        dataStore.edit { prefs ->
            prefs[Keys.AVAIL_UPDATE_CODE] = versionCode
            prefs[Keys.AVAIL_UPDATE_NAME] = versionName
            prefs[Keys.LAST_UPDATE_CHECK_MS] = now
            appendEventInPrefs(
                prefs,
                LoggedAppEvent(now, AppEventType.UPDATE_CHECKED, "remote=$versionCode($versionName)")
            )
        }
        refreshMemorySnapshot()
    }

    fun recordUpdateCheckTimestamp(detail: String) {
        scope.launch {
            mutex.withLock {
                val now = clockMs()
                dataStore.edit { prefs ->
                    prefs[Keys.LAST_UPDATE_CHECK_MS] = now
                    appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.UPDATE_CHECKED, detail))
                }
                refreshMemorySnapshot()
            }
        }
    }

    fun logEvent(
        type: AppEventType,
        detail: String = "",
        runtime: SuggestionRuntimeContext = SuggestionRuntimeContext()
    ) {
        scope.launch { logEventSuspend(type, detail, runtime) }
    }

    suspend fun logEventSuspend(
        type: AppEventType,
        detail: String = "",
        runtime: SuggestionRuntimeContext = SuggestionRuntimeContext()
    ): InAppSuggestionType? = mutex.withLock {
        val now = clockMs()
        var candidate: InAppSuggestionType? = null

        dataStore.edit { prefs ->
            if ((prefs[Keys.FIRST_INSTALL_MS] ?: 0L) <= 0L) {
                prefs[Keys.FIRST_INSTALL_MS] = now
            }
            when {
                type == AppEventType.ERROR_OCCURRED -> {
                    prefs[Keys.LAST_ERROR_MS] = now
                    hadErrorThisSession = true
                }
                type.isPositiveDelight -> {
                    prefs[Keys.SUCCESSFUL_QUOTE_COUNT] = (prefs[Keys.SUCCESSFUL_QUOTE_COUNT] ?: 0) + 1
                    if (type.isShareableWin) {
                        prefs[Keys.SHAREABLE_WIN_COUNT] = (prefs[Keys.SHAREABLE_WIN_COUNT] ?: 0) + 1
                    }
                }
            }
            appendEventInPrefs(prefs, LoggedAppEvent(now, type, detail))

            if (_activeSuggestion.value == null) {
                val snapshot = prefsToSnapshot(prefs)
                val decision = SuggestionDecisionEngine.decideSuggestion(
                    state = snapshot,
                    triggerEvent = type,
                    nowMs = now,
                    runtime = runtime,
                    config = config
                )
                if (decision != null) {
                    candidate = decision
                    promptsShownThisSession += 1
                    prefs[Keys.LAST_ANY_PROMPT_MS] = now
                    val updatedHistory = (decodeTimestamps(prefs[Keys.RECENT_PROMPT_TIMESTAMPS]) + now)
                        .takeLast(MAX_PROMPT_HISTORY_SIZE)
                    prefs[Keys.RECENT_PROMPT_TIMESTAMPS] = encodeTimestamps(updatedHistory)
                    prefs[Keys.LAST_SHOWN_PROMPT_TYPE] = decision.name
                    when (decision) {
                        InAppSuggestionType.UPDATE -> {
                            prefs[Keys.LAST_UPDATE_PROMPT_MS] = now
                        }
                        InAppSuggestionType.RATE -> {
                            prefs[Keys.LAST_RATE_PROMPT_MS] = now
                            prefs[Keys.RATE_SHOW_COUNT] = (prefs[Keys.RATE_SHOW_COUNT] ?: 0) + 1
                        }
                        InAppSuggestionType.SHARE -> {
                            prefs[Keys.LAST_SHARE_PROMPT_MS] = now
                            prefs[Keys.SHARE_SHOW_COUNT] = (prefs[Keys.SHARE_SHOW_COUNT] ?: 0) + 1
                        }
                        InAppSuggestionType.PRO_UPGRADE -> {
                            prefs[Keys.LAST_PRO_PROMPT_MS] = now
                            prefs[Keys.PRO_SHOW_COUNT] = (prefs[Keys.PRO_SHOW_COUNT] ?: 0) + 1
                        }
                        InAppSuggestionType.DONATE -> {
                            prefs[Keys.LAST_DONATION_PROMPT_MS] = now
                            prefs[Keys.DONATION_SHOW_COUNT] = (prefs[Keys.DONATION_SHOW_COUNT] ?: 0) + 1
                        }
                    }
                    appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.PROMPT_SHOWN, decision.name))
                }
            }
        }

        refreshMemorySnapshot()
        if (candidate != null) {
            _activeSuggestion.value = candidate
        } else if (type.isPositiveDelight &&
            !runtime.isSplashVisible &&
            !runtime.isAiBusy &&
            !runtime.hasBlockingModalOpen &&
            !hadErrorThisSession &&
            _activeSuggestion.value == null
        ) {
            val milestone = SuggestionDecisionEngine.detectUncelebratedMilestone(_state.value, config)
            if (milestone != null) {
                dataStore.edit { prefs ->
                    prefs[Keys.LAST_CELEBRATED_MILESTONE] = milestone
                    appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.MILESTONE_REACHED, "count=$milestone"))
                }
                refreshMemorySnapshot()
                _activeMilestone.value = milestone
            }
        }
        return candidate
    }

    fun onSuggestionAccepted(type: InAppSuggestionType) {
        scope.launch { onSuggestionAcceptedSuspend(type) }
    }

    suspend fun onSuggestionAcceptedSuspend(type: InAppSuggestionType) = mutex.withLock {
        val now = clockMs()
        dataStore.edit { prefs ->
            prefs[Keys.CONSECUTIVE_DISMISS_COUNT] = 0
            when (type) {
                InAppSuggestionType.UPDATE -> {
                    prefs[Keys.LAST_DISMISSED_UPDATE_CODE] = prefs[Keys.AVAIL_UPDATE_CODE] ?: 0
                }
                InAppSuggestionType.RATE -> {
                    prefs[Keys.RATE_COMPLETED] = true
                }
                InAppSuggestionType.SHARE -> {
                    prefs[Keys.SHARE_COMPLETED] = true
                }
                InAppSuggestionType.PRO_UPGRADE -> {
                    prefs[Keys.PRO_COMPLETED] = true
                }
                InAppSuggestionType.DONATE -> {
                    prefs[Keys.LAST_DONATION_PROMPT_MS] = now
                }
            }
            appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.PROMPT_ACCEPTED, type.name))
        }
        refreshMemorySnapshot()
        _activeSuggestion.value = null
    }

    fun onSuggestionDismissed(type: InAppSuggestionType) {
        scope.launch { onSuggestionDismissedSuspend(type) }
    }

    suspend fun onSuggestionDismissedSuspend(type: InAppSuggestionType) = mutex.withLock {
        val now = clockMs()
        dataStore.edit { prefs ->
            prefs[Keys.CONSECUTIVE_DISMISS_COUNT] = ((prefs[Keys.CONSECUTIVE_DISMISS_COUNT] ?: 0) + 1).coerceAtMost(5)
            when (type) {
                InAppSuggestionType.UPDATE -> {
                    val targetVer = prefs[Keys.AVAIL_UPDATE_CODE] ?: 0
                    val prevCode = prefs[Keys.LAST_DISMISSED_UPDATE_CODE] ?: 0
                    val nextCount = if (prevCode == targetVer) {
                        (prefs[Keys.UPDATE_DISMISS_COUNT] ?: 0) + 1
                    } else {
                        1
                    }
                    prefs[Keys.LAST_DISMISSED_UPDATE_CODE] = targetVer
                    prefs[Keys.UPDATE_DISMISS_COUNT] = nextCount
                    prefs[Keys.LAST_UPDATE_PROMPT_MS] = now
                }
                InAppSuggestionType.RATE -> {
                    prefs[Keys.LAST_RATE_PROMPT_MS] = now
                }
                InAppSuggestionType.SHARE -> {
                    prefs[Keys.LAST_SHARE_PROMPT_MS] = now
                }
                InAppSuggestionType.PRO_UPGRADE -> {
                    prefs[Keys.LAST_PRO_PROMPT_MS] = now
                }
                InAppSuggestionType.DONATE -> {
                    prefs[Keys.LAST_DONATION_PROMPT_MS] = now
                }
            }
            appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.PROMPT_DISMISSED, type.name))
        }
        refreshMemorySnapshot()
        _activeSuggestion.value = null
    }

    fun onSuggestionNeverAsk(type: InAppSuggestionType) {
        scope.launch { onSuggestionNeverAskSuspend(type) }
    }

    suspend fun onSuggestionNeverAskSuspend(type: InAppSuggestionType) = mutex.withLock {
        val now = clockMs()
        dataStore.edit { prefs ->
            prefs[Keys.CONSECUTIVE_DISMISS_COUNT] = ((prefs[Keys.CONSECUTIVE_DISMISS_COUNT] ?: 0) + 1).coerceAtMost(5)
            when (type) {
                InAppSuggestionType.UPDATE -> {
                    prefs[Keys.UPDATE_NEVER_ASK_CODE] = prefs[Keys.AVAIL_UPDATE_CODE] ?: 0
                }
                InAppSuggestionType.RATE -> {
                    prefs[Keys.RATE_NEVER_ASK] = true
                }
                InAppSuggestionType.SHARE -> {
                    prefs[Keys.SHARE_NEVER_ASK] = true
                }
                InAppSuggestionType.PRO_UPGRADE -> {
                    prefs[Keys.PRO_NEVER_ASK] = true
                }
                InAppSuggestionType.DONATE -> {
                    prefs[Keys.DONATION_NEVER_ASK] = true
                }
            }
            appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.PROMPT_NEVER_ASK, type.name))
        }
        refreshMemorySnapshot()
        _activeSuggestion.value = null
    }

    fun dismissDonationBanner() {
        scope.launch { dismissDonationBannerSuspend() }
    }

    suspend fun dismissDonationBannerSuspend() = mutex.withLock {
        val now = clockMs()
        dataStore.edit { prefs ->
            prefs[Keys.LAST_DONATION_BANNER_DISMISS_MS] = now
            appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.DONATION_BANNER_DISMISSED, "cooldown=14d"))
        }
        refreshMemorySnapshot()
    }

    fun markActiveSupporter(detail: String = "play_billing") {
        scope.launch { markActiveSupporterSuspend(detail) }
    }

    suspend fun markActiveSupporterSuspend(detail: String = "play_billing") = mutex.withLock {
        val now = clockMs()
        dataStore.edit { prefs ->
            prefs[Keys.IS_ACTIVE_SUPPORTER] = true
            appendEventInPrefs(prefs, LoggedAppEvent(now, AppEventType.DONATION_COMPLETED, detail))
        }
        refreshMemorySnapshot()
        if (_activeSuggestion.value == InAppSuggestionType.DONATE) {
            _activeSuggestion.value = null
        }
        _activeMilestone.value = null
    }

    fun dismissActiveMilestone() {
        _activeMilestone.value = null
    }

    fun shouldShowDonationBannerNow(): Boolean {
        return SuggestionDecisionEngine.shouldShowDonationBanner(_state.value, clockMs(), config)
    }

    fun remainingCooldownDaysNow(): Int {
        return SuggestionDecisionEngine.remainingGlobalCooldownDays(_state.value, clockMs(), config)
    }

    private suspend fun refreshMemorySnapshot() {
        val prefs = dataStore.data
            .catch { ex -> if (ex is IOException) emit(emptyPreferences()) else throw ex }
            .first()
        _state.value = prefsToSnapshot(prefs)
        _recentEvents.value = decodeEventLog(prefs[Keys.EVENT_LOG_SERIALIZED])
    }

    private fun prefsToSnapshot(prefs: Preferences): SuggestionStateSnapshot {
        val lastType = prefs[Keys.LAST_SHOWN_PROMPT_TYPE]
            ?.let { raw -> runCatching { InAppSuggestionType.valueOf(raw) }.getOrNull() }
        return SuggestionStateSnapshot(
            autoSuggestionsEnabled = prefs[Keys.AUTO_SUGGESTIONS_ENABLED] ?: true,
            firstInstallMs = prefs[Keys.FIRST_INSTALL_MS] ?: 0L,
            sessionCount = prefs[Keys.SESSION_COUNT] ?: 0,
            currentSessionStartMs = prefs[Keys.CURRENT_SESSION_START_MS] ?: 0L,
            promptsShownThisSession = promptsShownThisSession,
            hadErrorThisSession = hadErrorThisSession,
            successfulQuoteCount = prefs[Keys.SUCCESSFUL_QUOTE_COUNT] ?: 0,
            shareableWinCount = prefs[Keys.SHAREABLE_WIN_COUNT] ?: 0,
            lastErrorMs = prefs[Keys.LAST_ERROR_MS] ?: 0L,
            lastAnyPromptMs = prefs[Keys.LAST_ANY_PROMPT_MS] ?: 0L,
            recentPromptTimestampsMs = decodeTimestamps(prefs[Keys.RECENT_PROMPT_TIMESTAMPS]),
            consecutiveDismissCount = prefs[Keys.CONSECUTIVE_DISMISS_COUNT] ?: 0,
            lastShownPromptType = lastType,
            rateCompleted = prefs[Keys.RATE_COMPLETED] ?: false,
            rateNeverAsk = prefs[Keys.RATE_NEVER_ASK] ?: false,
            rateShowCount = prefs[Keys.RATE_SHOW_COUNT] ?: 0,
            lastRatePromptMs = prefs[Keys.LAST_RATE_PROMPT_MS] ?: 0L,
            shareCompleted = prefs[Keys.SHARE_COMPLETED] ?: false,
            shareNeverAsk = prefs[Keys.SHARE_NEVER_ASK] ?: false,
            shareShowCount = prefs[Keys.SHARE_SHOW_COUNT] ?: 0,
            lastSharePromptMs = prefs[Keys.LAST_SHARE_PROMPT_MS] ?: 0L,
            proUpgradeCompleted = prefs[Keys.PRO_COMPLETED] ?: false,
            proUpgradeNeverAsk = prefs[Keys.PRO_NEVER_ASK] ?: false,
            proUpgradeShowCount = prefs[Keys.PRO_SHOW_COUNT] ?: 0,
            lastProUpgradePromptMs = prefs[Keys.LAST_PRO_PROMPT_MS] ?: 0L,
            isActiveSupporter = prefs[Keys.IS_ACTIVE_SUPPORTER] ?: false,
            donationNeverAsk = prefs[Keys.DONATION_NEVER_ASK] ?: false,
            donationShowCount = prefs[Keys.DONATION_SHOW_COUNT] ?: 0,
            lastDonationPromptMs = prefs[Keys.LAST_DONATION_PROMPT_MS] ?: 0L,
            lastDonationBannerDismissMs = prefs[Keys.LAST_DONATION_BANNER_DISMISS_MS] ?: 0L,
            lastCelebratedMilestone = prefs[Keys.LAST_CELEBRATED_MILESTONE] ?: 0,
            availableUpdateVersionCode = prefs[Keys.AVAIL_UPDATE_CODE] ?: BuildConfig.VERSION_CODE,
            availableUpdateVersionName = prefs[Keys.AVAIL_UPDATE_NAME] ?: BuildConfig.VERSION_NAME,
            lastDismissedUpdateVersionCode = prefs[Keys.LAST_DISMISSED_UPDATE_CODE] ?: 0,
            updateDismissCountForVersion = prefs[Keys.UPDATE_DISMISS_COUNT] ?: 0,
            lastUpdatePromptMs = prefs[Keys.LAST_UPDATE_PROMPT_MS] ?: 0L,
            updateNeverAskForVersionCode = prefs[Keys.UPDATE_NEVER_ASK_CODE] ?: 0,
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
        )
    }

    private fun appendEventInPrefs(
        prefs: MutablePreferences,
        event: LoggedAppEvent
    ) {
        runCatching { Log.d(TAG, "event=${event.type.name} detail=${event.detail}") }
        val updated = (decodeEventLog(prefs[Keys.EVENT_LOG_SERIALIZED]) + event).takeLast(MAX_EVENT_LOG_SIZE)
        prefs[Keys.EVENT_LOG_SERIALIZED] = encodeEventLog(updated)
    }

    companion object {
        private const val FIELD_SEP = "\u001F"
        private const val RECORD_SEP = "\u001E"

        internal fun encodeTimestamps(timestamps: List<Long>): String {
            return timestamps.joinToString(",")
        }

        internal fun decodeTimestamps(raw: String?): List<Long> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(",").mapNotNull { it.trim().toLongOrNull() }
        }

        internal fun encodeEventLog(events: List<LoggedAppEvent>): String {
            return events.joinToString(RECORD_SEP) { ev ->
                val safeDetail = ev.detail.replace(FIELD_SEP, " ").replace(RECORD_SEP, " ")
                "${ev.timestampMs}$FIELD_SEP${ev.type.name}$FIELD_SEP$safeDetail"
            }
        }

        internal fun decodeEventLog(raw: String?): List<LoggedAppEvent> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(RECORD_SEP).mapNotNull { record ->
                val parts = record.split(FIELD_SEP)
                if (parts.size < 2) return@mapNotNull null
                val ts = parts[0].toLongOrNull() ?: return@mapNotNull null
                val type = runCatching { AppEventType.valueOf(parts[1]) }.getOrNull() ?: return@mapNotNull null
                val detail = parts.getOrNull(2).orEmpty()
                LoggedAppEvent(timestampMs = ts, type = type, detail = detail)
            }
        }
    }
}
