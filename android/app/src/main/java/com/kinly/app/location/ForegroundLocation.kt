package com.kinly.app.location

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

data class ForegroundLocationSample(
    val sampleId: UUID,
    val capturedAt: Instant,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
)

enum class ForegroundPermission { DENIED, APPROXIMATE, PRECISE }

sealed interface ForegroundLocationResult {
    data class Uploaded(val outcome: String) : ForegroundLocationResult
    data object PermissionDenied : ForegroundLocationResult
    data object MembershipLost : ForegroundLocationResult
    data object Offline : ForegroundLocationResult
    data object Unavailable : ForegroundLocationResult
}

interface ForegroundLocationSource {
    suspend fun current(): ForegroundLocationSample?
}

interface ForegroundLocationRepository {
    suspend fun upload(circleId: UUID, sample: ForegroundLocationSample): ForegroundLocationResult
}

sealed interface ForegroundLocationUiState {
    data object Idle : ForegroundLocationUiState
    data class PermissionRequired(val explanation: String) : ForegroundLocationUiState
    data object Loading : ForegroundLocationUiState
    data class Uploaded(val sample: ForegroundLocationSample, val outcome: String) : ForegroundLocationUiState
    data object MembershipLost : ForegroundLocationUiState
    data object Offline : ForegroundLocationUiState
    data object Unavailable : ForegroundLocationUiState
}

class ForegroundLocationViewModel(
    private val source: ForegroundLocationSource,
    private val repository: ForegroundLocationRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow<ForegroundLocationUiState>(ForegroundLocationUiState.Idle)
    val state: StateFlow<ForegroundLocationUiState> = mutableState.asStateFlow()

    fun collect(circleId: UUID, permission: ForegroundPermission) {
        if (permission == ForegroundPermission.DENIED) {
            mutableState.value = ForegroundLocationUiState.PermissionRequired(
                "Kinly uses your location only while you choose to share in this circle.",
            )
            return
        }
        viewModelScope.launch {
            mutableState.value = ForegroundLocationUiState.Loading
            try {
                val sample = source.current() ?: run {
                    mutableState.value = ForegroundLocationUiState.Unavailable
                    return@launch
                }
                when (val result = repository.upload(circleId, sample)) {
                    is ForegroundLocationResult.Uploaded ->
                        mutableState.value = ForegroundLocationUiState.Uploaded(sample, result.outcome)
                    ForegroundLocationResult.MembershipLost ->
                        mutableState.value = ForegroundLocationUiState.MembershipLost
                    ForegroundLocationResult.Offline ->
                        mutableState.value = ForegroundLocationUiState.Offline
                    ForegroundLocationResult.PermissionDenied ->
                        mutableState.value = ForegroundLocationUiState.PermissionRequired(
                            "Location permission is required only for this foreground sharing action.",
                        )
                    ForegroundLocationResult.Unavailable ->
                        mutableState.value = ForegroundLocationUiState.Unavailable
                }
            } catch (_: Exception) {
                mutableState.value = ForegroundLocationUiState.Unavailable
            }
        }
    }

    fun clear() {
        mutableState.value = ForegroundLocationUiState.Idle
    }
}
