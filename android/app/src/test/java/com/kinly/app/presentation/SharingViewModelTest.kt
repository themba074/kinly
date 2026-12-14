package com.kinly.app.presentation

import com.kinly.app.circles.CircleRole
import com.kinly.app.circles.CircleSummary
import com.kinly.app.consent.SharingAudienceMember
import com.kinly.app.consent.SharingDuration
import com.kinly.app.consent.SharingGrant
import com.kinly.app.consent.SharingPrecision
import com.kinly.app.consent.SharingRepository
import com.kinly.app.consent.SharingResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class SharingViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsActivatesAndPausesOnlyTheSubjectsGrant() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeSharingRepository()
        val model = SharingViewModel(repository)

        model.load(repository.circle)
        advanceUntilIdle()
        assertEquals("PAUSED", (model.state.value as SharingUiState.Ready).grant.state)

        model.activate(SharingPrecision.APPROXIMATE, SharingDuration.ONE_HOUR)
        advanceUntilIdle()
        val active = (model.state.value as SharingUiState.Ready).grant
        assertEquals("ACTIVE", active.state)
        assertEquals(SharingPrecision.APPROXIMATE, active.precision)
        assertTrue(active.expiresAt != null)
        assertTrue(repository.lastConfirmAudience)

        model.pause()
        advanceUntilIdle()
        assertEquals("PAUSED", (model.state.value as SharingUiState.Ready).grant.state)
    }

    @Test
    fun versionConflictRefreshesTheCurrentServerChoice() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeSharingRepository()
        val model = SharingViewModel(repository)
        model.load(repository.circle)
        advanceUntilIdle()
        repository.conflictNext = true

        model.activate(SharingPrecision.PRECISE, SharingDuration.ONGOING)
        advanceUntilIdle()

        val ready = model.state.value as SharingUiState.Ready
        assertTrue(ready.message?.contains("another device") == true)
        assertEquals(repository.grant, ready.grant)
        assertEquals(2, repository.getCount)
    }

    @Test
    fun clearRemovesSensitiveAudienceFromMemoryState() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeSharingRepository()
        val model = SharingViewModel(repository)
        model.load(repository.circle)
        advanceUntilIdle()
        assertTrue((model.state.value as SharingUiState.Ready).grant.authorizedAudience.isNotEmpty())

        model.clear()

        assertEquals(SharingUiState.Idle, model.state.value)
    }

    private class FakeSharingRepository : SharingRepository {
        val circle = CircleSummary(UUID.randomUUID(), "Trusted adults", CircleRole.MEMBER)
        private val audience = SharingAudienceMember(
            UUID.randomUUID(),
            "Morgan",
            "morgan@example.invalid",
            "MEMBER",
        )
        var grant = SharingGrant(
            circle.id,
            "PAUSED",
            null,
            null,
            null,
            0,
            listOf(audience),
            emptyList(),
            false,
        )
        var conflictNext = false
        var lastConfirmAudience = false
        var getCount = 0

        override suspend fun get(circleId: UUID): SharingResult<SharingGrant> {
            getCount += 1
            return SharingResult.Success(grant)
        }

        override suspend fun change(
            circleId: UUID,
            requestId: UUID,
            expectedVersion: Long,
            state: String,
            precision: SharingPrecision?,
            expiresAt: Instant?,
            expiryTimezone: String?,
            confirmAudience: Boolean,
        ): SharingResult<SharingGrant> {
            if (conflictNext) {
                conflictNext = false
                return SharingResult.VersionConflict
            }
            lastConfirmAudience = confirmAudience
            grant = grant.copy(
                state = state,
                precision = precision,
                expiresAt = expiresAt,
                expiryTimezone = expiryTimezone,
                version = expectedVersion + 1,
            )
            return SharingResult.Success(grant)
        }
    }
}
