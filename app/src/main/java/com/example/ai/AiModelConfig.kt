package com.example.ai

import java.security.MessageDigest

/**
 * Capability tiers for graceful degradation across cloud and local engines.
 */
enum class AiCapabilityTier(val badgeLabel: String) {
    PRIMARY_CLOUD("Tier 1 • Primary AI"),
    ECONOMY_LITE_CLOUD("Tier 2 • Eco Lite AI"),
    LOCAL_DETERMINISTIC("Tier 3 • Offline Engine")
}

enum class AiFeatureType(val creditCost: Int) {
    VISION_ESTIMATE(1),
    TEXT_ESTIMATE(1),
    VOICE_CLEANUP(1),
    SCOPE_ADVISOR(1),
    FINISH_PREVIEW(2)
}

data class ResolvedModelRoute(
    val tier: AiCapabilityTier,
    val modelId: String?,
    val displayLabel: String,
    val reason: String
)

/**
 * Centralized, model-agnostic configuration for all Gemini capability roles.
 * Never hardcode model IDs inside UI screens or ViewModels.
 */
object AiModelConfig {
    // Tier 1 — Primary Standard models (< 80% quota & Eco Mode off)
    const val PRIMARY_REASONING_MODEL = "gemini-3.8-flash"
    const val PRIMARY_IMAGE_MODEL = "gemini-nano-banana-2.1"

    // Tier 2 — High-Efficiency Lite models (auto-activated on >=80% quota, 429, or Eco Lite Mode)
    const val ECONOMY_LITE_MODEL = "gemini-3.5-flash-lite"
    const val ECONOMY_IMAGE_MODEL = "gemini-3.1-flash-lite-image"

    // Token & media hygiene constants
    const val MAX_UPLOAD_BITMAP_DIMENSION_PX = 800
    const val MAX_ADVISOR_HISTORY_TURNS = 6
    const val DEDUP_CACHE_TTL_MS = 40_000L
    const val AI_TIMEOUT_MS = 60_000L
    const val SOFT_NUDGE_THRESHOLD = 0.80f

    fun resolveEstimateRoute(
        snapshot: UsageQuotaSnapshot,
        forceEcoLite: Boolean,
        isOffline: Boolean
    ): ResolvedModelRoute {
        if (isOffline) {
            return ResolvedModelRoute(
                tier = AiCapabilityTier.LOCAL_DETERMINISTIC,
                modelId = null,
                displayLabel = "Offline Smart Calculator (0 tokens)",
                reason = "Device is in Zero-Signal / Offline mode"
            )
        }

        if (snapshot.isExhausted && !forceEcoLite) {
            return ResolvedModelRoute(
                tier = AiCapabilityTier.LOCAL_DETERMINISTIC,
                modelId = null,
                displayLabel = "Quota Recovery • Offline Engine",
                reason = "Daily free AI allowance reached"
            )
        }

        val shouldUseEcoLite = forceEcoLite ||
            snapshot.ecoLiteMode ||
            (!snapshot.isProActive && snapshot.byokApiKey.isBlank() && snapshot.usageRatio >= SOFT_NUDGE_THRESHOLD)

        return if (shouldUseEcoLite) {
            ResolvedModelRoute(
                tier = AiCapabilityTier.ECONOMY_LITE_CLOUD,
                modelId = ECONOMY_LITE_MODEL,
                displayLabel = if (snapshot.hasByokKey) "BYOK Eco Lite ($ECONOMY_LITE_MODEL)" else "Eco Lite AI ($ECONOMY_LITE_MODEL)",
                reason = when {
                    forceEcoLite -> "Manual Eco Lite retry"
                    snapshot.ecoLiteMode -> "Eco Lite Mode enabled"
                    else -> "Auto-cascaded at 80%+ allowance to stretch remaining credits"
                }
            )
        } else {
            ResolvedModelRoute(
                tier = AiCapabilityTier.PRIMARY_CLOUD,
                modelId = PRIMARY_REASONING_MODEL,
                displayLabel = if (snapshot.hasByokKey) "BYOK Direct ($PRIMARY_REASONING_MODEL)" else "Primary Multimodal AI ($PRIMARY_REASONING_MODEL)",
                reason = if (snapshot.hasByokKey) "Direct user API key pass-through" else "Healthy quota (< 80% used)"
            )
        }
    }

    fun resolveAdvisorRoute(
        snapshot: UsageQuotaSnapshot,
        forceEcoLite: Boolean,
        isOffline: Boolean
    ): ResolvedModelRoute {
        if (isOffline || (!snapshot.hasByokKey && snapshot.remainingCredits < AiFeatureType.SCOPE_ADVISOR.creditCost)) {
            return ResolvedModelRoute(
                tier = AiCapabilityTier.LOCAL_DETERMINISTIC,
                modelId = null,
                displayLabel = "Local Reflex (0 cr)",
                reason = if (isOffline) "Offline mode" else "Daily credits exhausted"
            )
        }
        val shouldUseEcoLite = forceEcoLite ||
            snapshot.ecoLiteMode ||
            (!snapshot.isProActive && !snapshot.hasByokKey && snapshot.usageRatio >= SOFT_NUDGE_THRESHOLD)

        return if (shouldUseEcoLite) {
            ResolvedModelRoute(
                tier = AiCapabilityTier.ECONOMY_LITE_CLOUD,
                modelId = ECONOMY_LITE_MODEL,
                displayLabel = if (snapshot.hasByokKey) "BYOK Lite" else "Eco Lite",
                reason = "Cost-efficient text advisor"
            )
        } else {
            ResolvedModelRoute(
                tier = AiCapabilityTier.PRIMARY_CLOUD,
                modelId = PRIMARY_REASONING_MODEL,
                displayLabel = if (snapshot.hasByokKey) "BYOK Direct" else "Primary AI",
                reason = "Healthy quota (< 80% used)"
            )
        }
    }

    fun resolveImageRoute(
        snapshot: UsageQuotaSnapshot,
        forceEcoLite: Boolean,
        isOffline: Boolean
    ): ResolvedModelRoute {
        if (isOffline || (!snapshot.hasByokKey && snapshot.remainingCredits < AiFeatureType.FINISH_PREVIEW.creditCost)) {
            return ResolvedModelRoute(
                tier = AiCapabilityTier.LOCAL_DETERMINISTIC,
                modelId = null,
                displayLabel = "Spec Card (0 cr)",
                reason = if (isOffline) "Offline mode" else "Requires ${AiFeatureType.FINISH_PREVIEW.creditCost} credits"
            )
        }
        val shouldUseEcoLite = forceEcoLite ||
            snapshot.ecoLiteMode ||
            (!snapshot.isProActive && !snapshot.hasByokKey && snapshot.usageRatio >= SOFT_NUDGE_THRESHOLD)

        return if (shouldUseEcoLite) {
            ResolvedModelRoute(
                tier = AiCapabilityTier.ECONOMY_LITE_CLOUD,
                modelId = ECONOMY_IMAGE_MODEL,
                displayLabel = if (snapshot.hasByokKey) "BYOK Eco Image" else "Eco Image AI",
                reason = "High-efficiency image tier"
            )
        } else {
            ResolvedModelRoute(
                tier = AiCapabilityTier.PRIMARY_CLOUD,
                modelId = PRIMARY_IMAGE_MODEL,
                displayLabel = if (snapshot.hasByokKey) "BYOK Studio Image" else "Studio Image AI",
                reason = "Primary image generation tier"
            )
        }
    }

    fun isRateLimitError(error: Throwable): Boolean {
        val text = buildString {
            append(error.message.orEmpty())
            append(' ')
            append(error.cause?.message.orEmpty())
        }.lowercase()
        return text.contains("429") ||
            text.contains("resource_exhausted") ||
            text.contains("quota") ||
            text.contains("rate limit") ||
            text.contains("too many requests")
    }
}

/**
 * 40-second fingerprint deduplication cache so accidental double-taps on "Generate"
 * return the already-created quote ID for 0 extra cloud tokens.
 */
class RequestFingerprintCache(
    private val ttlMs: Long = AiModelConfig.DEDUP_CACHE_TTL_MS
) {
    private data class CachedEntry(
        val quoteId: Long,
        val summary: String,
        val timestampMs: Long
    )

    private val entries = mutableMapOf<String, CachedEntry>()

    fun buildFingerprint(vararg parts: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        parts.forEach { part ->
            digest.update(part.toByteArray(Charsets.UTF_8))
            digest.update(0.toByte())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun getIfFresh(fingerprint: String, nowMs: Long = System.currentTimeMillis()): Pair<Long, String>? {
        val entry = entries[fingerprint] ?: return null
        return if (nowMs - entry.timestampMs <= ttlMs) {
            entry.quoteId to entry.summary
        } else {
            entries.remove(fingerprint)
            null
        }
    }

    fun put(
        fingerprint: String,
        quoteId: Long,
        summary: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        entries.entries.removeAll { nowMs - it.value.timestampMs > ttlMs }
        entries[fingerprint] = CachedEntry(quoteId, summary, nowMs)
    }

    fun clear() {
        entries.clear()
    }
}
