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
    private val apiBase = circlesUrl.removeSuffix("/circles")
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

    override suspend fun listMembers(circleId: UUID): CircleResult<List<CircleMember>> =
        request("GET", path = "/$circleId/members") { body ->
            val array = JSONArray(body)
            require(array.length() <= 50)
            List(array.length()) { member(array.getJSONObject(it)) }
        }

    override suspend fun listInvitations(circleId: UUID): CircleResult<List<CircleInvitation>> =
        request("GET", path = "/$circleId/invitations") { body ->
            val array = JSONArray(body)
            require(array.length() <= 50)
            List(array.length()) { invitation(array.getJSONObject(it)) }
        }

    override suspend fun invite(
        circleId: UUID,
        email: String,
        requestId: UUID,
    ): CircleResult<InvitationCreated> = request(
        "POST",
        JSONObject().put("requestId", requestId).put("intendedEmail", email).toString(),
        "/$circleId/invitations",
    ) { body ->
        val json = JSONObject(body)
        InvitationCreated(invitation(json), json.optString("secret").takeIf(String::isNotBlank))
    }

    override suspend fun reviewInvitation(secret: String): CircleResult<InvitationReview> =
        requestApi("POST", JSONObject().put("secret", secret).toString(), "/invitations/review") {
            val json = JSONObject(it)
            InvitationReview(
                UUID.fromString(json.getString("circleId")),
                json.getString("circleName"),
                json.optString("inviterDisplayName").takeIf(String::isNotBlank),
                json.getString("expiresAt"),
            )
        }

    override suspend fun acceptInvitation(
        secret: String,
        requestId: UUID,
    ): CircleResult<CircleMember> = requestApi(
        "POST",
        JSONObject().put("requestId", requestId).put("secret", secret).toString(),
        "/invitations/accept",
    ) { member(JSONObject(it)) }

    override suspend fun declineInvitation(secret: String): CircleResult<Unit> =
        requestApi("POST", JSONObject().put("secret", secret).toString(), "/invitations/decline") { Unit }

    override suspend fun cancelInvitation(circleId: UUID, invitationId: UUID): CircleResult<Unit> =
        request("DELETE", path = "/$circleId/invitations/$invitationId") { Unit }

    override suspend fun changeRole(
        circleId: UUID,
        accountId: UUID,
        role: CircleRole,
        requestId: UUID,
    ): CircleResult<CircleMember> = request(
        "PATCH",
        JSONObject().put("requestId", requestId).put("role", role.name).toString(),
        "/$circleId/members/$accountId",
    ) { member(JSONObject(it)) }

    override suspend fun removeMember(circleId: UUID, accountId: UUID): CircleResult<Unit> =
        request("DELETE", path = "/$circleId/members/$accountId") { Unit }

    override suspend fun transferOwnership(
        circleId: UUID,
        accountId: UUID,
        requestId: UUID,
    ): CircleResult<CircleMember> = request(
        "POST",
        JSONObject().put("requestId", requestId).put("newOwnerAccountId", accountId).toString(),
        "/$circleId/ownership",
    ) { member(JSONObject(it)) }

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
                404 -> if (errorCode(connection) == "INVITATION_UNAVAILABLE") {
                    CircleResult.InvitationUnavailable
                } else {
                    CircleResult.NotFound
                }
                409 -> if (errorCode(connection) == "CIRCLE_MEMBER_LIMIT_REACHED") {
                    CircleResult.MembershipLimitReached
                } else {
                    CircleResult.Invalid
                }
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

    private suspend fun <T> requestApi(
        method: String,
        body: String? = null,
        path: String,
        parse: (String) -> T,
    ): CircleResult<T> = requestUrl(method, body, apiBase + path, parse)

    private suspend fun <T> requestUrl(
        method: String,
        body: String?,
        url: String,
        parse: (String) -> T,
    ): CircleResult<T> = withContext(Dispatchers.IO) {
        val token = tokens.accessToken() ?: return@withContext CircleResult.SignedOut
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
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
                200, 201 -> CircleResult.Success(parse(connection.inputStream.bufferedReader().use { it.readText() }))
                204 -> CircleResult.Success(parse(""))
                400 -> CircleResult.Invalid
                401 -> CircleResult.SessionEnded
                404 -> CircleResult.InvitationUnavailable
                409 -> CircleResult.MembershipLimitReached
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

    private fun member(json: JSONObject): CircleMember = CircleMember(
        accountId = UUID.fromString(json.getString("accountId")),
        displayName = json.optString("displayName").takeIf(String::isNotBlank),
        verifiedEmail = json.getString("verifiedEmail"),
        role = CircleRole.valueOf(json.getString("role")),
    )

    private fun invitation(json: JSONObject): CircleInvitation = CircleInvitation(
        id = UUID.fromString(json.getString("id")),
        intendedEmail = json.getString("intendedEmail"),
        state = json.getString("state"),
        expiresAt = json.getString("expiresAt"),
    )
}
