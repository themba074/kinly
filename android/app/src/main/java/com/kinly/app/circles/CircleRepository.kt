package com.kinly.app.circles

import java.util.UUID

data class CircleSummary(
    val id: UUID,
    val name: String,
    val role: CircleRole,
)

data class CircleMember(
    val accountId: UUID,
    val displayName: String?,
    val verifiedEmail: String,
    val role: CircleRole,
)

data class CircleInvitation(
    val id: UUID,
    val intendedEmail: String,
    val state: String,
    val expiresAt: String,
)

data class InvitationCreated(
    val invitation: CircleInvitation,
    val secret: String?,
)

data class InvitationReview(
    val circleId: UUID,
    val circleName: String,
    val inviterDisplayName: String?,
    val expiresAt: String,
)

enum class CircleRole { OWNER, ADMINISTRATOR, MEMBER }

sealed interface CircleResult<out T> {
    data class Success<T>(val value: T) : CircleResult<T>
    data object SignedOut : CircleResult<Nothing>
    data object SessionEnded : CircleResult<Nothing>
    data object Offline : CircleResult<Nothing>
    data object Unavailable : CircleResult<Nothing>
    data object Invalid : CircleResult<Nothing>
    data object NotFound : CircleResult<Nothing>
    data object OwnerCannotLeave : CircleResult<Nothing>
    data object InvitationUnavailable : CircleResult<Nothing>
    data object MembershipLimitReached : CircleResult<Nothing>
}

fun interface AccessTokenProvider {
    fun accessToken(): String?
}

interface CircleRepository {
    suspend fun list(): CircleResult<List<CircleSummary>>
    suspend fun create(name: String, requestId: UUID): CircleResult<CircleSummary>
    suspend fun rename(circleId: UUID, name: String): CircleResult<CircleSummary>
    suspend fun leave(circleId: UUID): CircleResult<Unit>
    suspend fun delete(circleId: UUID): CircleResult<Unit>
    suspend fun listMembers(circleId: UUID): CircleResult<List<CircleMember>>
    suspend fun listInvitations(circleId: UUID): CircleResult<List<CircleInvitation>>
    suspend fun invite(circleId: UUID, email: String, requestId: UUID): CircleResult<InvitationCreated>
    suspend fun reviewInvitation(secret: String): CircleResult<InvitationReview>
    suspend fun acceptInvitation(secret: String, requestId: UUID): CircleResult<CircleMember>
    suspend fun declineInvitation(secret: String): CircleResult<Unit>
    suspend fun cancelInvitation(circleId: UUID, invitationId: UUID): CircleResult<Unit>
    suspend fun changeRole(
        circleId: UUID,
        accountId: UUID,
        role: CircleRole,
        requestId: UUID,
    ): CircleResult<CircleMember>
    suspend fun removeMember(circleId: UUID, accountId: UUID): CircleResult<Unit>
    suspend fun transferOwnership(
        circleId: UUID,
        accountId: UUID,
        requestId: UUID,
    ): CircleResult<CircleMember>
}
