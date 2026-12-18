package com.kinly.app.location

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

interface ForegroundLocationPendingStore {
    fun add(circleId: UUID, sample: ForegroundLocationSample)
    fun remove(sampleId: UUID)
    fun pending(): List<PendingForegroundLocation>
    fun clear()
}

data class PendingForegroundLocation(val circleId: UUID, val sample: ForegroundLocationSample)

class InMemoryForegroundLocationPendingStore : ForegroundLocationPendingStore {
    private val values = linkedMapOf<UUID, PendingForegroundLocation>()
    override fun add(circleId: UUID, sample: ForegroundLocationSample) { values.putIfAbsent(sample.sampleId, PendingForegroundLocation(circleId, sample)) }
    override fun remove(sampleId: UUID) { values.remove(sampleId) }
    override fun pending(): List<PendingForegroundLocation> = values.values.toList()
    override fun clear() { values.clear() }
}

class SharedPreferencesForegroundLocationPendingStore(context: Context) : ForegroundLocationPendingStore {
    private val preferences = context.getSharedPreferences("kinly_location_queue", Context.MODE_PRIVATE)
    private val key = "pending_v1"

    override fun add(circleId: UUID, sample: ForegroundLocationSample) {
        val values = pending().toMutableList()
        if (values.any { it.sample.sampleId == sample.sampleId }) return
        values += PendingForegroundLocation(circleId, sample)
        save(values)
    }
    override fun remove(sampleId: UUID) = save(pending().filterNot { it.sample.sampleId == sampleId })
    override fun pending(): List<PendingForegroundLocation> = runCatching {
        val json = JSONArray(preferences.getString(key, "[]"))
        (0 until json.length()).map { index ->
            val item = json.getJSONObject(index)
            PendingForegroundLocation(UUID.fromString(item.getString("circleId")), ForegroundLocationSample(
                UUID.fromString(item.getString("sampleId")), Instant.parse(item.getString("capturedAt")),
                item.getDouble("latitude"), item.getDouble("longitude"), item.getDouble("accuracyMeters"),
            ))
        }
    }.getOrDefault(emptyList())
    override fun clear() { preferences.edit().remove(key).apply() }

    private fun save(values: List<PendingForegroundLocation>) {
        val json = JSONArray()
        values.forEach { value -> json.put(JSONObject().apply {
            put("circleId", value.circleId).put("sampleId", value.sample.sampleId)
                .put("capturedAt", value.sample.capturedAt.toString()).put("latitude", value.sample.latitude)
                .put("longitude", value.sample.longitude).put("accuracyMeters", value.sample.accuracyMeters)
        }) }
        preferences.edit().putString(key, json.toString()).apply()
    }
}

class QueuedForegroundLocationRepository(
    private val delegate: ForegroundLocationRepository,
    private val store: ForegroundLocationPendingStore = InMemoryForegroundLocationPendingStore(),
) : ForegroundLocationRepository {
    override suspend fun upload(circleId: UUID, sample: ForegroundLocationSample): ForegroundLocationResult {
        store.add(circleId, sample)
        val result = delegate.upload(circleId, sample)
        if (result is ForegroundLocationResult.Uploaded) store.remove(sample.sampleId)
        return result
    }

    suspend fun flush(): List<ForegroundLocationResult> = store.pending().map { pending ->
        val result = delegate.upload(pending.circleId, pending.sample)
        if (result is ForegroundLocationResult.Uploaded) store.remove(pending.sample.sampleId)
        result
    }

    fun clearOnLogoutOrRevocation() = store.clear()
}
