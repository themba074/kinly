package com.kinly.app.circles

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class HttpCircleRepository(
    private val circlesUrl: String,
    private val tokens: AccessTokenProvider,
) : CircleRepository {
    override suspend fun list(): CircleResult<List<CircleSummary>> = request("GET") { body ->
        val array = JSONArray(body)
        require(array.length() <= 50)
        List(array.length()) { index -> circle(array.getJSONObject(index)) }
    }

    override suspend fun create(name: String, requestId: UUID): CircleResult<CircleSummary> =
        request("POST", JSONObject().put("requestId", requestId).put("name", name).toString()) {
            circle(JSONObject(it))
        }

    override suspend fun rename(circleId: UUID, name: String): CircleResult<CircleSummary> =
        request(
            "PATCH",
            JSONObject().put("name", name).toString(),
            "/$circleId",
        ) { circle(JSONObject(it)) }

    override suspend fun leave(circleId: UUID): CircleResult<Unit> =
        request("DELETE", path = "/$circleId/members/me") { Unit }

    override suspend fun delete(circleId: UUID): CircleResult<Unit> =
        request("DELETE", path = "/$circleId") { Unit }

    private suspend fun <T> request(
        method: String,
        body: String? = null,
        path: String = "",
        parse: (String) -> T,
    ): CircleResult<T> = withContext(Dispatchers.IO) {
        val token = tokens.accessToken() ?: return@withContext CircleResult.SignedOut
        val connection = try {
            URL(circlesUrl + path).openConnection() as HttpURLConnection
        } catch (_: IOException) {
            return@withContext CircleResult.Offline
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
                200, 201 -> {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    if (response.length > 64 * 1024) CircleResult.Unavailable
                    else CircleResult.Success(parse(response))
                }
                204 -> CircleResult.Success(parse(""))
                400 -> when (errorCode(connection)) {
                    "OWNER_MUST_DELETE_OR_TRANSFER" -> CircleResult.OwnerCannotLeave
                    else -> CircleResult.Invalid
                }
                401 -> CircleResult.SessionEnded
                404 -> CircleResult.NotFound
                409 -> CircleResult.Invalid
                429, 503 -> CircleResult.Unavailable
                else -> CircleResult.Unavailable
            }
        } catch (_: IOException) {
            CircleResult.Offline
        } catch (_: JSONException) {
            CircleResult.Unavailable
        } catch (_: IllegalArgumentException) {
            CircleResult.Unavailable
        } finally {
            connection.disconnect()
        }
    }

    private fun errorCode(connection: HttpURLConnection): String = runCatching {
        val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (body.length > 8_192) "" else JSONObject(body).optString("code")
    }.getOrDefault("")

    private fun circle(json: JSONObject): CircleSummary {
        val name = json.getString("name")
        require(name.isNotBlank() && name.codePointCount(0, name.length) <= 80)
        return CircleSummary(
            id = UUID.fromString(json.getString("id")),
            name = name,
            role = CircleRole.valueOf(json.getString("role")),
        )
    }
}
