package com.example.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.ai.UsageQuotaManager
import com.example.data.ScopeCraftDatabase
import com.example.data.ScopeCraftRepository
import com.example.util.configureAppCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "JobWalkthroughSyncWork"

/**
 * WorkManager [CoroutineWorker] that drains pending [com.example.data.JobWalkthrough]
 * entities from Room and syncs them to the backend once network connectivity is available.
 *
 * Uses exponential backoff via [Result.retry] on transient connectivity/server errors
 * and guarantees offline-first resilience by never discarding local walkthrough data.
 */
class JobWalkthroughSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // Ensure Firebase + App Check are initialized even if OS launches worker in a fresh process
        configureAppCheck(applicationContext, intent = null)

        val database = ScopeCraftDatabase.getInstance(applicationContext)
        val repository = ScopeCraftRepository(
            dao = database.scopeCraftDao(),
            jobWalkthroughDao = database.jobWalkthroughDao()
        )
        val quotaManager = UsageQuotaManager(applicationContext)

        val coordinator = WalkthroughSyncBatchCoordinator(
            store = RoomWalkthroughSyncStore(repository),
            quotaGate = UsageQuotaManagerGate(quotaManager),
            backendGateway = FirebaseAiWalkthroughBackendGateway(applicationContext)
        )

        val outcome = coordinator.syncPendingWalkthroughs { synced, total ->
            setProgress(
                workDataOf(
                    KEY_SYNCED_COUNT to synced,
                    KEY_TOTAL_COUNT to total
                )
            )
        }

        when (outcome) {
            is BatchSyncOutcome.Success -> {
                Log.i(TAG, "Background sync complete: synced=${outcome.syncedCount}, remaining=${outcome.remainingCount}")
                Result.success(
                    workDataOf(
                        KEY_SYNCED_COUNT to outcome.syncedCount,
                        KEY_REMAINING_COUNT to outcome.remainingCount
                    )
                )
            }
            is BatchSyncOutcome.SkippedOffline -> {
                Log.i(TAG, "Background sync deferred: simulated offline mode active (${outcome.remainingCount} pending)")
                Result.success(
                    workDataOf(
                        KEY_SYNCED_COUNT to 0,
                        KEY_REMAINING_COUNT to outcome.remainingCount
                    )
                )
            }
            is BatchSyncOutcome.QuotaDeferred -> {
                Log.i(TAG, "Background sync deferred: daily quota reached (synced=${outcome.syncedCount}, remaining=${outcome.remainingCount})")
                Result.success(
                    workDataOf(
                        KEY_SYNCED_COUNT to outcome.syncedCount,
                        KEY_REMAINING_COUNT to outcome.remainingCount
                    )
                )
            }
            is BatchSyncOutcome.RetryableFailure -> {
                Log.w(
                    TAG,
                    "Transient sync error (attempt ${runAttemptCount + 1}/$MAX_RETRY_ATTEMPTS): ${outcome.reason}"
                )
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else {
                    Result.failure(
                        workDataOf(
                            KEY_SYNCED_COUNT to outcome.syncedCount,
                            KEY_REMAINING_COUNT to outcome.remainingCount
                        )
                    )
                }
            }
        }
    }

    companion object {
        const val MAX_RETRY_ATTEMPTS = 5
        const val KEY_SYNCED_COUNT = "synced_count"
        const val KEY_TOTAL_COUNT = "total_count"
        const val KEY_REMAINING_COUNT = "remaining_count"
    }
}
