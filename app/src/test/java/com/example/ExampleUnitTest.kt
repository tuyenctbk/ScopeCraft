package com.example

import com.example.data.CaptureTier
import com.example.data.DimensionSource
import com.example.data.MaterialQualityTier
import com.example.data.ScopeCraftDatabase
import com.example.data.TradeTemplateType
import com.example.domain.OfflineTradeCalculators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun offlineCalculator_computesAccurateDimensionsAndTotals() {
        val catalog = ScopeCraftDatabase.defaultPriceBookCatalog()
        val quote = OfflineTradeCalculators.generateDeterministicQuote(
            title = "Bedroom Skim & Repaint",
            clientName = "Test Client",
            clientPhone = "555-0100",
            jobAddress = "100 Main St",
            tradeType = TradeTemplateType.INTERIOR_PAINT,
            captureTier = CaptureTier.OFFLINE_CALCULATOR,
            lengthFt = 14,
            widthFt = 12,
            ceilingHeightFt = 8,
            dimensionSource = DimensionSource.ROOM_PRESET,
            materialTier = MaterialQualityTier.STANDARD,
            hourlyLaborRate = 75.0,
            materialMarkupPercent = 20.0,
            taxRatePercent = 8.25,
            voiceTranscript = "Skim cracked wall, paint walls and trim, replace baseboards",
            selectedScopeChips = listOf("skim_coat", "paint_walls_2c", "replace_baseboards", "paint_trim"),
            capturedFrames = emptyList(),
            priceBook = catalog
        )

        assertEquals(52, quote.perimeterLinearFt)
        assertEquals(168, quote.ceilingSqFt)
        assertEquals(381, quote.netPaintableWallSqFt)
        assertTrue(quote.parseLineItems().isNotEmpty())
        assertTrue(quote.grandTotal > 500.0)
    }

    @Test
    fun offlineCalculator_materialTierAndDimensionRescaleWorkWithoutDrift() {
        val catalog = ScopeCraftDatabase.defaultPriceBookCatalog()
        val baseQuote = OfflineTradeCalculators.generateDeterministicQuote(
            title = "Living Room Trim",
            clientName = "Client",
            clientPhone = "555-0101",
            jobAddress = "200 Oak St",
            tradeType = TradeTemplateType.TRIM_BASEBOARD,
            captureTier = CaptureTier.OFFLINE_CALCULATOR,
            lengthFt = 14,
            widthFt = 12,
            ceilingHeightFt = 8,
            dimensionSource = DimensionSource.ROOM_PRESET,
            materialTier = MaterialQualityTier.STANDARD,
            hourlyLaborRate = 75.0,
            materialMarkupPercent = 20.0,
            taxRatePercent = 8.25,
            voiceTranscript = "",
            selectedScopeChips = listOf("replace_baseboards", "paint_trim"),
            capturedFrames = emptyList(),
            priceBook = catalog
        )

        val budgetQuote = OfflineTradeCalculators.repriceQuoteForMaterialTier(
            baseQuote,
            MaterialQualityTier.BUDGET,
            catalog
        )
        val proQuote = OfflineTradeCalculators.repriceQuoteForMaterialTier(
            baseQuote,
            MaterialQualityTier.PRO_PREMIUM,
            catalog
        )
        assertTrue(budgetQuote.materialsSubtotal < baseQuote.materialsSubtotal)
        assertTrue(proQuote.materialsSubtotal > baseQuote.materialsSubtotal)

        val unchanged = OfflineTradeCalculators.rescaleQuoteForNewDimensions(
            quote = baseQuote,
            newLengthFt = 14,
            newWidthFt = 12,
            newCeilingFt = 8,
            newSource = DimensionSource.MANUAL_STEPPER
        )
        assertEquals(baseQuote.grandTotal, unchanged.grandTotal, 0.01)

        val larger = OfflineTradeCalculators.rescaleQuoteForNewDimensions(
            quote = baseQuote,
            newLengthFt = 20,
            newWidthFt = 15,
            newCeilingFt = 9,
            newSource = DimensionSource.ROOM_PRESET
        )
        assertTrue(larger.grandTotal > baseQuote.grandTotal)
    }

    @Test
    fun jobWalkthroughEntity_storesPathsNotesStatusAndStructuredMeasurements() {
        val paths = listOf(
            "captures/walkthrough_480p.mp4",
            "captures/south_wall_crack.jpg",
            "captures/baseboard_corner.jpg"
        )
        val encodedPaths = com.example.data.JobWalkthrough.encodeFilePaths(paths)
        val walkthrough = com.example.data.JobWalkthrough(
            id = 42L,
            timestamp = 1_795_800_000_000L,
            status = com.example.data.WalkthroughStatus.PROCESSING,
            filePaths = encodedPaths,
            transcript = "14 by 12 bedroom, 9 foot ceilings, skim south wall and paint trim white.",
            length = 14f,
            width = 12f,
            height = 9f,
            title = "Master Bedroom Skim & Paint"
        )

        val converters = com.example.data.JobWalkthroughConverters()
        val decodedPaths = walkthrough.parseFilePaths()
        val encodedStatus = converters.fromWalkthroughStatus(walkthrough.status)
        val decodedStatus = converters.toWalkthroughStatus(encodedStatus)

        assertEquals(42L, walkthrough.id)
        assertEquals(com.example.data.WalkthroughStatus.PROCESSING, decodedStatus)
        assertEquals(paths, decodedPaths)
        assertEquals(168f, walkthrough.floorSqFt, 0.01f)
        assertEquals(52f, walkthrough.perimeterLinearFt, 0.01f)
        assertEquals(468f, walkthrough.wallSqFt, 0.01f)
    }

    @Test
    fun aiModelConfig_routesAcrossTier1Tier2AndLocalFallback() {
        val healthy = com.example.ai.UsageQuotaSnapshot(dailyAllowance = 5, visionUsed = 2)
        val tier1Route = com.example.ai.AiModelConfig.resolveEstimateRoute(
            snapshot = healthy,
            forceEcoLite = false,
            isOffline = false
        )
        assertEquals(com.example.ai.AiCapabilityTier.PRIMARY_CLOUD, tier1Route.tier)
        assertEquals(com.example.ai.AiModelConfig.PRIMARY_REASONING_MODEL, tier1Route.modelId)

        val nearLimit = com.example.ai.UsageQuotaSnapshot(dailyAllowance = 5, visionUsed = 4)
        assertTrue(nearLimit.isNearSoftLimit)
        val tier2AutoRoute = com.example.ai.AiModelConfig.resolveEstimateRoute(
            snapshot = nearLimit,
            forceEcoLite = false,
            isOffline = false
        )
        assertEquals(com.example.ai.AiCapabilityTier.ECONOMY_LITE_CLOUD, tier2AutoRoute.tier)
        assertEquals(com.example.ai.AiModelConfig.ECONOMY_LITE_MODEL, tier2AutoRoute.modelId)

        val exhausted = com.example.ai.UsageQuotaSnapshot(dailyAllowance = 5, visionUsed = 5)
        assertTrue(exhausted.isExhausted)
        val tier3Route = com.example.ai.AiModelConfig.resolveEstimateRoute(
            snapshot = exhausted,
            forceEcoLite = false,
            isOffline = false
        )
        assertEquals(com.example.ai.AiCapabilityTier.LOCAL_DETERMINISTIC, tier3Route.tier)

        assertTrue(com.example.ai.AiModelConfig.isRateLimitError(RuntimeException("HTTP 429 RESOURCE_EXHAUSTED")))
    }

    @Test
    fun requestFingerprintCache_deduplicatesWithinTtlAndExpiresAfter() {
        val cache = com.example.ai.RequestFingerprintCache(ttlMs = 30_000L)
        val fp = cache.buildFingerprint("Bedroom", "14x12x8", "skim_coat")
        cache.put(fp, quoteId = 99L, summary = "Cached estimate", nowMs = 1_000L)

        val hit = cache.getIfFresh(fp, nowMs = 20_000L)
        assertEquals(99L, hit?.first)

        val expired = cache.getIfFresh(fp, nowMs = 35_000L)
        assertEquals(null, expired)
    }

    @Test
    fun suggestionDecisionEngine_neverPromptsAtAppStartOrAfterRecentError() {
        val dayMs = 86_400_000L
        val now = 100L * dayMs
        val eligibleState = com.example.engagement.SuggestionStateSnapshot(
            firstInstallMs = now - 10L * dayMs,
            sessionCount = 6,
            currentSessionStartMs = now - 120_000L,
            promptsShownThisSession = 0,
            successfulQuoteCount = 5,
            shareableWinCount = 3,
            availableUpdateVersionCode = 10
        )
        val runtime = com.example.engagement.SuggestionRuntimeContext(currentVersionCode = 1)

        // Never show on cold APP_OPEN
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = eligibleState,
                triggerEvent = com.example.engagement.AppEventType.APP_OPEN,
                nowMs = now,
                runtime = runtime
            )
        )

        // Suppress for 120 minutes after an error and for rest of session
        val recentErrorState = eligibleState.copy(lastErrorMs = now - 90 * 60_000L)
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = recentErrorState,
                triggerEvent = com.example.engagement.AppEventType.QUOTE_APPROVED,
                nowMs = now,
                runtime = runtime
            )
        )
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = eligibleState.copy(hadErrorThisSession = true),
                triggerEvent = com.example.engagement.AppEventType.QUOTE_APPROVED,
                nowMs = now,
                runtime = runtime
            )
        )

        // Never pop up within first 30 seconds after session start
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = eligibleState.copy(currentSessionStartMs = now - 10_000L, availableUpdateVersionCode = 1),
                triggerEvent = com.example.engagement.AppEventType.QUOTE_APPROVED,
                nowMs = now,
                runtime = runtime
            )
        )

        // Respect global opt-out switch
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = eligibleState.copy(autoSuggestionsEnabled = false),
                triggerEvent = com.example.engagement.AppEventType.QUOTE_APPROVED,
                nowMs = now,
                runtime = runtime
            )
        )
    }

    @Test
    fun suggestionDecisionEngine_enforcesCooldownsFatigueBackoffRollingCapAndUpdatePriority() {
        val dayMs = 86_400_000L
        val now = 200L * dayMs
        val runtime = com.example.engagement.SuggestionRuntimeContext(
            currentVersionCode = 1,
            isProOrByokActive = false
        )

        // Eligible for RATE on positive delight (7+ days, 5+ sessions, 5+ quotes, >= 30s in session)
        val rateReady = com.example.engagement.SuggestionStateSnapshot(
            firstInstallMs = now - 8L * dayMs,
            sessionCount = 5,
            currentSessionStartMs = now - 60_000L,
            successfulQuoteCount = 5,
            availableUpdateVersionCode = 1
        )
        assertEquals(
            com.example.engagement.InAppSuggestionType.RATE,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = rateReady,
                triggerEvent = com.example.engagement.AppEventType.QUOTE_GENERATED_AI,
                nowMs = now,
                runtime = runtime
            )
        )

        // Global 21-day cooldown blocks any subsequent prompt
        val cooledDown = rateReady.copy(lastAnyPromptMs = now - 18L * dayMs)
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = cooledDown,
                triggerEvent = com.example.engagement.AppEventType.QUOTE_APPROVED,
                nowMs = now,
                runtime = runtime
            )
        )

        // Rolling 30-day cap (max 1 auto pop-up per 30 days) blocks even past 21d
        val rollingCapped = rateReady.copy(
            lastAnyPromptMs = now - 25L * dayMs,
            recentPromptTimestampsMs = listOf(now - 25L * dayMs)
        )
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = rollingCapped,
                triggerEvent = com.example.engagement.AppEventType.QUOTE_APPROVED,
                nowMs = now,
                runtime = runtime
            )
        )

        // Consecutive dismissal fatigue doubles global cooldown (21d -> 42d -> 84d)
        assertEquals(21, com.example.engagement.SuggestionDecisionEngine.effectiveGlobalCooldownDays(rateReady.copy(consecutiveDismissCount = 0)))
        assertEquals(42, com.example.engagement.SuggestionDecisionEngine.effectiveGlobalCooldownDays(rateReady.copy(consecutiveDismissCount = 1)))
        assertEquals(84, com.example.engagement.SuggestionDecisionEngine.effectiveGlobalCooldownDays(rateReady.copy(consecutiveDismissCount = 2)))
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = rateReady.copy(
                    consecutiveDismissCount = 1,
                    lastAnyPromptMs = now - 35L * dayMs,
                    recentPromptTimestampsMs = listOf(now - 35L * dayMs)
                ),
                triggerEvent = com.example.engagement.AppEventType.QUOTE_APPROVED,
                nowMs = now,
                runtime = runtime
            )
        )

        // Max 1 popup per session blocks second prompt
        val shownInSession = rateReady.copy(promptsShownThisSession = 1)
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = shownInSession,
                triggerEvent = com.example.engagement.AppEventType.QUOTE_APPROVED,
                nowMs = now,
                runtime = runtime
            )
        )

        // Anti-redundancy rotation: if RATE was last shown and both RATE & SHARE are eligible, rotate to SHARE
        val bothEligible = com.example.engagement.SuggestionStateSnapshot(
            firstInstallMs = now - 60L * dayMs,
            sessionCount = 8,
            currentSessionStartMs = now - 90_000L,
            successfulQuoteCount = 8,
            shareableWinCount = 3,
            rateShowCount = 1,
            lastRatePromptMs = now - 50L * dayMs,
            lastAnyPromptMs = now - 50L * dayMs,
            recentPromptTimestampsMs = listOf(now - 50L * dayMs),
            lastShownPromptType = com.example.engagement.InAppSuggestionType.RATE,
            availableUpdateVersionCode = 1
        )
        assertEquals(
            com.example.engagement.InAppSuggestionType.SHARE,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = bothEligible,
                triggerEvent = com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                nowMs = now,
                runtime = runtime
            )
        )

        // After RATE and SHARE opt-out, engaged non-Pro user gets contextual PRO_UPGRADE on pro-intent event
        val proReady = com.example.engagement.SuggestionStateSnapshot(
            firstInstallMs = now - 15L * dayMs,
            sessionCount = 6,
            currentSessionStartMs = now - 90_000L,
            successfulQuoteCount = 7,
            rateNeverAsk = true,
            shareNeverAsk = true,
            availableUpdateVersionCode = 1
        )
        assertEquals(
            com.example.engagement.InAppSuggestionType.PRO_UPGRADE,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = proReady,
                triggerEvent = com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                nowMs = now,
                runtime = runtime.copy(isQuotaNearOrExhausted = true)
            )
        )

        // Pro/BYOK users never receive PRO_UPGRADE prompts
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = proReady,
                triggerEvent = com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                nowMs = now,
                runtime = runtime.copy(isProOrByokActive = true, isQuotaNearOrExhausted = true)
            )
        )

        // PRO_UPGRADE never ask permanently suppresses PRO_UPGRADE
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = proReady.copy(proUpgradeNeverAsk = true, donationNeverAsk = true),
                triggerEvent = com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                nowMs = now,
                runtime = runtime
            )
        )

        // UPDATE takes priority when newer version exists and session elapsed >= 45s
        val updateReady = proReady.copy(availableUpdateVersionCode = 2)
        assertEquals(
            com.example.engagement.InAppSuggestionType.UPDATE,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = updateReady,
                triggerEvent = com.example.engagement.AppEventType.SCREEN_VIEW,
                nowMs = now,
                runtime = runtime
            )
        )

        // UPDATE does not interrupt within first 45s of session
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = updateReady.copy(currentSessionStartMs = now - 10_000L),
                triggerEvent = com.example.engagement.AppEventType.SCREEN_VIEW,
                nowMs = now,
                runtime = runtime
            )
        )

        // Semantic version comparison in AppUpdateChecker
        assertTrue(com.example.engagement.AppUpdateChecker.isNewerSemanticVersion("1.1.0", "1.0"))
        assertTrue(com.example.engagement.AppUpdateChecker.isNewerSemanticVersion("2.0", "1.9.9"))
        assertEquals(false, com.example.engagement.AppUpdateChecker.isNewerSemanticVersion("1.0", "1.0"))
        assertEquals(
            "1.4.2",
            com.example.engagement.AppUpdateChecker.extractStoreVersionName("""{"softwareVersion":"1.4.2"}""")
        )
    }

    @Test
    fun inAppSuggestionManager_persistsEventsAndEnforcesCooldownsInDataStore() = kotlinx.coroutines.runBlocking {
        val dayMs = 86_400_000L
        var fakeClockMs = 1_000L * dayMs
        val tempDir = java.nio.file.Files.createTempDirectory("scopecraft_suggestions_test").toFile()
        val dsScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        try {
            val dataStore = androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { java.io.File(tempDir, "suggestions.preferences_pb") }
            )
            val manager = com.example.engagement.InAppSuggestionManager(
                dataStore = dataStore,
                scope = dsScope,
                clockMs = { fakeClockMs }
            )
            val runtime = com.example.engagement.SuggestionRuntimeContext(currentVersionCode = 1)

            // Day 0: first launch & first quote should never prompt
            manager.recordAppLaunchSuspend()
            fakeClockMs += 60_000L
            val firstResult = manager.logEventSuspend(
                com.example.engagement.AppEventType.QUOTE_GENERATED_AI,
                detail = "quote_1",
                runtime = runtime
            )
            assertEquals(null, firstResult)

            // Build up to 4 sessions and 4 quotes over 6 days
            for (sessionIdx in 2..4) {
                fakeClockMs += 2L * dayMs
                manager.recordAppLaunchSuspend()
                fakeClockMs += 60_000L
                val earlyPrompt = manager.logEventSuspend(
                    com.example.engagement.AppEventType.QUOTE_GENERATED_AI,
                    detail = "quote_$sessionIdx",
                    runtime = runtime
                )
                assertEquals(null, earlyPrompt)
            }

            // Day 8: 5th session + 5th successful quote (after 60s session warm-up) -> triggers RATE
            fakeClockMs += 2L * dayMs
            manager.recordAppLaunchSuspend()
            fakeClockMs += 60_000L
            val ratePrompt = manager.logEventSuspend(
                com.example.engagement.AppEventType.QUOTE_GENERATED_AI,
                detail = "quote_5",
                runtime = runtime
            )
            assertEquals(com.example.engagement.InAppSuggestionType.RATE, ratePrompt)
            assertEquals(com.example.engagement.InAppSuggestionType.RATE, manager.activeSuggestion.value)

            // Dismissing clears active prompt, increments fatigue, and persists cooldown (42 days after 1 dismiss)
            manager.onSuggestionDismissedSuspend(com.example.engagement.InAppSuggestionType.RATE)
            assertEquals(null, manager.activeSuggestion.value)
            assertEquals(1, manager.state.value.consecutiveDismissCount)

            // Another quote immediately after in same session is blocked
            val blockedSameSession = manager.logEventSuspend(
                com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                detail = "pdf_1",
                runtime = runtime
            )
            assertEquals(null, blockedSameSession)

            // Day 35 (only 27 days later — blocked by 42-day dismiss fatigue backoff!)
            fakeClockMs += 27L * dayMs
            manager.recordAppLaunchSuspend()
            fakeClockMs += 60_000L
            val blockedByFatigue = manager.logEventSuspend(
                com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                detail = "pdf_2",
                runtime = runtime
            )
            assertEquals(null, blockedByFatigue)

            // Day 55 (47 days after dismiss -> past 42-day fatigue backoff & 30-day rolling cap): rotates to SHARE
            fakeClockMs += 20L * dayMs
            manager.recordAppLaunchSuspend()
            fakeClockMs += 60_000L
            val sharePrompt = manager.logEventSuspend(
                com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                detail = "pdf_3",
                runtime = runtime
            )
            assertEquals(com.example.engagement.InAppSuggestionType.SHARE, sharePrompt)
            manager.onSuggestionNeverAskSuspend(com.example.engagement.InAppSuggestionType.SHARE)

            // Verify DataStore persistence by reading snapshot & event log from a fresh manager instance
            val reloadedManager = com.example.engagement.InAppSuggestionManager(
                dataStore = dataStore,
                scope = dsScope,
                clockMs = { fakeClockMs }
            )
            reloadedManager.recordAppLaunchSuspend()
            val snapshot = reloadedManager.state.value
            assertEquals(8, snapshot.sessionCount)
            assertEquals(8, snapshot.successfulQuoteCount)
            assertEquals(1, snapshot.rateShowCount)
            assertTrue(snapshot.shareNeverAsk)
            assertEquals(com.example.engagement.InAppSuggestionType.SHARE, snapshot.lastShownPromptType)
            assertTrue(reloadedManager.recentEvents.value.any { it.type == com.example.engagement.AppEventType.QUOTE_GENERATED_AI })
            assertTrue(reloadedManager.recentEvents.value.any { it.type == com.example.engagement.AppEventType.PROMPT_NEVER_ASK })
        } finally {
            dsScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun usageQuota_proGrantsTenXDailyLimitsAndPriorityRouting() {
        val starter = com.example.ai.UsageQuotaSnapshot(
            dailyAllowance = 5,
            visionUsed = 4,
            isProActive = false
        )
        assertEquals(5, starter.effectiveDailyLimit)
        assertEquals(1, starter.remainingCredits)
        assertTrue(starter.isNearSoftLimit)

        val pro = starter.copy(isProActive = true, visionUsed = 42, textAiUsed = 3)
        assertEquals(50, pro.effectiveDailyLimit)
        assertEquals(5, pro.remainingCredits)
        assertEquals(false, pro.isNearSoftLimit)
        assertEquals(false, pro.isExhausted)

        val proRoute = com.example.ai.AiModelConfig.resolveEstimateRoute(
            snapshot = pro,
            forceEcoLite = false,
            isOffline = false
        )
        assertEquals(com.example.ai.AiCapabilityTier.PRIMARY_CLOUD, proRoute.tier)
        assertEquals(com.example.ai.AiModelConfig.PRIMARY_REASONING_MODEL, proRoute.modelId)
    }

    @Test
    fun billingEntitlementEvaluator_validatesPurchasedPendingAndPacks() {
        val pendingRecord = com.example.billing.BillingEntitlementEvaluator.PurchaseRecord(
            products = listOf(com.example.billing.BillingEntitlementEvaluator.PRO_SUB_PRODUCT_ID),
            purchaseState = com.android.billingclient.api.Purchase.PurchaseState.PENDING
        )
        assertEquals(false, com.example.billing.BillingEntitlementEvaluator.hasActiveProSubscription(listOf(pendingRecord)))
        assertEquals(true, com.example.billing.BillingEntitlementEvaluator.hasPendingProSubscription(listOf(pendingRecord)))

        val activeRecord = com.example.billing.BillingEntitlementEvaluator.PurchaseRecord(
            products = listOf(com.example.billing.BillingEntitlementEvaluator.PRO_SUB_PRODUCT_ID),
            purchaseState = com.android.billingclient.api.Purchase.PurchaseState.PURCHASED
        )
        assertEquals(true, com.example.billing.BillingEntitlementEvaluator.hasActiveProSubscription(listOf(activeRecord)))

        val packRecord = com.example.billing.BillingEntitlementEvaluator.PurchaseRecord(
            products = listOf(com.example.billing.BillingEntitlementEvaluator.CREDITS_25_PRODUCT_ID),
            purchaseState = com.android.billingclient.api.Purchase.PurchaseState.PURCHASED,
            quantity = 2
        )
        assertEquals(50, com.example.billing.BillingEntitlementEvaluator.creditsFromCompletedPackPurchase(packRecord))
        assertEquals(0, com.example.billing.BillingEntitlementEvaluator.creditsFromCompletedPackPurchase(pendingRecord))
    }

    @Test
    fun walkthroughSyncCoordinator_recoversStaleDrainsFifoAndPreservesDataOnRetryableFailure() = kotlinx.coroutines.runBlocking {
        val now = 2_000_000_000L
        val catalog = ScopeCraftDatabase.defaultPriceBookCatalog()
        val fakeStore = InMemoryWalkthroughSyncStore(
            profile = com.example.data.ContractorProfileEntity(simulateOfflineDeadZone = false),
            priceBook = catalog,
            walkthroughs = mutableListOf(
                // Stale PROCESSING walkthrough (older than 15-minute window) should be recovered to PENDING
                com.example.data.JobWalkthrough(
                    id = 1L,
                    timestamp = now - 30 * 60_000L,
                    status = com.example.data.WalkthroughStatus.PROCESSING,
                    title = "Stale Hallway Paint",
                    length = 12f,
                    width = 10f,
                    height = 8f
                ),
                // Pending walkthrough queued later (FIFO should process id=1 before id=2)
                com.example.data.JobWalkthrough(
                    id = 2L,
                    timestamp = now - 5 * 60_000L,
                    status = com.example.data.WalkthroughStatus.PENDING,
                    title = "Kitchen Baseboard Trim",
                    length = 14f,
                    width = 12f,
                    height = 9f
                )
            )
        )
        val fakeQuota = FakeWalkthroughQuotaGate(
            snapshot = com.example.ai.UsageQuotaSnapshot(dailyAllowance = 5, visionUsed = 0)
        )
        val syncedOrder = mutableListOf<Long>()
        val progressEvents = mutableListOf<Pair<Int, Int>>()

        // 1. Simulate transient network failure on the 2nd item
        val flakyGateway = object : com.example.sync.WalkthroughBackendGateway {
            override suspend fun syncWalkthroughToQuote(
                walkthrough: com.example.data.JobWalkthrough,
                existingQuote: com.example.data.QuoteEntity?,
                profile: com.example.data.ContractorProfileEntity,
                priceBook: List<com.example.data.PriceBookItemEntity>,
                routeTier: com.example.ai.AiCapabilityTier,
                onCascadeToLite: () -> Unit,
                byokApiKey: String
            ): com.example.data.QuoteEntity {
                syncedOrder.add(walkthrough.id)
                if (walkthrough.id == 2L) {
                    throw java.io.IOException("Network connection lost mid-sync")
                }
                return OfflineTradeCalculators.generateDeterministicQuote(
                    title = walkthrough.title,
                    clientName = "Client",
                    clientPhone = "",
                    jobAddress = "",
                    tradeType = TradeTemplateType.INTERIOR_PAINT,
                    captureTier = CaptureTier.VIDEO_WALKTHROUGH,
                    lengthFt = walkthrough.length.toInt(),
                    widthFt = walkthrough.width.toInt(),
                    ceilingHeightFt = walkthrough.height.toInt(),
                    dimensionSource = DimensionSource.ROOM_PRESET,
                    materialTier = MaterialQualityTier.STANDARD,
                    hourlyLaborRate = profile.hourlyLaborRate,
                    materialMarkupPercent = profile.materialMarkupPercent,
                    taxRatePercent = profile.taxRatePercent,
                    voiceTranscript = walkthrough.transcript,
                    selectedScopeChips = walkthrough.scopeChips,
                    capturedFrames = walkthrough.parseFilePaths(),
                    priceBook = priceBook
                )
            }
        }

        val coordinator = com.example.sync.WalkthroughSyncBatchCoordinator(
            store = fakeStore,
            quotaGate = fakeQuota,
            backendGateway = flakyGateway,
            clockMs = { now }
        )

        val firstPass = coordinator.syncPendingWalkthroughs { synced, total ->
            progressEvents.add(synced to total)
        }
        assertTrue(firstPass is com.example.sync.BatchSyncOutcome.RetryableFailure)
        val retryOutcome = firstPass as com.example.sync.BatchSyncOutcome.RetryableFailure
        assertEquals(1, retryOutcome.syncedCount)
        assertEquals(1, retryOutcome.remainingCount)
        assertEquals(listOf(1L, 2L), syncedOrder)
        assertEquals(listOf(0 to 2, 1 to 2), progressEvents)
        // Item 1 is READY with linked quote; Item 2 reverted safely to PENDING and credit refunded
        assertEquals(com.example.data.WalkthroughStatus.READY, fakeStore.walkthroughStatus(1L))
        assertTrue(fakeStore.walkthroughLinkedQuoteId(1L) != null)
        assertEquals(com.example.data.WalkthroughStatus.PENDING, fakeStore.walkthroughStatus(2L))
        assertEquals(2, fakeQuota.reservedCount)
        assertEquals(1, fakeQuota.refundedCount)
        assertEquals(1, fakeStore.quotesUsedCount)

        // 2. Connectivity returns: second pass finishes remaining item 2 cleanly
        val healthyCoordinator = com.example.sync.WalkthroughSyncBatchCoordinator(
            store = fakeStore,
            quotaGate = fakeQuota,
            backendGateway = object : com.example.sync.WalkthroughBackendGateway {
                override suspend fun syncWalkthroughToQuote(
                    walkthrough: com.example.data.JobWalkthrough,
                    existingQuote: com.example.data.QuoteEntity?,
                    profile: com.example.data.ContractorProfileEntity,
                    priceBook: List<com.example.data.PriceBookItemEntity>,
                    routeTier: com.example.ai.AiCapabilityTier,
                    onCascadeToLite: () -> Unit,
                    byokApiKey: String
                ): com.example.data.QuoteEntity {
                    return OfflineTradeCalculators.generateDeterministicQuote(
                        title = walkthrough.title,
                        clientName = "Client",
                        clientPhone = "",
                        jobAddress = "",
                        tradeType = TradeTemplateType.TRIM_BASEBOARD,
                        captureTier = CaptureTier.VIDEO_WALKTHROUGH,
                        lengthFt = walkthrough.length.toInt(),
                        widthFt = walkthrough.width.toInt(),
                        ceilingHeightFt = walkthrough.height.toInt(),
                        dimensionSource = DimensionSource.ROOM_PRESET,
                        materialTier = MaterialQualityTier.STANDARD,
                        hourlyLaborRate = profile.hourlyLaborRate,
                        materialMarkupPercent = profile.materialMarkupPercent,
                        taxRatePercent = profile.taxRatePercent,
                        voiceTranscript = walkthrough.transcript,
                        selectedScopeChips = walkthrough.scopeChips,
                        capturedFrames = walkthrough.parseFilePaths(),
                        priceBook = priceBook
                    )
                }
            },
            clockMs = { now + 60_000L }
        )

        val secondPass = healthyCoordinator.syncPendingWalkthroughs()
        assertEquals(com.example.sync.BatchSyncOutcome.Success(syncedCount = 1, remainingCount = 0), secondPass)
        assertEquals(com.example.data.WalkthroughStatus.READY, fakeStore.walkthroughStatus(2L))
        assertEquals(2, fakeStore.quotesUsedCount)
    }

    @Test
    fun walkthroughSyncCoordinator_respectsSimulatedOfflineAndQuotaDeferralAndConstraints() = kotlinx.coroutines.runBlocking {
        val pendingItem = com.example.data.JobWalkthrough(
            id = 10L,
            timestamp = 1_000L,
            status = com.example.data.WalkthroughStatus.PENDING,
            title = "Basement Drywall"
        )
        val offlineStore = InMemoryWalkthroughSyncStore(
            profile = com.example.data.ContractorProfileEntity(simulateOfflineDeadZone = true),
            priceBook = ScopeCraftDatabase.defaultPriceBookCatalog(),
            walkthroughs = mutableListOf(pendingItem)
        )
        val quotaGate = FakeWalkthroughQuotaGate(
            snapshot = com.example.ai.UsageQuotaSnapshot(dailyAllowance = 5, visionUsed = 5)
        )
        var gatewayCalls = 0
        val noopGateway = object : com.example.sync.WalkthroughBackendGateway {
            override suspend fun syncWalkthroughToQuote(
                walkthrough: com.example.data.JobWalkthrough,
                existingQuote: com.example.data.QuoteEntity?,
                profile: com.example.data.ContractorProfileEntity,
                priceBook: List<com.example.data.PriceBookItemEntity>,
                routeTier: com.example.ai.AiCapabilityTier,
                onCascadeToLite: () -> Unit,
                byokApiKey: String
            ): com.example.data.QuoteEntity {
                gatewayCalls++
                error("Should not invoke backend when offline or quota exhausted")
            }
        }

        // Simulated offline dead-zone skips cleanly and preserves PENDING status
        val offlineResult = com.example.sync.WalkthroughSyncBatchCoordinator(
            store = offlineStore,
            quotaGate = quotaGate,
            backendGateway = noopGateway
        ).syncPendingWalkthroughs()
        assertEquals(com.example.sync.BatchSyncOutcome.SkippedOffline(remainingCount = 1), offlineResult)
        assertEquals(0, gatewayCalls)
        assertEquals(com.example.data.WalkthroughStatus.PENDING, offlineStore.walkthroughStatus(10L))

        // Online but daily quota exhausted defers without losing pending item
        offlineStore.profile = offlineStore.profile.copy(simulateOfflineDeadZone = false)
        val quotaResult = com.example.sync.WalkthroughSyncBatchCoordinator(
            store = offlineStore,
            quotaGate = quotaGate,
            backendGateway = noopGateway
        ).syncPendingWalkthroughs()
        assertEquals(
            com.example.sync.BatchSyncOutcome.QuotaDeferred(syncedCount = 0, remainingCount = 1),
            quotaResult
        )
        assertEquals(0, gatewayCalls)
        assertEquals(com.example.data.WalkthroughStatus.PENDING, offlineStore.walkthroughStatus(10L))

        // Verify WorkManager connected-network constraint and retry classification
        val constraints = com.example.sync.WalkthroughSyncScheduler.connectedNetworkConstraints()
        assertEquals(androidx.work.NetworkType.CONNECTED, constraints.requiredNetworkType)
        assertTrue(com.example.sync.WalkthroughSyncBatchCoordinator.isRetryableError(java.io.IOException("offline")))
        assertTrue(com.example.sync.WalkthroughSyncBatchCoordinator.isRetryableError(RuntimeException("503 Service Unavailable")))
        assertEquals(
            false,
            com.example.sync.WalkthroughSyncBatchCoordinator.isRetryableError(IllegalArgumentException("Malformed schema"))
        )
    }

    @Test
    fun scopeAdvisorAndImageRouting_enforceSlidingWindowWeightedCreditsAndLocalReflex() {
        // 1. Sliding context window strictly caps at 6 turns and skips streaming placeholders
        val messages = (1..10).map { i ->
            com.example.ai.AdvisorMessage(
                isUser = i % 2 == 1,
                text = "Turn $i"
            )
        } + com.example.ai.AdvisorMessage(isUser = false, text = "partial...", isStreaming = true)

        val trimmed = com.example.ai.SlidingContextWindow.trimHistory(messages)
        assertEquals(6, trimmed.size)
        assertEquals("Turn 5", trimmed.first().second)
        assertEquals("Turn 10", trimmed.last().second)

        // 2. Local Reflex Engine answers using actual QuoteEntity metrics at 0 cloud tokens
        val catalog = ScopeCraftDatabase.defaultPriceBookCatalog()
        val quote = OfflineTradeCalculators.generateDeterministicQuote(
            title = "Master Suite Repaint",
            clientName = "Jordan",
            clientPhone = "555-0199",
            jobAddress = "42 Elm St",
            tradeType = TradeTemplateType.INTERIOR_PAINT,
            captureTier = CaptureTier.OFFLINE_CALCULATOR,
            lengthFt = 16,
            widthFt = 14,
            ceilingHeightFt = 9,
            dimensionSource = DimensionSource.MANUAL_STEPPER,
            materialTier = MaterialQualityTier.STANDARD,
            hourlyLaborRate = 80.0,
            materialMarkupPercent = 20.0,
            taxRatePercent = 8.0,
            voiceTranscript = "Paint walls two coats",
            selectedScopeChips = listOf("paint_walls_2c"),
            capturedFrames = emptyList(),
            priceBook = catalog
        )
        val profile = com.example.data.ContractorProfileEntity(companyName = "Apex Paint Co")
        val pitch = com.example.ai.LocalScopeReflexEngine.answerForAction(
            com.example.ai.AdvisorQuickAction.CLIENT_PITCH,
            quote,
            profile
        )
        assertTrue(pitch.contains("Jordan"))
        assertTrue(pitch.contains("Apex Paint Co"))
        assertTrue(pitch.contains("16×14×9"))

        val objection = com.example.ai.LocalScopeReflexEngine.answerForAction(
            com.example.ai.AdvisorQuickAction.PRICE_OBJECTION,
            quote,
            profile
        )
        assertTrue(objection.contains("Budget"))

        // 3. Weighted credit routing: 1 credit left allows Advisor (1 cr) in Eco Lite, but routes Image Preview (2 cr) to Local
        val oneCreditLeft = com.example.ai.UsageQuotaSnapshot(
            dailyAllowance = 5,
            visionUsed = 2,
            previewUsed = 1 // 1 * 2 = 2 credits -> totalCloudUsed = 4 -> 1 remaining
        )
        assertEquals(4, oneCreditLeft.totalCloudUsed)
        assertEquals(1, oneCreditLeft.remainingCredits)

        val advisorRoute = com.example.ai.AiModelConfig.resolveAdvisorRoute(
            snapshot = oneCreditLeft,
            forceEcoLite = false,
            isOffline = false
        )
        assertEquals(com.example.ai.AiCapabilityTier.ECONOMY_LITE_CLOUD, advisorRoute.tier)

        val imageRouteInsufficient = com.example.ai.AiModelConfig.resolveImageRoute(
            snapshot = oneCreditLeft,
            forceEcoLite = false,
            isOffline = false
        )
        assertEquals(com.example.ai.AiCapabilityTier.LOCAL_DETERMINISTIC, imageRouteInsufficient.tier)

        // BYOK key routes directly to Tier 1 Studio Image model regardless of free allowance
        val byokSnapshot = oneCreditLeft.copy(byokApiKey = "AIzaTestUserKey12345")
        val byokImageRoute = com.example.ai.AiModelConfig.resolveImageRoute(
            snapshot = byokSnapshot,
            forceEcoLite = false,
            isOffline = false
        )
        assertEquals(com.example.ai.AiCapabilityTier.PRIMARY_CLOUD, byokImageRoute.tier)
        assertEquals(com.example.ai.AiModelConfig.PRIMARY_IMAGE_MODEL, byokImageRoute.modelId)
    }

    @Test
    fun donationPlacements_enforceSatisfactionSafeguardCooldownsMilestonesAndActiveSupporter() {
        val dayMs = 86_400_000L
        val now = 300L * dayMs

        // New user never sees Home donation banner
        val newUser = com.example.engagement.SuggestionStateSnapshot(
            firstInstallMs = now - 1L * dayMs,
            sessionCount = 2,
            successfulQuoteCount = 2
        )
        assertEquals(false, com.example.engagement.SuggestionDecisionEngine.shouldShowDonationBanner(newUser, now))

        // Satisfied user (3+ ops, 3+ launches, 2+ days) sees Home banner
        val bannerEligible = com.example.engagement.SuggestionStateSnapshot(
            firstInstallMs = now - 3L * dayMs,
            sessionCount = 3,
            successfulQuoteCount = 3
        )
        assertTrue(com.example.engagement.SuggestionDecisionEngine.shouldShowDonationBanner(bannerEligible, now))

        // Dismissing banner silences it for 14 days
        val dismissedRecently = bannerEligible.copy(lastDonationBannerDismissMs = now - 7L * dayMs)
        assertEquals(false, com.example.engagement.SuggestionDecisionEngine.shouldShowDonationBanner(dismissedRecently, now))
        val dismissedPastCooldown = bannerEligible.copy(lastDonationBannerDismissMs = now - 15L * dayMs)
        assertTrue(com.example.engagement.SuggestionDecisionEngine.shouldShowDonationBanner(dismissedPastCooldown, now))

        // Active Supporter permanently disables Home banner, auto-prompt, and milestones
        val supporter = bannerEligible.copy(
            successfulQuoteCount = 10,
            isActiveSupporter = true
        )
        assertEquals(false, com.example.engagement.SuggestionDecisionEngine.shouldShowDonationBanner(supporter, now))
        assertEquals(null, com.example.engagement.SuggestionDecisionEngine.detectUncelebratedMilestone(supporter))

        // Smart Donation Auto-Prompt requires 7+ ops, 5+ sessions, never fires at APP_OPEN, and respects 45-day cooldown
        val donateReady = com.example.engagement.SuggestionStateSnapshot(
            firstInstallMs = now - 15L * dayMs,
            sessionCount = 5,
            currentSessionStartMs = now - 90_000L,
            successfulQuoteCount = 7,
            rateNeverAsk = true,
            shareNeverAsk = true,
            proUpgradeNeverAsk = true,
            availableUpdateVersionCode = 1
        )
        val runtime = com.example.engagement.SuggestionRuntimeContext(currentVersionCode = 1)
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = donateReady,
                triggerEvent = com.example.engagement.AppEventType.APP_OPEN,
                nowMs = now,
                runtime = runtime
            )
        )
        assertEquals(
            com.example.engagement.InAppSuggestionType.DONATE,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = donateReady,
                triggerEvent = com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                nowMs = now,
                runtime = runtime
            )
        )
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = donateReady.copy(lastDonationPromptMs = now - 20L * dayMs),
                triggerEvent = com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                nowMs = now,
                runtime = runtime
            )
        )
        assertEquals(
            null,
            com.example.engagement.SuggestionDecisionEngine.decideSuggestion(
                state = donateReady.copy(isActiveSupporter = true),
                triggerEvent = com.example.engagement.AppEventType.QUOTE_EXPORTED_PDF,
                nowMs = now,
                runtime = runtime
            )
        )

        // Milestones trigger cleanly at 10, 25, 50 and only once each
        assertEquals(10, com.example.engagement.SuggestionDecisionEngine.detectUncelebratedMilestone(donateReady.copy(successfulQuoteCount = 10)))
        assertEquals(null, com.example.engagement.SuggestionDecisionEngine.detectUncelebratedMilestone(donateReady.copy(successfulQuoteCount = 10, lastCelebratedMilestone = 10)))
        assertEquals(25, com.example.engagement.SuggestionDecisionEngine.detectUncelebratedMilestone(donateReady.copy(successfulQuoteCount = 25, lastCelebratedMilestone = 10)))
        assertEquals(50, com.example.engagement.SuggestionDecisionEngine.detectUncelebratedMilestone(donateReady.copy(successfulQuoteCount = 50, lastCelebratedMilestone = 25)))
    }

    @Test
    fun donationConfigAndPlayBillingEvaluator_buildUrlsAndRecognizeTipSkus() {
        assertEquals("https://paypal.me/scopecraftapp/3USD", com.example.donation.DonationSupportConfig.buildPayPalUrl(3))
        assertEquals("https://paypal.me/scopecraftapp/10USD", com.example.donation.DonationSupportConfig.buildPayPalUrl(10))
        assertEquals("https://paypal.me/scopecraftapp", com.example.donation.DonationSupportConfig.buildPayPalUrl(null))
        assertEquals("https://ko-fi.com/scopecraftapp", com.example.donation.DonationSupportConfig.buildKoFiUrl())

        assertTrue(com.example.billing.BillingEntitlementEvaluator.isDonationProduct("scopecraft_tip_5"))
        assertEquals(false, com.example.billing.BillingEntitlementEvaluator.isDonationProduct("scopecraft_pro_monthly"))

        val completedTip = com.example.billing.BillingEntitlementEvaluator.PurchaseRecord(
            products = listOf("scopecraft_tip_5"),
            purchaseState = com.android.billingclient.api.Purchase.PurchaseState.PURCHASED
        )
        assertEquals("scopecraft_tip_5", com.example.billing.BillingEntitlementEvaluator.completedDonationProductId(completedTip))

        val pendingTip = completedTip.copy(purchaseState = com.android.billingclient.api.Purchase.PurchaseState.PENDING)
        assertEquals(null, com.example.billing.BillingEntitlementEvaluator.completedDonationProductId(pendingTip))
    }

    @Test
    fun bugfixRegression_exhaustedForceEcoLiteAndFloorLaborRescalingAndGrandTotal() {
        val exhausted = com.example.ai.UsageQuotaSnapshot(dailyAllowance = 5, visionUsed = 5)
        val exhaustedForcedEco = com.example.ai.AiModelConfig.resolveEstimateRoute(
            snapshot = exhausted,
            forceEcoLite = true,
            isOffline = false
        )
        assertEquals(com.example.ai.AiCapabilityTier.LOCAL_DETERMINISTIC, exhaustedForcedEco.tier)

        val catalog = ScopeCraftDatabase.defaultPriceBookCatalog()
        val lvpQuote = OfflineTradeCalculators.generateDeterministicQuote(
            title = "Living Room LVP",
            clientName = "Client",
            clientPhone = "555-0102",
            jobAddress = "300 Cedar Ln",
            tradeType = TradeTemplateType.FLOORING_LVP,
            captureTier = CaptureTier.OFFLINE_CALCULATOR,
            lengthFt = 10,
            widthFt = 10,
            ceilingHeightFt = 8,
            dimensionSource = DimensionSource.ROOM_PRESET,
            materialTier = MaterialQualityTier.STANDARD,
            hourlyLaborRate = 75.0,
            materialMarkupPercent = 20.0,
            taxRatePercent = 8.25,
            voiceTranscript = "",
            selectedScopeChips = listOf("install_lvp"),
            capturedFrames = emptyList(),
            priceBook = catalog
        )
        // Verify single-pass grandTotal matches component sum exactly
        assertEquals(
            lvpQuote.materialsWithMarkup + lvpQuote.laborSubtotal + lvpQuote.taxAmount,
            lvpQuote.grandTotal,
            0.001
        )
        // Changing ceiling height only should NOT change LVP flooring labor hours
        val tallerCeiling = OfflineTradeCalculators.rescaleQuoteForNewDimensions(
            quote = lvpQuote,
            newLengthFt = 10,
            newWidthFt = 10,
            newCeilingFt = 12,
            newSource = DimensionSource.MANUAL_STEPPER
        )
        val origLvpLabor = lvpQuote.parseLineItems().first { it.skuCode == "LAB-FLR-LVP" }.quantity
        val newLvpLabor = tallerCeiling.parseLineItems().first { it.skuCode == "LAB-FLR-LVP" }.quantity
        assertEquals(origLvpLabor, newLvpLabor, 0.01)
        assertTrue(tallerCeiling.aiInspectionSummary.contains("12' ceiling"))
    }

    @Test
    fun noSampleData_defaultsStartCleanForFreshUsers() {
        val defaultProfile = com.example.data.ContractorProfileEntity()
        assertEquals("", defaultProfile.companyName)
        assertEquals("", defaultProfile.contractorName)
        assertEquals("", defaultProfile.phone)
        assertEquals("", defaultProfile.licenseNumber)
        assertEquals(0, defaultProfile.quotesUsedThisMonth)

        val defaultDraft = com.example.ui.CaptureDraftState()
        assertEquals("", defaultDraft.title)
        assertEquals("", defaultDraft.clientName)
        assertEquals("", defaultDraft.clientPhone)
        assertEquals("", defaultDraft.jobAddress)
        assertEquals("", defaultDraft.voiceTranscript)
        assertTrue(defaultDraft.selectedScopeChips.isEmpty())
        assertTrue(defaultDraft.capturedFrameLabels.isEmpty())
        assertTrue(defaultDraft.capturedBitmaps.isEmpty())

        val catalog = ScopeCraftDatabase.defaultPriceBookCatalog()
        val blankQuote = OfflineTradeCalculators.generateDeterministicQuote(
            title = "",
            clientName = "",
            clientPhone = "",
            jobAddress = "",
            tradeType = TradeTemplateType.INTERIOR_PAINT,
            captureTier = CaptureTier.OFFLINE_CALCULATOR,
            lengthFt = 12,
            widthFt = 12,
            ceilingHeightFt = 8,
            dimensionSource = DimensionSource.MANUAL_STEPPER,
            materialTier = MaterialQualityTier.STANDARD,
            hourlyLaborRate = 75.0,
            materialMarkupPercent = 20.0,
            taxRatePercent = 8.25,
            voiceTranscript = "",
            selectedScopeChips = emptyList(),
            capturedFrames = emptyList(),
            priceBook = catalog
        )
        assertEquals("", blankQuote.clientName)
        assertEquals("", blankQuote.jobAddress)
        assertTrue(blankQuote.title.isNotBlank())
        val pitch = com.example.ai.LocalScopeReflexEngine.answerForAction(
            com.example.ai.AdvisorQuickAction.CLIENT_PITCH,
            blankQuote,
            defaultProfile
        )
        assertTrue(pitch.contains("ScopeCraft"))
    }
}

private class InMemoryWalkthroughSyncStore(
    var profile: com.example.data.ContractorProfileEntity,
    private val priceBook: List<com.example.data.PriceBookItemEntity>,
    private val walkthroughs: MutableList<com.example.data.JobWalkthrough>
) : com.example.sync.WalkthroughSyncStore {
    private val quotes = mutableMapOf<Long, com.example.data.QuoteEntity>()
    private var nextQuoteId = 100L
    var quotesUsedCount = 0

    fun walkthroughStatus(id: Long): com.example.data.WalkthroughStatus? =
        walkthroughs.firstOrNull { it.id == id }?.status

    fun walkthroughLinkedQuoteId(id: Long): Long? =
        walkthroughs.firstOrNull { it.id == id }?.linkedQuoteId

    override suspend fun getOrInitProfile(): com.example.data.ContractorProfileEntity = profile
    override suspend fun getAllPriceBookItems(): List<com.example.data.PriceBookItemEntity> = priceBook

    override suspend fun recoverStaleProcessingWalkthroughs(staleBeforeTimestamp: Long): Int {
        var recovered = 0
        for (i in walkthroughs.indices) {
            val item = walkthroughs[i]
            if (item.status == com.example.data.WalkthroughStatus.PROCESSING && item.timestamp < staleBeforeTimestamp) {
                walkthroughs[i] = item.copy(status = com.example.data.WalkthroughStatus.PENDING)
                recovered++
            }
        }
        return recovered
    }

    override suspend fun getPendingWalkthroughs(): List<com.example.data.JobWalkthrough> =
        walkthroughs.filter { it.status == com.example.data.WalkthroughStatus.PENDING }
            .sortedBy { it.timestamp }

    override suspend fun getQuoteById(id: Long): com.example.data.QuoteEntity? = quotes[id]

    override suspend fun updateWalkthroughStatus(
        walkthroughId: Long,
        status: com.example.data.WalkthroughStatus,
        linkedQuoteId: Long?
    ) {
        val idx = walkthroughs.indexOfFirst { it.id == walkthroughId }
        if (idx >= 0) {
            walkthroughs[idx] = walkthroughs[idx].copy(status = status, linkedQuoteId = linkedQuoteId)
        }
    }

    override suspend fun saveQuote(quote: com.example.data.QuoteEntity): Long {
        val assignedId = if (quote.id > 0L) quote.id else nextQuoteId++
        quotes[assignedId] = quote.copy(id = assignedId)
        return assignedId
    }

    override suspend fun incrementQuotesUsed() {
        quotesUsedCount++
    }
}

private class FakeWalkthroughQuotaGate(
    private var snapshot: com.example.ai.UsageQuotaSnapshot
) : com.example.sync.WalkthroughQuotaGate {
    var reservedCount = 0
    var refundedCount = 0

    override fun refreshRollover(): com.example.ai.UsageQuotaSnapshot = snapshot

    override fun reserveCredit(feature: com.example.ai.AiFeatureType): Boolean {
        if (snapshot.isExhausted) return false
        reservedCount++
        snapshot = when (feature) {
            com.example.ai.AiFeatureType.VISION_ESTIMATE -> snapshot.copy(visionUsed = snapshot.visionUsed + 1)
            com.example.ai.AiFeatureType.TEXT_ESTIMATE -> snapshot.copy(textAiUsed = snapshot.textAiUsed + 1)
            com.example.ai.AiFeatureType.VOICE_CLEANUP -> snapshot
            com.example.ai.AiFeatureType.SCOPE_ADVISOR -> snapshot.copy(advisorUsed = snapshot.advisorUsed + 1)
            com.example.ai.AiFeatureType.FINISH_PREVIEW -> snapshot.copy(previewUsed = snapshot.previewUsed + 1)
        }
        return true
    }

    override fun refundCredit(feature: com.example.ai.AiFeatureType) {
        refundedCount++
        snapshot = when (feature) {
            com.example.ai.AiFeatureType.VISION_ESTIMATE -> snapshot.copy(visionUsed = (snapshot.visionUsed - 1).coerceAtLeast(0))
            com.example.ai.AiFeatureType.TEXT_ESTIMATE -> snapshot.copy(textAiUsed = (snapshot.textAiUsed - 1).coerceAtLeast(0))
            com.example.ai.AiFeatureType.VOICE_CLEANUP -> snapshot
            com.example.ai.AiFeatureType.SCOPE_ADVISOR -> snapshot.copy(advisorUsed = (snapshot.advisorUsed - 1).coerceAtLeast(0))
            com.example.ai.AiFeatureType.FINISH_PREVIEW -> snapshot.copy(previewUsed = (snapshot.previewUsed - 1).coerceAtLeast(0))
        }
    }

    override fun recordCascadeToLite() {}
}

