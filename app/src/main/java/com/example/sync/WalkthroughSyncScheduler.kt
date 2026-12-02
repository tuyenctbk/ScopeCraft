package com.example.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

data class WalkthroughSyncUiState(
    val isRunning: Boolean = false,
    val isWaitingForNetwork: Boolean = false,
    val syncedCount: Int = 0,
    val totalCount: Int = 0,
    val hasFailedAttempt: Boolean = false
)

/**
 * Centralized WorkManager scheduler & observer for offline-first [com.example.data.JobWalkthrough]
 * background synchronization.
 *
 * Schedules unique, network-constrained work (`NetworkType.CONNECTED`) with exponential backoff
 * plus a low-overhead periodic safety net so pending walkthroughs automatically sync once
 * connectivity returns.
 */
object WalkthroughSyncScheduler {
    const val UNIQUE_ONE_TIME_SYNC_NAME = "scopecraft_pending_walkthrough_sync"
    const val UNIQUE_PERIODIC_SYNC_NAME = "scopecraft_periodic_walkthrough_sync"
    const val SYNC_WORK_TAG = "job_walkthrough_sync"

    private const val BACKOFF_INITIAL_DELAY_SEC = 30L
    private const val PERIODIC_INTERVAL_HOURS = 6L

    fun connectedNetworkConstraints(): Constraints {
        return Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
    }

    /**
     * Enqueues a network-constrained one-time sync worker that executes immediately if online
     * or automatically wakes up as soon as connectivity is restored.
     */
    fun enqueuePendingSync(context: Context, forceReplace: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<JobWalkthroughSyncWorker>()
            .setConstraints(connectedNetworkConstraints())
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                BACKOFF_INITIAL_DELAY_SEC,
                TimeUnit.SECONDS
            )
            .addTag(SYNC_WORK_TAG)
            .build()

        val policy = if (forceReplace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_ONE_TIME_SYNC_NAME, policy, request)
    }

    /**
     * Registers a periodic connected-network safety net (every 6 hours) so walkthroughs
     * deferred by quota or extended outages eventually sync without user intervention.
     */
    fun schedulePeriodicSafetyNetSync(context: Context) {
        val periodicRequest = PeriodicWorkRequestBuilder<JobWalkthroughSyncWorker>(
            PERIODIC_INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setConstraints(connectedNetworkConstraints())
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                BACKOFF_INITIAL_DELAY_SEC,
                TimeUnit.SECONDS
            )
            .addTag(SYNC_WORK_TAG)
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_SYNC_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodicRequest
            )
    }

    /**
     * Observes the current [WorkInfo] state for the unique walkthrough sync pipeline.
     */
    fun observeSyncState(context: Context): Flow<WalkthroughSyncUiState> {
        return WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(UNIQUE_ONE_TIME_SYNC_NAME)
            .map { infos ->
                val active = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
                    ?: infos.firstOrNull { it.state == WorkInfo.State.ENQUEUED }
                    ?: infos.firstOrNull()
                if (active == null) {
                    WalkthroughSyncUiState()
                } else {
                    val synced = if (active.state == WorkInfo.State.RUNNING) {
                        active.progress.getInt(JobWalkthroughSyncWorker.KEY_SYNCED_COUNT, 0)
                    } else {
                        active.outputData.getInt(JobWalkthroughSyncWorker.KEY_SYNCED_COUNT, 0)
                    }
                    val total = active.progress.getInt(JobWalkthroughSyncWorker.KEY_TOTAL_COUNT, 0)
                    WalkthroughSyncUiState(
                        isRunning = active.state == WorkInfo.State.RUNNING,
                        isWaitingForNetwork = active.state == WorkInfo.State.ENQUEUED ||
                            active.state == WorkInfo.State.BLOCKED,
                        syncedCount = synced,
                        totalCount = total,
                        hasFailedAttempt = active.state == WorkInfo.State.FAILED
                    )
                }
            }
            .catch { emit(WalkthroughSyncUiState()) }
    }
}
