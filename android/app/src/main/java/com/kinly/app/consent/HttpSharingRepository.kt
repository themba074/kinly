package com.kinly.app.consent

import com.kinly.app.circles.AccessTokenProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.UUID

class HttpSharingRepository(
    private val circlesUrl: String,
    private val tokens: AccessTokenProvider,
) : SharingRepository {
    override suspend fun get(circleId: UUID): SharingResult<SharingGrant> =
        request(circleId, "GET", null)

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
        val body = JSONObject()
            .put("requestId", requestId)
            .put("expectedVersion", expectedVersion)
            .put("state", state)
            .put("precision", precision?.name ?: JSONObject.NULL)
            .put("expiresAt", expiresAt?.toString() ?: JSONObject.NULL)
            .put("expiryTimezone", expiryTimezone ?: JSONObject.NULL)
            .put("confirmAudience", confirmAudience)
            .toString()
        return request(circleId, "PUT", body)
    }

    private suspend fun request(
        circleId: UUID,
        method: String,
        body: String?,
    ): SharingResult<SharingGrant> = withContext(Dispatchers.IO) {
        val token = tokens.accessToken() ?: return@withContext SharingResult.SignedOut
        val connection = try {
            URL("$circlesUrl/$circleId/sharing-grant").openConnection() as HttpURLConnection
        } catch (_: IOException) {
            return@withContext SharingResult.Offline
        }
        try {
            connection.requestMethod = method
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            connection.connectTimeout = 3_000
            connection.readTimeout = 3_000
            connection.useCaches = false
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.bufferedWriter().use { it.write(body) }
            }
            when (connection.responseCode) {
                200 -> {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    if (response.length > 64 * 1024) SharingResult.Unavailable
                    else SharingResult.Success(parse(JSONObject(response)))
                }
                400 -> SharingResult.Invalid
                401 -> SharingResult.SessionEnded
                404 -> SharingResult.NotFound
                409 -> SharingResult.VersionConflict
                429, 503 -> SharingResult.Unavailable
                else -> SharingResult.Unavailable
            }
        } catch (_: IOException) {
            SharingResult.Offline
        } catch (_: JSONException) {
            SharingResult.Unavailable
        } catch (_: IllegalArgumentException) {
            SharingResult.Unavailable
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(json: JSONObject): SharingGrant {
        require(!json.getBoolean("locationCollectionActive"))
        return SharingGrant(
            circleId = UUID.fromString(json.getString("circleId")),
            state = json.getString("state"),
            precision = json.nullableString("precision")?.let(SharingPrecision::valueOf),
            expiresAt = json.nullableString("expiresAt")?.let(Instant::parse),
            expiryTimezone = json.nullableString("expiryTimezone"),
            version = json.getLong("version"),
            authorizedAudience = audience(json.getJSONArray("authorizedAudience")),
            excludedMembers = audience(json.getJSONArray("excludedMembers")),
            locationCollectionActive = false,
        )
    }

    private fun audience(array: JSONArray): List<SharingAudienceMember> {
        require(array.length() <= 49)
        return List(array.length()) { index ->
            val item = array.getJSONObject(index)
            SharingAudienceMember(
                accountId = UUID.fromString(item.getString("accountId")),
                displayName = item.nullableString("displayName"),
                verifiedEmail = item.getString("verifiedEmail"),
                role = item.getString("role"),
            )
        }
    }

    private fun JSONObject.nullableString(name: String): String? =
        if (isNull(name)) null else getString(name).takeIf(String::isNotBlank)
}
