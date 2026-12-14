package com.kinly.app.consent

import java.time.Instant
import java.util.UUID

enum class SharingPrecision { APPROXIMATE, PRECISE }

enum class SharingDuration(val seconds: Long?) {
    ONGOING(null),
    ONE_HOUR(3_600),
    EIGHT_HOURS(28_800),
    TWENTY_FOUR_HOURS(86_400),
}

data class SharingAudienceMember(
    val accountId: UUID,
    val displayName: String?,
    val verifiedEmail: String,
    val role: String,
)

data class SharingGrant(
    val circleId: UUID,
    val state: String,
    val precision: SharingPrecision?,
    val expiresAt: Instant?,
    val expiryTimezone: String?,
    val version: Long,
    val authorizedAudience: List<SharingAudienceMember>,
    val excludedMembers: List<SharingAudienceMember>,
    val locationCollectionActive: Boolean,
)

sealed interface SharingResult<out T> {
    data class Success<T>(val value: T) : SharingResult<T>
    data object SignedOut : SharingResult<Nothing>
    data object SessionEnded : SharingResult<Nothing>
    data object Offline : SharingResult<Nothing>
    data object Unavailable : SharingResult<Nothing>
    data object Invalid : SharingResult<Nothing>
    data object NotFound : SharingResult<Nothing>
    data object VersionConflict : SharingResult<Nothing>
}

interface SharingRepository {
    suspend fun get(circleId: UUID): SharingResult<SharingGrant>

    suspend fun change(
        circleId: UUID,
        requestId: UUID,
        expectedVersion: Long,
        state: String,
        precision: SharingPrecision?,
        expiresAt: Instant?,
        expiryTimezone: String?,
        confirmAudience: Boolean,
    ): SharingResult<SharingGrant>
}
