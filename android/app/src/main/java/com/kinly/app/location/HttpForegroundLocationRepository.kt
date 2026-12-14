package com.kinly.app.location

import com.kinly.app.circles.AccessTokenProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.UUID

class HttpForegroundLocationRepository(
    private val circlesUrl: String,
    private val tokens: AccessTokenProvider,
) : ForegroundLocationRepository {
    override suspend fun upload(circleId: UUID, sample: ForegroundLocationSample): ForegroundLocationResult =
        withContext(Dispatchers.IO) {
            val token = tokens.accessToken() ?: return@withContext ForegroundLocationResult.PermissionDenied
            val connection = try {
                URL("$circlesUrl/$circleId/location-samples").openConnection() as HttpURLConnection
            } catch (_: IOException) {
                return@withContext ForegroundLocationResult.Offline
            }
            try {
                connection.requestMethod = "POST"
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", "application/json")
                connection.connectTimeout = 3_000
                connection.readTimeout = 3_000
                connection.useCaches = false
                connection.doOutput = true
                connection.outputStream.bufferedWriter().use { it.write(body(sample)) }
                when (connection.responseCode) {
                    201 -> ForegroundLocationResult.Uploaded(
                        JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                            .getString("outcome"),
                    )
                    401 -> ForegroundLocationResult.PermissionDenied
                    404 -> ForegroundLocationResult.MembershipLost
                    else -> ForegroundLocationResult.Unavailable
                }
            } catch (_: IOException) {
                ForegroundLocationResult.Offline
            } catch (_: Exception) {
                ForegroundLocationResult.Unavailable
            } finally {
                connection.disconnect()
            }
        }

    private fun body(sample: ForegroundLocationSample) = JSONObject()
        .put("sampleId", sample.sampleId)
        .put("capturedAt", sample.capturedAt)
        .put("latitude", sample.latitude)
        .put("longitude", sample.longitude)
        .put("accuracyMeters", sample.accuracyMeters)
        .put("source", "FOREGROUND")
        .toString()
}
