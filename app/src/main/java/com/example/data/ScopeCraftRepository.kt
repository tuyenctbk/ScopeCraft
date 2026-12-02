package com.example.data

import kotlinx.coroutines.flow.Flow

class ScopeCraftRepository(
    private val dao: ScopeCraftDao,
    private val jobWalkthroughDao: JobWalkthroughDao
) {
    val allQuotes: Flow<List<QuoteEntity>> = dao.observeAllQuotes()
    val priceBook: Flow<List<PriceBookItemEntity>> = dao.observePriceBook()
    val contractorProfile: Flow<ContractorProfileEntity?> = dao.observeContractorProfile()
    val allWalkthroughs: Flow<List<JobWalkthrough>> = jobWalkthroughDao.observeAllWalkthroughs()
    val pendingOfflineWalkthroughs: Flow<List<JobWalkthrough>> =
        jobWalkthroughDao.observeWalkthroughsByStatus(WalkthroughStatus.PENDING)

    suspend fun ensureSeeded() {
        val existingProfile = dao.getContractorProfile()
        if (existingProfile == null) {
            dao.upsertContractorProfile(ContractorProfileEntity())
        }
        val existingCatalog = dao.getAllPriceBookItems()
        if (existingCatalog.isEmpty()) {
            dao.insertPriceBookItems(ScopeCraftDatabase.defaultPriceBookCatalog())
            ScopeCraftDatabase.defaultSampleQuotes().forEach { sample ->
                val quoteId = dao.insertQuote(sample)
                val samplePaths = sample.parseCapturedFrames().mapIndexed { index, _ ->
                    "captures/sample_walkthrough_frame_${index + 1}.jpg"
                }
                jobWalkthroughDao.insertWalkthrough(
                    JobWalkthrough(
                        timestamp = sample.createdAt,
                        status = WalkthroughStatus.READY,
                        filePaths = JobWalkthrough.encodeFilePaths(samplePaths),
                        transcript = sample.voiceTranscript,
                        length = sample.lengthFt.toFloat(),
                        width = sample.widthFt.toFloat(),
                        height = sample.ceilingHeightFt.toFloat(),
                        title = sample.title,
                        clientName = sample.clientName,
                        jobAddress = sample.jobAddress,
                        tradeType = sample.tradeType,
                        captureTier = sample.captureTier,
                        measurementSource = sample.dimensionSource,
                        scopeChips = sample.parseScopeChips(),
                        linkedQuoteId = quoteId
                    )
                )
            }
        }
    }

    suspend fun saveWalkthrough(walkthrough: JobWalkthrough): Long {
        return if (walkthrough.id == 0L) {
            jobWalkthroughDao.insertWalkthrough(walkthrough.copy(timestamp = System.currentTimeMillis()))
        } else {
            val updated = walkthrough.copy(timestamp = System.currentTimeMillis())
            jobWalkthroughDao.updateWalkthrough(updated)
            walkthrough.id
        }
    }

    suspend fun updateWalkthroughStatus(
        walkthroughId: Long,
        status: WalkthroughStatus,
        linkedQuoteId: Long? = null
    ) {
        jobWalkthroughDao.updateStatus(
            id = walkthroughId,
            status = status,
            linkedQuoteId = linkedQuoteId,
            timestamp = System.currentTimeMillis()
        )
    }

    suspend fun getWalkthroughById(id: Long): JobWalkthrough? = jobWalkthroughDao.getWalkthroughById(id)

    suspend fun getWalkthroughByQuoteId(quoteId: Long): JobWalkthrough? =
        jobWalkthroughDao.getWalkthroughByQuoteId(quoteId)

    suspend fun getPendingWalkthroughs(): List<JobWalkthrough> =
        jobWalkthroughDao.getWalkthroughsByStatus(WalkthroughStatus.PENDING)

    suspend fun recoverStaleProcessingWalkthroughs(staleBeforeTimestamp: Long): Int =
        jobWalkthroughDao.resetStaleProcessingToPending(staleBeforeTimestamp = staleBeforeTimestamp)

    suspend fun deleteWalkthrough(id: Long) = jobWalkthroughDao.deleteWalkthroughById(id)

    suspend fun getQuoteById(id: Long): QuoteEntity? = dao.getQuoteById(id)

    suspend fun saveQuote(quote: QuoteEntity): Long {
        return if (quote.id == 0L) {
            dao.insertQuote(quote.copy(updatedAt = System.currentTimeMillis()))
        } else {
            val updated = quote.copy(updatedAt = System.currentTimeMillis())
            dao.updateQuote(updated)
            quote.id
        }
    }

    suspend fun deleteQuote(id: Long) = dao.deleteQuoteById(id)

    suspend fun getAllPriceBookItems(): List<PriceBookItemEntity> = dao.getAllPriceBookItems()

    suspend fun saveCustomPriceOverride(
        skuCode: String,
        name: String,
        tradeCategory: String,
        unit: String,
        newStandardPrice: Double
    ) {
        val existing = dao.getPriceBookItemBySku(skuCode)
        if (existing != null) {
            dao.upsertPriceBookItem(
                existing.copy(
                    standardPrice = newStandardPrice,
                    budgetPrice = (newStandardPrice * 0.80),
                    proPrice = (newStandardPrice * 1.28),
                    customOverridePrice = newStandardPrice,
                    isCustomOverride = true
                )
            )
        } else {
            val generatedSku = if (skuCode.isNotBlank()) skuCode else "CUST-${System.currentTimeMillis() % 10000}"
            dao.upsertPriceBookItem(
                PriceBookItemEntity(
                    skuCode = generatedSku,
                    name = name,
                    tradeCategory = tradeCategory,
                    unit = unit,
                    budgetPrice = newStandardPrice * 0.80,
                    standardPrice = newStandardPrice,
                    proPrice = newStandardPrice * 1.28,
                    customOverridePrice = newStandardPrice,
                    isCustomOverride = true,
                    coverageInfo = "Contractor Custom Price Book Item",
                    supplierReference = "Saved Custom Supply House Price"
                )
            )
        }
    }

    suspend fun resetPriceBookItem(skuCode: String) {
        val defaultMatch = ScopeCraftDatabase.defaultPriceBookCatalog().find { it.skuCode == skuCode }
        if (defaultMatch != null) {
            dao.upsertPriceBookItem(defaultMatch)
        }
    }

    suspend fun getOrInitProfile(): ContractorProfileEntity {
        return dao.getContractorProfile() ?: ContractorProfileEntity().also {
            dao.upsertContractorProfile(it)
        }
    }

    suspend fun updateProfile(profile: ContractorProfileEntity) {
        dao.upsertContractorProfile(profile)
    }

    suspend fun incrementQuotesUsed() {
        val profile = getOrInitProfile()
        dao.upsertContractorProfile(
            profile.copy(quotesUsedThisMonth = profile.quotesUsedThisMonth + 1)
        )
    }
}
