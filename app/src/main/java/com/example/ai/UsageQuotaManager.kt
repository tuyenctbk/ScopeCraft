package com.example.ai

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class UsageQuotaSnapshot(
    val dateIso: String = currentDayIso(),
    val dailyAllowance: Int = DEFAULT_DAILY_ALLOWANCE,
    val visionUsed: Int = 0,
    val textAiUsed: Int = 0,
    val advisorUsed: Int = 0,
    val previewUsed: Int = 0,
    val offlineBuiltCount: Int = 0,
    val bonusGraceCredits: Int = 0,
    val purchasedPackCredits: Int = 0,
    val graceClaimed: Boolean = false,
    val ecoLiteMode: Boolean = false,
    val fallbackCascadeCount: Int = 0,
    val isProActive: Boolean = false,
    val byokApiKey: String = ""
) {
    val totalCloudUsed: Int
        get() = visionUsed +
            textAiUsed +
            advisorUsed +
            (previewUsed * AiFeatureType.FINISH_PREVIEW.creditCost)

    val baseDailyAllowance: Int
        get() = if (isProActive) dailyAllowance * PRO_LIMIT_MULTIPLIER else dailyAllowance

    val effectiveDailyLimit: Int
        get() = baseDailyAllowance + bonusGraceCredits + purchasedPackCredits

    val remainingCredits: Int
        get() = if (byokApiKey.isNotBlank()) {
            Int.MAX_VALUE
        } else {
            (effectiveDailyLimit - totalCloudUsed).coerceAtLeast(0)
        }

    val usageRatio: Float
        get() = if (byokApiKey.isNotBlank()) {
            0f
        } else {
            totalCloudUsed.toFloat() / effectiveDailyLimit.coerceAtLeast(1).toFloat()
        }

    val isNearSoftLimit: Boolean
        get() = !isProActive &&
            byokApiKey.isBlank() &&
            remainingCredits > 0 &&
            usageRatio >= AiModelConfig.SOFT_NUDGE_THRESHOLD

    val isExhausted: Boolean
        get() = byokApiKey.isBlank() && remainingCredits <= 0

    val hasByokKey: Boolean
        get() = byokApiKey.isNotBlank()

    fun maskedByokKey(): String {
        val trimmed = byokApiKey.trim()
        if (trimmed.length <= 8) return if (trimmed.isEmpty()) "" else "••••"
        return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
    }

    fun resetCountdownHoursMinutes(nowMs: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffMinutes = ((cal.timeInMillis - nowMs) / 60_000L).coerceAtLeast(1L)
        return (diffMinutes / 60L) to (diffMinutes % 60L)
    }

    fun resetCountdownText(nowMs: Long = System.currentTimeMillis()): String {
        val (hours, mins) = resetCountdownHoursMinutes(nowMs)
        return "${hours}h ${mins}m"
    }

    companion object {
        const val DEFAULT_DAILY_ALLOWANCE = 5
        const val PRO_LIMIT_MULTIPLIER = 10
        const val PRO_DAILY_ALLOWANCE = DEFAULT_DAILY_ALLOWANCE * PRO_LIMIT_MULTIPLIER
        const val GRACE_CREDITS_GRANT = 3

        fun currentDayIso(nowMs: Long = System.currentTimeMillis()): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        }
    }
}

/**
 * Local-first quota ledger with automatic daily rollover reset, atomic deduct-with-refund,
 * +3 one-time grace credits, Eco Lite preference persistence, and optional BYOK storage.
 * Designed so cold starts render quota badges immediately without network latency.
 */
class UsageQuotaManager(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _quotaState = MutableStateFlow(loadAndRolloverIfNeeded())
    val quotaState: StateFlow<UsageQuotaSnapshot> = _quotaState.asStateFlow()

    @Synchronized
    fun refreshRollover(): UsageQuotaSnapshot {
        val current = loadAndRolloverIfNeeded()
        _quotaState.value = current
        return current
    }

    @Synchronized
    fun reserveCredit(feature: AiFeatureType): Boolean {
        val current = loadAndRolloverIfNeeded()
        if (!current.hasByokKey && current.remainingCredits < feature.creditCost) {
            _quotaState.value = current
            return false
        }
        val updated = when (feature) {
            AiFeatureType.VISION_ESTIMATE -> current.copy(visionUsed = current.visionUsed + 1)
            AiFeatureType.TEXT_ESTIMATE, AiFeatureType.VOICE_CLEANUP ->
                current.copy(textAiUsed = current.textAiUsed + 1)
            AiFeatureType.SCOPE_ADVISOR -> current.copy(advisorUsed = current.advisorUsed + 1)
            AiFeatureType.FINISH_PREVIEW -> current.copy(previewUsed = current.previewUsed + 1)
        }
        persist(updated)
        return true
    }

    @Synchronized
    fun refundCredit(feature: AiFeatureType) {
        val current = loadAndRolloverIfNeeded()
        val updated = when (feature) {
            AiFeatureType.VISION_ESTIMATE ->
                current.copy(visionUsed = (current.visionUsed - 1).coerceAtLeast(0))
            AiFeatureType.TEXT_ESTIMATE, AiFeatureType.VOICE_CLEANUP ->
                current.copy(textAiUsed = (current.textAiUsed - 1).coerceAtLeast(0))
            AiFeatureType.SCOPE_ADVISOR ->
                current.copy(advisorUsed = (current.advisorUsed - 1).coerceAtLeast(0))
            AiFeatureType.FINISH_PREVIEW ->
                current.copy(previewUsed = (current.previewUsed - 1).coerceAtLeast(0))
        }
        persist(updated)
    }

    @Synchronized
    fun claimDailyGraceCredits(): Boolean {
        val current = loadAndRolloverIfNeeded()
        if (current.graceClaimed) {
            _quotaState.value = current
            return false
        }
        val updated = current.copy(
            bonusGraceCredits = current.bonusGraceCredits + UsageQuotaSnapshot.GRACE_CREDITS_GRANT,
            graceClaimed = true
        )
        persist(updated)
        return true
    }

    @Synchronized
    fun setEcoLiteMode(enabled: Boolean) {
        val current = loadAndRolloverIfNeeded()
        persist(current.copy(ecoLiteMode = enabled))
    }

    @Synchronized
    fun recordCascadeToLite() {
        val current = loadAndRolloverIfNeeded()
        persist(current.copy(fallbackCascadeCount = current.fallbackCascadeCount + 1))
    }

    @Synchronized
    fun recordOfflineQuoteBuilt() {
        val current = loadAndRolloverIfNeeded()
        persist(current.copy(offlineBuiltCount = current.offlineBuiltCount + 1))
    }

    @Synchronized
    fun setProActive(active: Boolean) {
        val current = loadAndRolloverIfNeeded()
        persist(current.copy(isProActive = active))
    }

    @Synchronized
    fun addPurchasedCreditPack(credits: Int = 25) {
        val current = loadAndRolloverIfNeeded()
        persist(current.copy(purchasedPackCredits = current.purchasedPackCredits + credits))
    }

    @Synchronized
    fun saveByokApiKey(rawKey: String) {
        val current = loadAndRolloverIfNeeded()
        persist(current.copy(byokApiKey = rawKey.trim()))
    }

    @Synchronized
    private fun loadAndRolloverIfNeeded(): UsageQuotaSnapshot {
        val today = UsageQuotaSnapshot.currentDayIso()
        val storedDate = prefs.getString(KEY_DATE_ISO, today) ?: today
        val ecoLite = prefs.getBoolean(KEY_ECO_LITE, false)
        val purchasedCredits = prefs.getInt(KEY_PURCHASED_CREDITS, 0)
        val isPro = prefs.getBoolean(KEY_IS_PRO, false)
        val byokKey = prefs.getString(KEY_BYOK_KEY, "") ?: ""

        if (storedDate != today) {
            // Automatic daily rollover reset while preserving user preferences & non-expiring packs
            val reset = UsageQuotaSnapshot(
                dateIso = today,
                dailyAllowance = UsageQuotaSnapshot.DEFAULT_DAILY_ALLOWANCE,
                visionUsed = 0,
                textAiUsed = 0,
                advisorUsed = 0,
                previewUsed = 0,
                offlineBuiltCount = 0,
                bonusGraceCredits = 0,
                purchasedPackCredits = purchasedCredits,
                graceClaimed = false,
                ecoLiteMode = ecoLite,
                fallbackCascadeCount = 0,
                isProActive = isPro,
                byokApiKey = byokKey
            )
            persistToPrefs(reset)
            return reset
        }

        return UsageQuotaSnapshot(
            dateIso = storedDate,
            dailyAllowance = UsageQuotaSnapshot.DEFAULT_DAILY_ALLOWANCE,
            visionUsed = prefs.getInt(KEY_VISION_USED, 0),
            textAiUsed = prefs.getInt(KEY_TEXT_USED, 0),
            advisorUsed = prefs.getInt(KEY_ADVISOR_USED, 0),
            previewUsed = prefs.getInt(KEY_PREVIEW_USED, 0),
            offlineBuiltCount = prefs.getInt(KEY_OFFLINE_BUILT, 0),
            bonusGraceCredits = prefs.getInt(KEY_BONUS_GRACE, 0),
            purchasedPackCredits = purchasedCredits,
            graceClaimed = prefs.getBoolean(KEY_GRACE_CLAIMED, false),
            ecoLiteMode = ecoLite,
            fallbackCascadeCount = prefs.getInt(KEY_CASCADE_COUNT, 0),
            isProActive = isPro,
            byokApiKey = byokKey
        )
    }

    private fun persist(snapshot: UsageQuotaSnapshot) {
        persistToPrefs(snapshot)
        _quotaState.value = snapshot
    }

    private fun persistToPrefs(snapshot: UsageQuotaSnapshot) {
        prefs.edit()
            .putString(KEY_DATE_ISO, snapshot.dateIso)
            .putInt(KEY_VISION_USED, snapshot.visionUsed)
            .putInt(KEY_TEXT_USED, snapshot.textAiUsed)
            .putInt(KEY_ADVISOR_USED, snapshot.advisorUsed)
            .putInt(KEY_PREVIEW_USED, snapshot.previewUsed)
            .putInt(KEY_OFFLINE_BUILT, snapshot.offlineBuiltCount)
            .putInt(KEY_BONUS_GRACE, snapshot.bonusGraceCredits)
            .putInt(KEY_PURCHASED_CREDITS, snapshot.purchasedPackCredits)
            .putBoolean(KEY_GRACE_CLAIMED, snapshot.graceClaimed)
            .putBoolean(KEY_ECO_LITE, snapshot.ecoLiteMode)
            .putInt(KEY_CASCADE_COUNT, snapshot.fallbackCascadeCount)
            .putBoolean(KEY_IS_PRO, snapshot.isProActive)
            .putString(KEY_BYOK_KEY, snapshot.byokApiKey)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "scopecraft_usage_quota_ledger"
        private const val KEY_DATE_ISO = "date_iso"
        private const val KEY_VISION_USED = "vision_used"
        private const val KEY_TEXT_USED = "text_used"
        private const val KEY_ADVISOR_USED = "advisor_used"
        private const val KEY_PREVIEW_USED = "preview_used"
        private const val KEY_OFFLINE_BUILT = "offline_built"
        private const val KEY_BONUS_GRACE = "bonus_grace_credits"
        private const val KEY_PURCHASED_CREDITS = "purchased_pack_credits"
        private const val KEY_GRACE_CLAIMED = "grace_claimed"
        private const val KEY_ECO_LITE = "eco_lite_mode"
        private const val KEY_CASCADE_COUNT = "fallback_cascade_count"
        private const val KEY_IS_PRO = "is_pro_active"
        private const val KEY_BYOK_KEY = "byok_api_key"
    }
}
