package com.kinly.app.circles

import java.util.UUID

data class CircleSummary(
    val id: UUID,
    val name: String,
    val role: CircleRole,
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
}
