package com.kinly.app.presentation

import com.kinly.app.circles.CircleRepository
import com.kinly.app.circles.CircleResult
import com.kinly.app.circles.CircleRole
import com.kinly.app.circles.CircleSummary
import com.kinly.app.circles.CircleInvitation
import com.kinly.app.circles.CircleMember
import com.kinly.app.circles.InvitationCreated
import com.kinly.app.circles.InvitationReview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class CircleViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsSelectsCreatesRenamesAndDeletesWithoutPersistingSelection() =
        runTest(mainDispatcherRule.dispatcher) {
            val repository = FakeCircleRepository()
            val model = CircleViewModel(repository)
            model.refresh()
            advanceUntilIdle()
            assertEquals(CircleUiState.Empty, model.state.value)

            model.create("  Family care  ")
            advanceUntilIdle()
            val ready = model.state.value as CircleUiState.Ready
            assertEquals("Family care", ready.circles.single().name)
            assertEquals(ready.circles.single().id, ready.selectedId)
            assertEquals(1, repository.createRequestIds.distinct().size)

            model.rename(ready.circles.single().id, "Trusted people")
            advanceUntilIdle()
            assertEquals("Trusted people", (model.state.value as CircleUiState.Ready).circles.single().name)

            model.delete(ready.circles.single().id)
            advanceUntilIdle()
            assertEquals(CircleUiState.Empty, model.state.value)
            model.clear()
            assertEquals(CircleUiState.SignedOut, model.state.value)
        }

    @Test
    fun validationOfflineOwnerAndStaleMembershipStatesAreTruthful() =
        runTest(mainDispatcherRule.dispatcher) {
            val repository = FakeCircleRepository()
            val model = CircleViewModel(repository)
            model.create("   ")
            assertTrue((model.state.value as CircleUiState.Invalid).message.contains("1 to 80"))

            repository.listResult = CircleResult.Offline
            model.refresh()
            advanceUntilIdle()
            assertEquals(CircleUiState.Offline, model.state.value)

            val circleId = UUID.randomUUID()
            repository.leaveResult = CircleResult.OwnerCannotLeave
            model.leave(circleId)
            advanceUntilIdle()
            assertTrue((model.state.value as CircleUiState.Invalid).message.contains("owner"))

            repository.deleteResult = CircleResult.NotFound
            model.delete(circleId)
            advanceUntilIdle()
            assertTrue((model.state.value as CircleUiState.Invalid).message.contains("no longer available"))
        }

    @Test
    fun invitationReviewAcceptanceAndMembershipManagementRemainSeparateFromSharing() =
        runTest(mainDispatcherRule.dispatcher) {
            val repository = FakeCircleRepository()
            val model = CircleViewModel(repository)
            model.create("Trusted adults")
            advanceUntilIdle()
            val circle = (model.state.value as CircleUiState.Ready).circles.single()
            model.manage(circle)
            advanceUntilIdle()
            assertTrue(model.membershipState.value is MembershipUiState.Ready)

            model.invite(circle, "adult@example.invalid")
            advanceUntilIdle()
            val invited = model.membershipState.value as MembershipUiState.Ready
            assertEquals("local-secret-value-that-is-long-enough-1234", invited.invitationSecret)

            model.reviewInvitation("local-secret-value-that-is-long-enough-1234")
            advanceUntilIdle()
            assertEquals("Trusted adults", (model.membershipState.value as MembershipUiState.Ready).review?.circleName)
            model.acceptReviewedInvitation()
            advanceUntilIdle()
            assertTrue(repository.accepted)
            assertTrue(model.state.value is CircleUiState.Ready)
        }

    private class FakeCircleRepository : CircleRepository {
        private val circles = mutableListOf<CircleSummary>()
        val createRequestIds = mutableListOf<UUID>()
        var listResult: CircleResult<List<CircleSummary>>? = null
        var leaveResult: CircleResult<Unit> = CircleResult.Success(Unit)
        var deleteResult: CircleResult<Unit> = CircleResult.Success(Unit)
        var accepted = false

        override suspend fun list(): CircleResult<List<CircleSummary>> =
            listResult ?: CircleResult.Success(circles.toList())

        override suspend fun create(name: String, requestId: UUID): CircleResult<CircleSummary> {
            createRequestIds += requestId
            val circle = CircleSummary(UUID.randomUUID(), name, CircleRole.OWNER)
            circles += circle
            return CircleResult.Success(circle)
        }

        override suspend fun rename(circleId: UUID, name: String): CircleResult<CircleSummary> {
            val index = circles.indexOfFirst { it.id == circleId }
            val renamed = circles[index].copy(name = name)
            circles[index] = renamed
            return CircleResult.Success(renamed)
        }

        override suspend fun leave(circleId: UUID): CircleResult<Unit> = leaveResult

        override suspend fun delete(circleId: UUID): CircleResult<Unit> {
            if (deleteResult is CircleResult.Success) circles.removeAll { it.id == circleId }
            return deleteResult
        }

        override suspend fun listMembers(circleId: UUID): CircleResult<List<CircleMember>> =
            CircleResult.Success(emptyList())

        override suspend fun listInvitations(circleId: UUID): CircleResult<List<CircleInvitation>> =
            CircleResult.Success(emptyList())

        override suspend fun invite(
            circleId: UUID,
            email: String,
            requestId: UUID,
        ): CircleResult<InvitationCreated> = CircleResult.Success(
            InvitationCreated(
                CircleInvitation(UUID.randomUUID(), email, "PENDING", "2030-01-01T00:00:00Z"),
                "local-secret-value-that-is-long-enough-1234",
            ),
        )

        override suspend fun reviewInvitation(secret: String): CircleResult<InvitationReview> =
            CircleResult.Success(InvitationReview(circles.single().id, circles.single().name, "Owner", "2030-01-01T00:00:00Z"))

        override suspend fun acceptInvitation(secret: String, requestId: UUID): CircleResult<CircleMember> {
            accepted = true
            return CircleResult.Success(CircleMember(UUID.randomUUID(), "Adult", "adult@example.invalid", CircleRole.MEMBER))
        }

        override suspend fun declineInvitation(secret: String): CircleResult<Unit> = CircleResult.Success(Unit)

        override suspend fun cancelInvitation(circleId: UUID, invitationId: UUID): CircleResult<Unit> = CircleResult.Success(Unit)

        override suspend fun changeRole(
            circleId: UUID,
            accountId: UUID,
            role: CircleRole,
            requestId: UUID,
        ): CircleResult<CircleMember> = CircleResult.Success(CircleMember(accountId, "Adult", "adult@example.invalid", role))

        override suspend fun removeMember(circleId: UUID, accountId: UUID): CircleResult<Unit> = CircleResult.Success(Unit)

        override suspend fun transferOwnership(
            circleId: UUID,
            accountId: UUID,
            requestId: UUID,
        ): CircleResult<CircleMember> = CircleResult.Success(CircleMember(accountId, "Adult", "adult@example.invalid", CircleRole.OWNER))
    }
}
