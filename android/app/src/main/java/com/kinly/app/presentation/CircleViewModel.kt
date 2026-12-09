package com.kinly.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinly.app.circles.CircleRepository
import com.kinly.app.circles.CircleResult
import com.kinly.app.circles.CircleSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface CircleUiState {
    data object SignedOut : CircleUiState
    data object Loading : CircleUiState
    data object Empty : CircleUiState
    data class Ready(val circles: List<CircleSummary>, val selectedId: UUID?) : CircleUiState
    data object Offline : CircleUiState
    data object Unavailable : CircleUiState
    data object SessionEnded : CircleUiState
    data class Invalid(val message: String) : CircleUiState
}

class CircleViewModel(private val repository: CircleRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<CircleUiState>(CircleUiState.SignedOut)
    val state: StateFlow<CircleUiState> = mutableState.asStateFlow()
    private var work: Job? = null
    private var pendingCreateId: UUID? = null
    private var selectedId: UUID? = null

    fun refresh() = launch {
        mutableState.value = CircleUiState.Loading
        applyList(repository.list())
    }

    fun select(circleId: UUID?) {
        selectedId = circleId
        val ready = mutableState.value as? CircleUiState.Ready ?: return
        mutableState.value = ready.copy(selectedId = circleId?.takeIf { id ->
            ready.circles.any { it.id == id }
        })
    }

    fun create(name: String) {
        val validated = validName(name) ?: return invalid("Enter a circle name using 1 to 80 characters.")
        val requestId = pendingCreateId ?: UUID.randomUUID().also { pendingCreateId = it }
        launch {
            when (val result = repository.create(validated, requestId)) {
                is CircleResult.Success -> {
                    pendingCreateId = null
                    selectedId = result.value.id
                    applyList(repository.list())
                }
                else -> applyFailure(result)
            }
        }
    }

    fun rename(circleId: UUID, name: String) {
        val validated = validName(name) ?: return invalid("Enter a circle name using 1 to 80 characters.")
        launch {
            when (val result = repository.rename(circleId, validated)) {
                is CircleResult.Success -> applyList(repository.list())
                else -> applyFailure(result)
            }
        }
    }

    fun leave(circleId: UUID) = mutate(repositoryCall = { repository.leave(circleId) }, circleId)

    fun delete(circleId: UUID) = mutate(repositoryCall = { repository.delete(circleId) }, circleId)

    fun clear() {
        work?.cancel()
        pendingCreateId = null
        selectedId = null
        mutableState.value = CircleUiState.SignedOut
    }

    private fun mutate(repositoryCall: suspend () -> CircleResult<Unit>, circleId: UUID) = launch {
        when (val result = repositoryCall()) {
            is CircleResult.Success -> {
                if (selectedId == circleId) selectedId = null
                applyList(repository.list())
            }
            else -> applyFailure(result)
        }
    }

    private fun launch(block: suspend () -> Unit) {
        work?.cancel()
        work = viewModelScope.launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                mutableState.value = CircleUiState.Unavailable
            }
        }
    }

    private fun applyList(result: CircleResult<List<CircleSummary>>) {
        when (result) {
            is CircleResult.Success -> {
                selectedId = selectedId?.takeIf { id -> result.value.any { it.id == id } }
                mutableState.value = if (result.value.isEmpty()) CircleUiState.Empty
                else CircleUiState.Ready(result.value, selectedId)
            }
            else -> applyFailure(result)
        }
    }

    private fun applyFailure(result: CircleResult<*>) {
        mutableState.value = when (result) {
            CircleResult.SignedOut -> CircleUiState.SignedOut
            CircleResult.SessionEnded -> CircleUiState.SessionEnded
            CircleResult.Offline -> CircleUiState.Offline
            CircleResult.Unavailable -> CircleUiState.Unavailable
            CircleResult.Invalid -> CircleUiState.Invalid("Circle details were not accepted.")
            CircleResult.NotFound -> CircleUiState.Invalid("That circle is no longer available.")
            CircleResult.OwnerCannotLeave -> CircleUiState.Invalid(
                "An owner must delete the circle or transfer ownership before leaving.",
            )
            is CircleResult.Success -> error("Success is handled by the caller")
        }
    }

    private fun validName(name: String): String? {
        val value = name.trim()
        val length = value.codePointCount(0, value.length)
        return value.takeIf { length in 1..80 && value.none(Char::isISOControl) }
    }

    private fun invalid(message: String) {
        mutableState.value = CircleUiState.Invalid(message)
    }

    companion object {
        fun factory(repository: CircleRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(CircleViewModel::class.java))
                    return CircleViewModel(repository) as T
                }
            }
    }
}
