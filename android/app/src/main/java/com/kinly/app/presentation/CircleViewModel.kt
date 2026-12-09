package com.kinly.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinly.app.circles.CircleRepository
import com.kinly.app.circles.CircleResult
import com.kinly.app.circles.CircleSummary
import com.kinly.app.circles.CircleInvitation
import com.kinly.app.circles.CircleMember
import com.kinly.app.circles.InvitationReview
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

sealed interface MembershipUiState {
    data object Idle : MembershipUiState
    data class Loading(val circle: CircleSummary) : MembershipUiState
    data class Ready(
        val circle: CircleSummary,
        val members: List<CircleMember>,
        val invitations: List<CircleInvitation>,
        val invitationSecret: String? = null,
        val review: InvitationReview? = null,
        val message: String? = null,
    ) : MembershipUiState
    data class Error(val message: String) : MembershipUiState
}

class CircleViewModel(private val repository: CircleRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<CircleUiState>(CircleUiState.SignedOut)
    val state: StateFlow<CircleUiState> = mutableState.asStateFlow()
    private val mutableMembershipState = MutableStateFlow<MembershipUiState>(MembershipUiState.Idle)
    val membershipState: StateFlow<MembershipUiState> = mutableMembershipState.asStateFlow()
    private var work: Job? = null
    private var pendingCreateId: UUID? = null
    private var selectedId: UUID? = null
    private var reviewedSecret: String? = null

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

    fun manage(circle: CircleSummary) = launch {
        mutableMembershipState.value = MembershipUiState.Loading(circle)
        loadMembership(circle)
    }

    fun invite(circle: CircleSummary, email: String) {
        val canonical = email.trim().lowercase()
        if (!canonical.matches(Regex("[^@\\s]+@[^@\\s]+")) || canonical.length > 320) {
            mutableMembershipState.value = MembershipUiState.Error("Enter a valid verified email address.")
            return
        }
        launch {
            when (val result = repository.invite(circle.id, canonical, UUID.randomUUID())) {
                is CircleResult.Success -> loadMembership(circle, result.value.secret, "Invitation created. Membership still does not enable sharing.")
                else -> applyMembershipFailure(result)
            }
        }
    }

    fun reviewInvitation(secret: String) {
        val value = secret.trim()
        launch {
            when (val result = repository.reviewInvitation(value)) {
                is CircleResult.Success -> {
                    reviewedSecret = value
                    mutableMembershipState.value = MembershipUiState.Ready(
                        CircleSummary(result.value.circleId, result.value.circleName, com.kinly.app.circles.CircleRole.MEMBER),
                        emptyList(), emptyList(), review = result.value,
                    )
                }
                else -> applyMembershipFailure(result)
            }
        }
    }

    fun acceptReviewedInvitation() = respondToReviewed(accept = true)
    fun declineReviewedInvitation() = respondToReviewed(accept = false)

    fun cancelInvitation(circle: CircleSummary, invitationId: UUID) = launch {
        when (val result = repository.cancelInvitation(circle.id, invitationId)) {
            is CircleResult.Success -> loadMembership(circle, message = "Invitation cancelled.")
            else -> applyMembershipFailure(result)
        }
    }

    fun changeRole(circle: CircleSummary, member: CircleMember, role: com.kinly.app.circles.CircleRole) = launch {
        when (val result = repository.changeRole(circle.id, member.accountId, role, UUID.randomUUID())) {
            is CircleResult.Success -> loadMembership(circle, message = "Member role updated.")
            else -> applyMembershipFailure(result)
        }
    }

    fun removeMember(circle: CircleSummary, member: CircleMember) = launch {
        when (val result = repository.removeMember(circle.id, member.accountId)) {
            is CircleResult.Success -> loadMembership(circle, message = "Member access removed.")
            else -> applyMembershipFailure(result)
        }
    }

    fun transferOwnership(circle: CircleSummary, member: CircleMember) = launch {
        when (val result = repository.transferOwnership(circle.id, member.accountId, UUID.randomUUID())) {
            is CircleResult.Success -> {
                mutableMembershipState.value = MembershipUiState.Idle
                applyList(repository.list())
            }
            else -> applyMembershipFailure(result)
        }
    }

    fun hideInvitationSecret() {
        val current = mutableMembershipState.value as? MembershipUiState.Ready ?: return
        mutableMembershipState.value = current.copy(invitationSecret = null)
    }

    fun closeMembership() {
        reviewedSecret = null
        mutableMembershipState.value = MembershipUiState.Idle
    }

    fun clear() {
        work?.cancel()
        pendingCreateId = null
        selectedId = null
        reviewedSecret = null
        mutableState.value = CircleUiState.SignedOut
        mutableMembershipState.value = MembershipUiState.Idle
    }

    private suspend fun loadMembership(
        circle: CircleSummary,
        secret: String? = null,
        message: String? = null,
    ) {
        val members = repository.listMembers(circle.id)
        if (members !is CircleResult.Success) return applyMembershipFailure(members)
        val invitations = if (circle.role == com.kinly.app.circles.CircleRole.MEMBER) {
            CircleResult.Success(emptyList())
        } else {
            repository.listInvitations(circle.id)
        }
        if (invitations !is CircleResult.Success) return applyMembershipFailure(invitations)
        mutableMembershipState.value = MembershipUiState.Ready(
            circle, members.value, invitations.value, secret, message = message,
        )
    }

    private fun respondToReviewed(accept: Boolean) {
        val secret = reviewedSecret ?: return
        launch {
            val result = if (accept) repository.acceptInvitation(secret, UUID.randomUUID())
            else repository.declineInvitation(secret)
            when (result) {
                is CircleResult.Success -> {
                    reviewedSecret = null
                    mutableMembershipState.value = MembershipUiState.Idle
                    applyList(repository.list())
                }
                else -> applyMembershipFailure(result)
            }
        }
    }

    private fun applyMembershipFailure(result: CircleResult<*>) {
        mutableMembershipState.value = MembershipUiState.Error(
            when (result) {
                CircleResult.SignedOut, CircleResult.SessionEnded -> "Your session ended. Sign in again."
                CircleResult.Offline -> "Membership details are unavailable while offline."
                CircleResult.InvitationUnavailable -> "That invitation is unavailable, expired, or intended for another account."
                CircleResult.MembershipLimitReached -> "This circle has reached its member or invitation limit."
                CircleResult.NotFound -> "That circle or membership is no longer available."
                CircleResult.Invalid -> "Those membership details were not accepted."
                CircleResult.OwnerCannotLeave -> "Transfer ownership before leaving."
                CircleResult.Unavailable -> "Membership details are temporarily unavailable."
                is CircleResult.Success -> error("Success is handled by the caller")
            },
        )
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
                if (mutableMembershipState.value != MembershipUiState.Idle) {
                    mutableMembershipState.value = MembershipUiState.Error(
                        "Membership details are temporarily unavailable.",
                    )
                } else {
                    mutableState.value = CircleUiState.Unavailable
                }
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
            CircleResult.InvitationUnavailable -> CircleUiState.Invalid("That invitation is unavailable.")
            CircleResult.MembershipLimitReached -> CircleUiState.Invalid("Circle membership limit reached.")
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
