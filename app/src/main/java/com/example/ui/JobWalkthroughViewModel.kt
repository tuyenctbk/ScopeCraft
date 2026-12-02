package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.JobWalkthrough
import com.example.data.JobWalkthroughDao
import com.example.data.WalkthroughStatus
import com.example.sync.WalkthroughSyncScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface JobWalkthroughUiState {
    data object Loading : JobWalkthroughUiState
    data class Success(val walkthroughs: List<JobWalkthrough>) : JobWalkthroughUiState
    data class Error(val message: String) : JobWalkthroughUiState
}

class JobWalkthroughViewModel(
    private val jobWalkthroughDao: JobWalkthroughDao,
    private val onPendingWalkthroughSaved: (() -> Unit)? = null,
    private val appContext: Context? = null
) : ViewModel() {

    val walkthroughs: StateFlow<List<JobWalkthrough>> = jobWalkthroughDao
        .observeAllWalkthroughs()
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val uiState: StateFlow<JobWalkthroughUiState> = jobWalkthroughDao
        .observeAllWalkthroughs()
        .map<List<JobWalkthrough>, JobWalkthroughUiState> { JobWalkthroughUiState.Success(it) }
        .catch { error ->
            emit(
                JobWalkthroughUiState.Error(
                    error.localizedMessage
                        ?: appContext?.getString(R.string.err_walkthrough_load)
                        ?: "Failed to load walkthroughs"
                )
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = JobWalkthroughUiState.Loading
        )

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun insertWalkthrough(walkthrough: JobWalkthrough) {
        viewModelScope.launch {
            runCatching {
                jobWalkthroughDao.insertWalkthrough(
                    walkthrough.copy(timestamp = System.currentTimeMillis())
                )
                if (walkthrough.status == WalkthroughStatus.PENDING) {
                    onPendingWalkthroughSaved?.invoke()
                }
            }.onFailure { error ->
                _lastError.value = error.localizedMessage
                    ?: appContext?.getString(R.string.err_walkthrough_save)
                    ?: "Failed to save walkthrough"
            }
        }
    }

    fun updateWalkthroughStatus(
        id: Long,
        status: WalkthroughStatus,
        linkedQuoteId: Long? = null
    ) {
        viewModelScope.launch {
            runCatching {
                jobWalkthroughDao.updateStatus(
                    id = id,
                    status = status,
                    linkedQuoteId = linkedQuoteId,
                    timestamp = System.currentTimeMillis()
                )
            }.onFailure { error ->
                _lastError.value = error.localizedMessage
                    ?: appContext?.getString(R.string.err_walkthrough_update)
                    ?: "Failed to update walkthrough status"
            }
        }
    }

    fun deleteWalkthrough(walkthrough: JobWalkthrough) {
        viewModelScope.launch {
            runCatching {
                jobWalkthroughDao.deleteWalkthrough(walkthrough)
            }.onFailure { error ->
                _lastError.value = error.localizedMessage
                    ?: appContext?.getString(R.string.err_walkthrough_delete)
                    ?: "Failed to delete walkthrough"
            }
        }
    }

    fun deleteWalkthroughById(id: Long) {
        viewModelScope.launch {
            runCatching {
                jobWalkthroughDao.deleteWalkthroughById(id)
            }.onFailure { error ->
                _lastError.value = error.localizedMessage
                    ?: appContext?.getString(R.string.err_walkthrough_delete)
                    ?: "Failed to delete walkthrough"
            }
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    class Factory(
        private val jobWalkthroughDao: JobWalkthroughDao,
        private val appContext: Context? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(JobWalkthroughViewModel::class.java)) {
                val triggerSync: (() -> Unit)? = appContext?.let { ctx ->
                    { WalkthroughSyncScheduler.enqueuePendingSync(ctx, forceReplace = false) }
                }
                return JobWalkthroughViewModel(jobWalkthroughDao, triggerSync, appContext?.applicationContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
