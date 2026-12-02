package com.example.sync

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Log
import com.example.R
import com.example.ai.AiCapabilityTier
import com.example.ai.AiFeatureType
import com.example.ai.AiModelConfig
import com.example.ai.ByokGeminiClient
import com.example.ai.UsageQuotaManager
import com.example.ai.UsageQuotaSnapshot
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
import com.example.data.ScopeCraftRepository
import com.example.data.TradeTemplateType
import com.example.data.WalkthroughStatus
import com.example.ui.defaultScopeExclusions
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt

private const val TAG = "WalkthroughSyncEngine"

/**
 * Result of executing one background sync pass over pending [JobWalkthrough] entities.
 */
sealed interface BatchSyncOutcome {
    data class Success(val syncedCount: Int, val remainingCount: Int = 0) : BatchSyncOutcome
    data class RetryableFailure(
        val syncedCount: Int,
        val remainingCount: Int,
        val reason: String
    ) : BatchSyncOutcome

    data class QuotaDeferred(val syncedCount: Int, val remainingCount: Int) : BatchSyncOutcome
    data class SkippedOffline(val remainingCount: Int) : BatchSyncOutcome
}

/**
 * Storage abstraction for [WalkthroughSyncBatchCoordinator] enabling pure JVM unit testing.
 */
interface WalkthroughSyncStore {
    suspend fun getOrInitProfile(): ContractorProfileEntity
    suspend fun getAllPriceBookItems(): List<PriceBookItemEntity>
    suspend fun recoverStaleProcessingWalkthroughs(staleBeforeTimestamp: Long): Int
    suspend fun getPendingWalkthroughs(): List<JobWalkthrough>
    suspend fun getQuoteById(id: Long): QuoteEntity?
    suspend fun updateWalkthroughStatus(
        walkthroughId: Long,
        status: WalkthroughStatus,
        linkedQuoteId: Long?
    )

    suspend fun saveQuote(quote: QuoteEntity): Long
    suspend fun incrementQuotesUsed()
}

class RoomWalkthroughSyncStore(
    private val repository: ScopeCraftRepository
) : WalkthroughSyncStore {
    override suspend fun getOrInitProfile(): ContractorProfileEntity = repository.getOrInitProfile()
    override suspend fun getAllPriceBookItems(): List<PriceBookItemEntity> = repository.getAllPriceBookItems()
    override suspend fun recoverStaleProcessingWalkthroughs(staleBeforeTimestamp: Long): Int =
        repository.recoverStaleProcessingWalkthroughs(staleBeforeTimestamp)

    override suspend fun getPendingWalkthroughs(): List<JobWalkthrough> =
        repository.getPendingWalkthroughs()

    override suspend fun getQuoteById(id: Long): QuoteEntity? = repository.getQuoteById(id)
    override suspend fun updateWalkthroughStatus(
        walkthroughId: Long,
        status: WalkthroughStatus,
        linkedQuoteId: Long?
    ) = repository.updateWalkthroughStatus(walkthroughId, status, linkedQuoteId)

    override suspend fun saveQuote(quote: QuoteEntity): Long = repository.saveQuote(quote)
    override suspend fun incrementQuotesUsed() = repository.incrementQuotesUsed()
}

/**
 * Quota gate abstraction so background sync respects daily allowances and refunds credits on failure.
 */
interface WalkthroughQuotaGate {
    fun refreshRollover(): UsageQuotaSnapshot
    fun reserveCredit(feature: AiFeatureType): Boolean
    fun refundCredit(feature: AiFeatureType)
    fun recordCascadeToLite()
}

class UsageQuotaManagerGate(
    private val quotaManager: UsageQuotaManager
) : WalkthroughQuotaGate {
    override fun refreshRollover(): UsageQuotaSnapshot = quotaManager.refreshRollover()
    override fun reserveCredit(feature: AiFeatureType): Boolean = quotaManager.reserveCredit(feature)
    override fun refundCredit(feature: AiFeatureType) = quotaManager.refundCredit(feature)
    override fun recordCascadeToLite() = quotaManager.recordCascadeToLite()
}

/**
 * Backend gateway responsible for syncing a single pending [JobWalkthrough] into an updated [QuoteEntity].
 */
interface WalkthroughBackendGateway {
    suspend fun syncWalkthroughToQuote(
        walkthrough: JobWalkthrough,
        existingQuote: QuoteEntity?,
        profile: ContractorProfileEntity,
        priceBook: List<PriceBookItemEntity>,
        routeTier: AiCapabilityTier,
        onCascadeToLite: () -> Unit,
        byokApiKey: String = ""
    ): QuoteEntity
}

/**
 * Production backend gateway powered by Firebase AI Logic (Gemini).
 * Loads captured photos or video thumbnails from local file paths and upgrades pending
 * offline walkthroughs into structured AI estimates with Tier 1 -> Tier 2 rate-limit cascade.
 */
class FirebaseAiWalkthroughBackendGateway(
    private val context: Context? = null
) : WalkthroughBackendGateway {

    private val estimateResponseSchema = Schema.obj(
        properties = mapOf(
            "projectTitle" to Schema.string(description = "Concise residential job title"),
            "inferredLengthFt" to Schema.integer(description = "Room length in feet"),
            "inferredWidthFt" to Schema.integer(description = "Room width in feet"),
            "inferredCeilingFt" to Schema.integer(description = "Ceiling height in feet"),
            "surfaceInspectionSummary" to Schema.string(description = "Technical summary of conditions and areas"),
            "lineItems" to Schema.array(
                description = "Material and labor line items",
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Material or labor task name"),
                        "category" to Schema.enumeration(
                            values = listOf("MATERIAL", "LABOR"),
                            description = "MATERIAL or LABOR"
                        ),
                        "skuCode" to Schema.string(description = "Matching catalog SKU code"),
                        "quantity" to Schema.double(description = "Numeric quantity"),
                        "unit" to Schema.string(description = "Unit (gal, sheet, lf, sqft, kit, hrs)"),
                        "unitPrice" to Schema.double(description = "Unit cost in USD"),
                        "notes" to Schema.string(description = "Brief calculation basis")
                    )
                )
            ),
            "scopeExclusions" to Schema.array(
                description = "3 to 5 scope exclusions",
                items = Schema.string()
            )
        )
    )

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelConfig.PRIMARY_REASONING_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = estimateResponseSchema
            }
        )
    }

    private val ecoLiteModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelConfig.ECONOMY_LITE_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = estimateResponseSchema
            }
        )
    }

    override suspend fun syncWalkthroughToQuote(
        walkthrough: JobWalkthrough,
        existingQuote: QuoteEntity?,
        profile: ContractorProfileEntity,
        priceBook: List<PriceBookItemEntity>,
        routeTier: AiCapabilityTier,
        onCascadeToLite: () -> Unit,
        byokApiKey: String
    ): QuoteEntity {
        val tradeType = runCatching { TradeTemplateType.valueOf(walkthrough.tradeType) }
            .getOrDefault(TradeTemplateType.INTERIOR_PAINT)
        val materialTier = existingQuote?.let {
            runCatching { MaterialQualityTier.valueOf(it.materialTier) }.getOrNull()
        } ?: MaterialQualityTier.STANDARD
        val lengthFt = walkthrough.length.roundToInt().coerceIn(4, 80)
        val widthFt = walkthrough.width.roundToInt().coerceIn(4, 80)
        val ceilingFt = walkthrough.height.roundToInt().coerceIn(7, 20)

        val frames = loadWalkthroughFrames(walkthrough, lengthFt, widthFt, ceilingFt)
        val catalogContext = priceBook.joinToString("\n") { item ->
            "- SKU ${item.skuCode}: ${item.name} | Unit: ${item.unit} | Price: $${item.priceForTier(materialTier)}"
        }
        val scopeLabels = JOBSITE_SCOPE_CHIPS
            .filter { it.id in walkthrough.scopeChips }
            .joinToString(", ") { "${it.label} (${it.promptHint})" }

        val promptText = """
            You are ScopeCraft AI, an expert residential trade estimator for solo contractors.
            Sync this queued offline jobsite walkthrough into an itemized client estimate.

            JOBSITE CONTEXT:
            - Project Title: ${walkthrough.title.ifBlank { "${tradeType.shortLabel} Walkthrough" }}
            - Trade Focus: ${tradeType.title}
            - Room Dimensions: $lengthFt ft L x $widthFt ft W x $ceilingFt ft H
            - Selected Scope Chips: ${scopeLabels.ifBlank { "Infer from voice transcript" }}
            - Contractor Voice Narration: "${walkthrough.transcript}"
            - Labor Rate: $${profile.hourlyLaborRate}/hr
            - Material Tier: ${materialTier.label}

            PRICE BOOK SKUS:
            $catalogContext
        """.trimIndent()

        var usedEcoLite = routeTier == AiCapabilityTier.ECONOMY_LITE_CLOUD
        val trimmedByok = byokApiKey.trim()

        suspend fun runModelCall(useLite: Boolean): String {
            return if (trimmedByok.isNotEmpty()) {
                val modelName = if (useLite) AiModelConfig.ECONOMY_LITE_MODEL else AiModelConfig.PRIMARY_REASONING_MODEL
                ByokGeminiClient.generateStructuredEstimateJson(
                    apiKey = trimmedByok,
                    modelName = modelName,
                    promptText = promptText,
                    bitmaps = frames
                )
            } else {
                val model = if (useLite) ecoLiteModel else primaryModel
                val response = model.generateContent(
                    content {
                        frames.forEach { bmp -> image(bmp) }
                        text(promptText)
                    }
                )
                response.text.orEmpty()
            }
        }

        val rawJson = try {
            withTimeout(AiModelConfig.AI_TIMEOUT_MS) {
                runModelCall(useLite = usedEcoLite)
            }
        } catch (primaryError: Exception) {
            if (primaryError is CancellationException) throw primaryError
            if (!usedEcoLite && AiModelConfig.isRateLimitError(primaryError)) {
                usedEcoLite = true
                onCascadeToLite()
                withTimeout(AiModelConfig.AI_TIMEOUT_MS) {
                    runModelCall(useLite = true)
                }
            } else {
                throw primaryError
            }
        }

        if (rawJson.isBlank()) {
            throw IOException("Backend AI returned an empty response")
        }

        return parseResponseToQuoteEntity(
            jsonString = rawJson,
            walkthrough = walkthrough,
            existingQuote = existingQuote,
            profile = profile,
            priceBook = priceBook,
            materialTier = materialTier,
            status = if (usedEcoLite) QuoteStatus.TEXT_AI_FALLBACK else QuoteStatus.AI_GENERATED,
            bannerNote = if (usedEcoLite) {
                context?.getString(R.string.banner_bg_synced_eco) ?: "Background synced • Eco Lite AI"
            } else {
                context?.getString(R.string.banner_bg_synced_primary) ?: "Background synced • Primary AI"
            }
        )
    }

    private fun loadWalkthroughFrames(
        walkthrough: JobWalkthrough,
        lengthFt: Int,
        widthFt: Int,
        ceilingFt: Int
    ): List<Bitmap> {
        val loaded = mutableListOf<Bitmap>()
        walkthrough.parseFilePaths().forEach { path ->
            if (loaded.size >= 3) return@forEach
            val file = File(path)
            if (!file.exists() || !file.isFile) return@forEach
            val bitmap = when {
                path.endsWith(".mp4", ignoreCase = true) -> extractVideoFrame(path)
                else -> runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            }
            if (bitmap != null) {
                loaded.add(scaleBitmap(bitmap, AiModelConfig.MAX_UPLOAD_BITMAP_DIMENSION_PX))
            }
        }
        return loaded
    }

    private fun extractVideoFrame(videoPath: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoPath)
            retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        } catch (e: Exception) {
            Log.w(TAG, "Unable to decode video thumbnail for $videoPath", e)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaleBitmap(source: Bitmap, maxDimension: Int): Bitmap {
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

    private fun parseResponseToQuoteEntity(
        jsonString: String,
        walkthrough: JobWalkthrough,
        existingQuote: QuoteEntity?,
        profile: ContractorProfileEntity,
        priceBook: List<PriceBookItemEntity>,
        materialTier: MaterialQualityTier,
        status: QuoteStatus,
        bannerNote: String
    ): QuoteEntity {
        val json = JSONObject(jsonString)
        val priceMap = priceBook.associateBy { it.skuCode }
        val fallbackLength = walkthrough.length.roundToInt().coerceIn(4, 80)
        val fallbackWidth = walkthrough.width.roundToInt().coerceIn(4, 80)
        val fallbackHeight = walkthrough.height.roundToInt().coerceIn(7, 20)

        val defaultTitle = context?.getString(R.string.bg_synced_default_title) ?: "Synced Walkthrough Quote"
        val title = json.optString("projectTitle", walkthrough.title)
            .ifBlank { walkthrough.title.ifBlank { defaultTitle } }
        val inferredL = json.optInt("inferredLengthFt", fallbackLength).coerceIn(4, 80)
        val inferredW = json.optInt("inferredWidthFt", fallbackWidth).coerceIn(4, 80)
        val inferredH = json.optInt("inferredCeilingFt", fallbackHeight).coerceIn(7, 20)
        val defaultSummary = context?.getString(R.string.bg_synced_default_summary)
            ?: "Background-synced walkthrough estimate."
        val summary = json.optString("surfaceInspectionSummary", defaultSummary)
            .ifBlank { defaultSummary }
        val defaultItemName = context?.getString(R.string.default_scope_item_name) ?: "Scope Item"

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
                    catalogMatch != null -> catalogMatch.priceForTier(materialTier)
                    else -> rawPrice
                }
                val cleanPrice = (unitPrice * 100.0).roundToInt() / 100.0
                parsedItems.add(
                    QuoteLineItem(
                        id = UUID.randomUUID().toString(),
                        name = obj.optString("name", defaultItemName).ifBlank { defaultItemName },
                        category = if (category == "LABOR") "LABOR" else "MATERIAL",
                        skuCode = skuCode,
                        quantity = ((rawQty * 10.0).roundToInt() / 10.0).coerceAtLeast(0.5),
                        unit = obj.optString("unit", if (category == "LABOR") "hrs" else "ea")
                            .ifBlank { if (category == "LABOR") "hrs" else "ea" },
                        unitPrice = cleanPrice,
                        budgetPrice = catalogMatch?.budgetPrice ?: ((cleanPrice * 0.80 * 100.0).roundToInt() / 100.0),
                        standardPrice = catalogMatch?.standardPrice ?: cleanPrice,
                        proPrice = catalogMatch?.proPrice ?: ((cleanPrice * 1.28 * 100.0).roundToInt() / 100.0),
                        notes = obj.optString("notes", ""),
                        isCustomPriceSaved = catalogMatch?.isCustomOverride == true
                    )
                )
            }
        }
        if (parsedItems.isEmpty()) {
            throw IllegalStateException("Backend sync returned zero line items")
        }

        val fallbackExclusions = context?.let { defaultScopeExclusions(it).take(4) }
            ?: DEFAULT_SCOPE_EXCLUSIONS.take(4)
        val exclusionsArray = json.optJSONArray("scopeExclusions")
        val exclusions = if (exclusionsArray != null && exclusionsArray.length() > 0) {
            (0 until exclusionsArray.length())
                .map { exclusionsArray.optString(it, "").trim() }
                .filter { it.isNotBlank() }
                .ifEmpty { fallbackExclusions }
        } else {
            fallbackExclusions
        }

        val now = System.currentTimeMillis()
        return QuoteEntity(
            id = existingQuote?.id ?: walkthrough.linkedQuoteId ?: 0L,
            title = title,
            clientName = existingQuote?.clientName ?: walkthrough.clientName,
            clientPhone = existingQuote?.clientPhone ?: "",
            jobAddress = existingQuote?.jobAddress ?: walkthrough.jobAddress,
            tradeType = walkthrough.tradeType,
            captureTier = walkthrough.captureTier,
            status = status.name,
            lengthFt = inferredL,
            widthFt = inferredW,
            ceilingHeightFt = inferredH,
            dimensionSource = walkthrough.measurementSource.ifBlank { DimensionSource.AI_VISUAL_EST.name },
            materialTier = materialTier.name,
            hourlyLaborRate = profile.hourlyLaborRate,
            materialMarkupPercent = profile.materialMarkupPercent,
            taxRatePercent = profile.taxRatePercent,
            voiceTranscript = walkthrough.transcript,
            aiInspectionSummary = summary,
            fallbackBannerNote = bannerNote,
            scopeChipsJson = QuoteEntity.encodeStringList(walkthrough.scopeChips),
            lineItemsJson = QuoteEntity.encodeLineItems(parsedItems),
            exclusionsJson = QuoteEntity.encodeStringList(exclusions),
            capturedFramesJson = existingQuote?.capturedFramesJson
                ?: QuoteEntity.encodeStringList(walkthrough.parseFilePaths()),
            createdAt = existingQuote?.createdAt ?: walkthrough.timestamp,
            updatedAt = now
        )
    }
}

/**
 * Offline-first batch sync coordinator executed inside [JobWalkthroughSyncWorker].
 * Recovers orphaned PROCESSING items, drains PENDING walkthroughs in FIFO order,
 * preserves local data on any network/backend failure, and refunds reserved AI credits.
 */
class WalkthroughSyncBatchCoordinator(
    private val store: WalkthroughSyncStore,
    private val quotaGate: WalkthroughQuotaGate,
    private val backendGateway: WalkthroughBackendGateway,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val staleProcessingWindowMs: Long = DEFAULT_STALE_PROCESSING_WINDOW_MS
) {
    suspend fun syncPendingWalkthroughs(
        onProgress: suspend (synced: Int, total: Int) -> Unit = { _, _ -> }
    ): BatchSyncOutcome {
        val profile = store.getOrInitProfile()

        // Recover any walkthrough left in PROCESSING after an OS kill or crash
        store.recoverStaleProcessingWalkthroughs(clockMs() - staleProcessingWindowMs)

        val pending = store.getPendingWalkthroughs()
        if (pending.isEmpty()) {
            return BatchSyncOutcome.Success(syncedCount = 0, remainingCount = 0)
        }

        if (profile.simulateOfflineDeadZone) {
            return BatchSyncOutcome.SkippedOffline(remainingCount = pending.size)
        }

        val priceBook = store.getAllPriceBookItems()
        var syncedCount = 0
        val total = pending.size
        onProgress(0, total)

        for ((index, walkthrough) in pending.withIndex()) {
            val remainingBeforeThis = total - index
            val quota = quotaGate.refreshRollover()
            if (quota.isExhausted) {
                return BatchSyncOutcome.QuotaDeferred(
                    syncedCount = syncedCount,
                    remainingCount = remainingBeforeThis
                )
            }

            val resolvedRoute = AiModelConfig.resolveEstimateRoute(
                snapshot = quota,
                forceEcoLite = false,
                isOffline = false
            )
            val featureType = if (resolvedRoute.tier == AiCapabilityTier.ECONOMY_LITE_CLOUD) {
                AiFeatureType.TEXT_ESTIMATE
            } else {
                AiFeatureType.VISION_ESTIMATE
            }

            if (!quotaGate.reserveCredit(featureType)) {
                return BatchSyncOutcome.QuotaDeferred(
                    syncedCount = syncedCount,
                    remainingCount = remainingBeforeThis
                )
            }

            var creditReserved = true
            store.updateWalkthroughStatus(
                walkthroughId = walkthrough.id,
                status = WalkthroughStatus.PROCESSING,
                linkedQuoteId = walkthrough.linkedQuoteId
            )

            try {
                val existingQuote = walkthrough.linkedQuoteId?.let { store.getQuoteById(it) }
                val syncedQuote = backendGateway.syncWalkthroughToQuote(
                    walkthrough = walkthrough,
                    existingQuote = existingQuote,
                    profile = profile,
                    priceBook = priceBook,
                    routeTier = resolvedRoute.tier,
                    onCascadeToLite = { quotaGate.recordCascadeToLite() },
                    byokApiKey = quota.byokApiKey
                )
                val savedQuoteId = store.saveQuote(syncedQuote)
                store.updateWalkthroughStatus(
                    walkthroughId = walkthrough.id,
                    status = WalkthroughStatus.READY,
                    linkedQuoteId = savedQuoteId
                )
                store.incrementQuotesUsed()
                creditReserved = false
                syncedCount++
                onProgress(syncedCount, total)
            } catch (e: CancellationException) {
                if (creditReserved) quotaGate.refundCredit(featureType)
                store.updateWalkthroughStatus(
                    walkthroughId = walkthrough.id,
                    status = WalkthroughStatus.PENDING,
                    linkedQuoteId = walkthrough.linkedQuoteId
                )
                throw e
            } catch (e: Exception) {
                if (creditReserved) quotaGate.refundCredit(featureType)
                store.updateWalkthroughStatus(
                    walkthroughId = walkthrough.id,
                    status = WalkthroughStatus.PENDING,
                    linkedQuoteId = walkthrough.linkedQuoteId
                )
                val remaining = total - syncedCount
                if (isRetryableError(e)) {
                    return BatchSyncOutcome.RetryableFailure(
                        syncedCount = syncedCount,
                        remainingCount = remaining,
                        reason = e.message ?: e::class.java.simpleName
                    )
                }
                // Non-retryable error for this item: keep it PENDING locally and continue others
                Log.w(TAG, "Non-retryable sync failure for walkthrough ${walkthrough.id}", e)
            }
        }

        val remainingAfter = total - syncedCount
        return BatchSyncOutcome.Success(syncedCount = syncedCount, remainingCount = remainingAfter)
    }

    companion object {
        const val DEFAULT_STALE_PROCESSING_WINDOW_MS = 15 * 60_000L

        fun isRetryableError(error: Throwable): Boolean {
            if (error is TimeoutCancellationException || error is IOException) return true
            if (AiModelConfig.isRateLimitError(error)) return true
            val msg = buildString {
                append(error.message.orEmpty())
                append(' ')
                append(error.cause?.message.orEmpty())
            }.lowercase()
            return msg.contains("network") ||
                msg.contains("unable to resolve host") ||
                msg.contains("timeout") ||
                msg.contains("unavailable") ||
                msg.contains("503") ||
                msg.contains("502") ||
                msg.contains("connection")
        }
    }
}
