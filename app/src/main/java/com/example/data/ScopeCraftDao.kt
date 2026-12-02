package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ScopeCraftDao {
    @Query("SELECT * FROM quotes ORDER BY updatedAt DESC")
    fun observeAllQuotes(): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE id = :id LIMIT 1")
    suspend fun getQuoteById(id: Long): QuoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuote(quote: QuoteEntity): Long

    @Update
    suspend fun updateQuote(quote: QuoteEntity)

    @Query("DELETE FROM quotes WHERE id = :id")
    suspend fun deleteQuoteById(id: Long)

    @Query("SELECT * FROM price_book ORDER BY tradeCategory ASC, name ASC")
    fun observePriceBook(): Flow<List<PriceBookItemEntity>>

    @Query("SELECT * FROM price_book ORDER BY tradeCategory ASC, name ASC")
    suspend fun getAllPriceBookItems(): List<PriceBookItemEntity>

    @Query("SELECT * FROM price_book WHERE skuCode = :skuCode LIMIT 1")
    suspend fun getPriceBookItemBySku(skuCode: String): PriceBookItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPriceBookItems(items: List<PriceBookItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPriceBookItem(item: PriceBookItemEntity)

    @Query("SELECT * FROM contractor_profile WHERE id = 1 LIMIT 1")
    fun observeContractorProfile(): Flow<ContractorProfileEntity?>

    @Query("SELECT * FROM contractor_profile WHERE id = 1 LIMIT 1")
    suspend fun getContractorProfile(): ContractorProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContractorProfile(profile: ContractorProfileEntity)
}
