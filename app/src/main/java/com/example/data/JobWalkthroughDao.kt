package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JobWalkthroughDao {
    @Query("SELECT * FROM job_walkthroughs ORDER BY timestamp DESC")
    fun observeAllWalkthroughs(): Flow<List<JobWalkthrough>>

    @Query("SELECT * FROM job_walkthroughs ORDER BY timestamp DESC")
    suspend fun getAllWalkthroughs(): List<JobWalkthrough>

    @Query("SELECT * FROM job_walkthroughs WHERE status = :status ORDER BY timestamp DESC")
    fun observeWalkthroughsByStatus(status: WalkthroughStatus): Flow<List<JobWalkthrough>>

    @Query("SELECT * FROM job_walkthroughs WHERE status = :status ORDER BY timestamp ASC")
    suspend fun getWalkthroughsByStatus(status: WalkthroughStatus): List<JobWalkthrough>

    @Query("SELECT * FROM job_walkthroughs WHERE id = :id LIMIT 1")
    fun observeWalkthroughById(id: Long): Flow<JobWalkthrough?>

    @Query("SELECT * FROM job_walkthroughs WHERE id = :id LIMIT 1")
    suspend fun getWalkthroughById(id: Long): JobWalkthrough?

    @Query("SELECT * FROM job_walkthroughs WHERE linked_quote_id = :quoteId LIMIT 1")
    suspend fun getWalkthroughByQuoteId(quoteId: Long): JobWalkthrough?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWalkthrough(walkthrough: JobWalkthrough): Long

    @Update
    suspend fun updateWalkthrough(walkthrough: JobWalkthrough)

    @Query(
        "UPDATE job_walkthroughs SET status = :status, linked_quote_id = :linkedQuoteId, timestamp = :timestamp WHERE id = :id"
    )
    suspend fun updateStatus(
        id: Long,
        status: WalkthroughStatus,
        linkedQuoteId: Long?,
        timestamp: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE job_walkthroughs SET status = :pendingStatus WHERE status = :processingStatus AND timestamp < :staleBeforeTimestamp"
    )
    suspend fun resetStaleProcessingToPending(
        staleBeforeTimestamp: Long,
        processingStatus: WalkthroughStatus = WalkthroughStatus.PROCESSING,
        pendingStatus: WalkthroughStatus = WalkthroughStatus.PENDING
    ): Int

    @Delete
    suspend fun deleteWalkthrough(walkthrough: JobWalkthrough)

    @Query("DELETE FROM job_walkthroughs WHERE id = :id")
    suspend fun deleteWalkthroughById(id: Long)
}
