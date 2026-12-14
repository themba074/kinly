package com.kinly.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinly.app.circles.CircleSummary
import com.kinly.app.consent.SharingDuration
import com.kinly.app.consent.SharingGrant
import com.kinly.app.consent.SharingPrecision
import com.kinly.app.consent.SharingRepository
import com.kinly.app.consent.SharingResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

sealed interface SharingUiState {
    data object Idle : SharingUiState
    data class Loading(val circle: CircleSummary) : SharingUiState
    data class Ready(val circle: CircleSummary, val grant: SharingGrant, val message: String? = null) : SharingUiState
    data class Offline(val circle: CircleSummary) : SharingUiState
    data class Unavailable(val circle: CircleSummary) : SharingUiState
    data object SessionEnded : SharingUiState
    data object MembershipLost : SharingUiState
    data class Invalid(val circle: CircleSummary, val message: String) : SharingUiState
}

class SharingViewModel(private val repository: SharingRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<SharingUiState>(SharingUiState.Idle)
    val state: StateFlow<SharingUiState> = mutableState.asStateFlow()
    private var work: Job? = null

    fun load(circle: CircleSummary) = launch {
        mutableState.value = SharingUiState.Loading(circle)
        apply(circle, repository.get(circle.id))
    }

    fun activate(
        precision: SharingPrecision,
        duration: SharingDuration,
        confirmAudience: Boolean = true,
    ) {
        val ready = mutableState.value as? SharingUiState.Ready ?: return
        val expiresAt = duration.seconds?.let { Instant.now().plusSeconds(it) }
        val timezone = expiresAt?.let { ZoneId.systemDefault().id }
        mutate(
            ready,
            state = "ACTIVE",
            precision = precision,
            expiresAt = expiresAt,
            timezone = timezone,
            confirmAudience = confirmAudience,
            message = if (precision == SharingPrecision.PRECISE) {
                "Precise sharing choice saved. No location is collected in this build."
            } else {
                "Approximate sharing choice saved. No location is collected in this build."
            },
        )
    }

    fun pause() {
        val ready = mutableState.value as? SharingUiState.Ready ?: return
        mutate(ready, "PAUSED", null, null, null, false, "Sharing paused immediately.")
    }

    fun clear() {
        work?.cancel()
        mutableState.value = SharingUiState.Idle
    }

    private fun mutate(
        ready: SharingUiState.Ready,
        state: String,
        precision: SharingPrecision?,
        expiresAt: Instant?,
        timezone: String?,
        confirmAudience: Boolean,
        message: String,
    ) = launch {
        mutableState.value = SharingUiState.Loading(ready.circle)
        val result = repository.change(
            ready.circle.id,
            UUID.randomUUID(),
            ready.grant.version,
            state,
            precision,
            expiresAt,
            timezone,
            confirmAudience,
        )
        when (result) {
            is SharingResult.Success -> mutableState.value = SharingUiState.Ready(ready.circle, result.value, message)
            SharingResult.VersionConflict -> {
                apply(ready.circle, repository.get(ready.circle.id), "Sharing changed on another device. Review the current choice.")
            }
            else -> apply(ready.circle, result)
        }
    }

    private fun launch(block: suspend () -> Unit) {
        work?.cancel()
        work = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val circle = when (val current = mutableState.value) {
                    is SharingUiState.Loading -> current.circle
                    is SharingUiState.Ready -> current.circle
                    else -> null
                }
                mutableState.value = circle?.let { SharingUiState.Unavailable(it) } ?: SharingUiState.Idle
            }
        }
    }

    private fun apply(
        circle: CircleSummary,
        result: SharingResult<SharingGrant>,
        message: String? = null,
    ) {
        mutableState.value = when (result) {
            is SharingResult.Success -> SharingUiState.Ready(circle, result.value, message)
            SharingResult.SignedOut, SharingResult.SessionEnded -> SharingUiState.SessionEnded
            SharingResult.Offline -> SharingUiState.Offline(circle)
            SharingResult.NotFound -> SharingUiState.MembershipLost
            SharingResult.Invalid -> SharingUiState.Invalid(circle, "Sharing choice was not accepted.")
            SharingResult.VersionConflict -> SharingUiState.Invalid(circle, "Sharing changed on another device.")
            SharingResult.Unavailable -> SharingUiState.Unavailable(circle)
        }
    }

    companion object {
        fun factory(repository: SharingRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(SharingViewModel::class.java))
                    return SharingViewModel(repository) as T
                }
            }
    }
}
