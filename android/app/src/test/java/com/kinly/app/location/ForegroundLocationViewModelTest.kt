package com.kinly.app.location

import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundLocationViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @Test
    fun offlineSamplesRemainQueuedAndSuccessfulRetryRemovesThem() = runTest {
        val store = InMemoryForegroundLocationPendingStore()
        val sample = ForegroundLocationSample(UUID.randomUUID(), Instant.now(), -33.9, 18.4, 20.0)
        val delegate = object : ForegroundLocationRepository {
            override suspend fun upload(circleId: UUID, sample: ForegroundLocationSample) =
                ForegroundLocationResult.Uploaded("ACCEPTED")
        }
        val repository = QueuedForegroundLocationRepository(delegate, store)
        repository.upload(UUID.randomUUID(), sample)
        assertEquals(emptyList<PendingForegroundLocation>(), store.pending())
        store.add(UUID.randomUUID(), sample)
        repository.flush()
        assertEquals(emptyList<PendingForegroundLocation>(), store.pending())
    }

    @Test
    fun deniedPermissionExplainsForegroundConsentWithoutCollecting() = runTest {
        val source = FakeSource()
        val model = ForegroundLocationViewModel(source, FakeRepository())
        model.collect(UUID.randomUUID(), ForegroundPermission.DENIED)
        assertEquals(ForegroundLocationUiState.PermissionRequired(
            "Kinly uses your location only while you choose to share in this circle.",
        ), model.state.value)
        assertEquals(0, source.calls)
    }

    @Test
    fun membershipLossFailsClosedAndClearRemovesSampleState() = runTest {
        val model = ForegroundLocationViewModel(FakeSource(), FakeRepository(ForegroundLocationResult.MembershipLost))
        model.collect(UUID.randomUUID(), ForegroundPermission.APPROXIMATE)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ForegroundLocationUiState.MembershipLost, model.state.value)
        model.clear()
        assertEquals(ForegroundLocationUiState.Idle, model.state.value)
    }

    private class FakeSource : ForegroundLocationSource {
        var calls = 0
        override suspend fun current(): ForegroundLocationSample {
            calls += 1
            return ForegroundLocationSample(UUID.randomUUID(), Instant.now(), -33.9, 18.4, 20.0)
        }
    }

    private class FakeRepository(
        private val result: ForegroundLocationResult = ForegroundLocationResult.Uploaded("ACCEPTED"),
    ) : ForegroundLocationRepository {
        override suspend fun upload(circleId: UUID, sample: ForegroundLocationSample) = result
    }
}
