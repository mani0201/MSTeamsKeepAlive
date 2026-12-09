package com.teamskeepalive

import android.content.Context
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Microsoft Graph access with the OAuth 2.0 device-code flow (FR-3, FR-4, FR-6).
 * No redirect URI or MSAL is needed; the Entra app registration only has to allow public client flows.
 */
class GraphClient(context: Context) {
    private val appCtx = context.applicationContext
    private val prefs = Prefs(context)
    private val state = prefs.state

    data class DeviceCode(
        val deviceCode: String,
        val userCode: String,
        val verificationUri: String,
        val expiresIn: Int,
        val interval: Int,
    )

    class GraphException(message: String) : Exception(message)

    private val authority get() = "https://login.microsoftonline.com/${Http.enc(prefs.tenant)}/oauth2/v2.0"

    val isSignedIn: Boolean get() = !state.refreshToken.isNullOrEmpty() && prefs.clientId.isNotEmpty()

    // ---- Sign-in -----------------------------------------------------------------------------

    fun startDeviceCode(): DeviceCode {
        if (prefs.clientId.isEmpty()) throw GraphException("Enter the Azure app client ID first")
        val r = Http.call(
            "$authority/devicecode", "POST",
            body = Http.form("client_id" to prefs.clientId, "scope" to SCOPES),
            contentType = Http.FORM
        )
        val j = parse(r.body)
        if (!r.ok) throw GraphException(j.optString("error_description", "Sign-in failed (HTTP ${r.code})").firstLine())
        return DeviceCode(
            deviceCode = j.getString("device_code"),
            userCode = j.getString("user_code"),
            verificationUri = j.optString("verification_uri", "https://microsoft.com/devicelogin"),
            expiresIn = j.optInt("expires_in", 900),
            interval = j.optInt("interval", 5),
        )
    }

    /** Blocks until the user finishes sign-in in the browser, the code expires, or [cancelled] is set. */
    fun pollForToken(dc: DeviceCode, cancelled: AtomicBoolean) {
        var interval = dc.interval.coerceAtLeast(2)
        val deadline = System.currentTimeMillis() + dc.expiresIn * 1000L
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(interval * 1000L)
            if (cancelled.get()) throw GraphException("Sign-in cancelled")
            val r = Http.call(
                "$authority/token", "POST",
                body = Http.form(
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                    "client_id" to prefs.clientId,
                    "device_code" to dc.deviceCode,
                ),
                contentType = Http.FORM
            )
            val j = parse(r.body)
            if (r.ok) {
                saveTokens(j)
                fetchMe()
                Metrics.event(appCtx, "Signed in as ${state.userName.orEmpty()}", "info")
                state.messageWatermark = 0 // first poll after sign-in only sets the watermark
                return
            }
            when (j.optString("error")) {
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                else -> throw GraphException(
                    j.optString("error_description", j.optString("error", "HTTP ${r.code}")).firstLine()
                )
            }
        }
        throw GraphException("The sign-in code expired. Try again.")
    }

    fun signOut() {
        runCatching { clearPresence() }
        state.clearAccount()
    }

    private fun saveTokens(j: JSONObject) {
        state.accessToken = j.getString("access_token")
        state.accessTokenExpiry = System.currentTimeMillis() + (j.optLong("expires_in", 3600) - 120) * 1000
        j.optString("refresh_token").takeIf { it.isNotEmpty() }?.let { state.refreshToken = it }
    }

    private fun token(): String {
        synchronized(LOCK) {
            val t = state.accessToken
            if (t != null && System.currentTimeMillis() < state.accessTokenExpiry) return t
            val rt = state.refreshToken ?: throw GraphException("Not signed in")
            val r = Http.call(
                "$authority/token", "POST",
                body = Http.form(
                    "grant_type" to "refresh_token",
                    "client_id" to prefs.clientId,
                    "refresh_token" to rt,
                    "scope" to SCOPES,
                ),
                contentType = Http.FORM
            )
            val j = parse(r.body)
            if (!r.ok) {
                if (j.optString("error") == "invalid_grant") state.clearAccount()
                throw GraphException("Sign in again: " + j.optString("error_description", "HTTP ${r.code}").firstLine())
            }
            saveTokens(j)
            return state.accessToken!!
        }
    }

    // ---- Graph calls -------------------------------------------------------------------------

    fun request(method: String, path: String, body: JSONObject? = null): JSONObject {
        val payload = body?.toString() ?: if (method == "POST") "{}" else null
        var r = send(method, path, payload)
        if (r.code == 401) { // token revoked or expired early: refresh once
            state.accessToken = null
            r = send(method, path, payload)
        }
        if (!r.ok) {
            val msg = runCatching { JSONObject(r.body).getJSONObject("error").optString("message") }.getOrNull()
            throw GraphException("Graph ${r.code}: ${msg ?: r.body.take(120)}".firstLine())
        }
        return if (r.body.isBlank()) JSONObject() else parse(r.body)
    }

    private fun send(method: String, path: String, payload: String?) = Http.call(
        GRAPH + path, method,
        headers = mapOf("Authorization" to "Bearer ${token()}", "Accept" to Http.JSON),
        body = payload,
        contentType = if (payload != null) Http.JSON else null
    )

    fun fetchMe(): String {
        val j = request("GET", "/me?\$select=id,displayName")
        state.userId = j.getString("id")
        state.userName = j.optString("displayName")
        return state.userName.orEmpty()
    }

    fun myId(): String = state.userId ?: run { fetchMe(); state.userId!! }

    /** Keeps an app presence session alive and applies the user's preferred status. */
    fun keepPresence(availability: String, intervalMinutes: Int) {
        val id = Http.enc(myId())
        val sessionMinutes = (2 * intervalMinutes + 1).coerceIn(5, 240)
        val preferredMinutes = (3 * intervalMinutes).coerceAtLeast(10)
        // Session presence is best effort; the preferred status is what colleagues see.
        runCatching {
            request(
                "POST", "/users/$id/presence/setPresence",
                JSONObject()
                    .put("sessionId", prefs.clientId)
                    .put("availability", "Available")
                    .put("activity", "Available")
                    .put("expirationDuration", "PT${sessionMinutes}M")
            )
        }
        request(
            "POST", "/users/$id/presence/setUserPreferredPresence",
            JSONObject()
                .put("availability", availability)
                .put("activity", ACTIVITY[availability] ?: availability)
                .put("expirationDuration", "PT${preferredMinutes}M")
        )
    }

    fun clearPresence() {
        val id = Http.enc(myId())
        runCatching { request("POST", "/users/$id/presence/clearUserPreferredPresence") }
        runCatching {
            request("POST", "/users/$id/presence/clearPresence", JSONObject().put("sessionId", prefs.clientId))
        }
    }

    private fun parse(s: String): JSONObject = runCatching { JSONObject(s) }.getOrElse { JSONObject() }

    private fun String.firstLine() = lineSequence().firstOrNull()?.trim().orEmpty()

    companion object {
        const val GRAPH = "https://graph.microsoft.com/v1.0"
        const val SCOPES = "offline_access User.Read Presence.ReadWrite Chat.Read"
        private val LOCK = Any()
        val ACTIVITY = mapOf(
            "Available" to "Available",
            "Busy" to "Busy",
            "DoNotDisturb" to "DoNotDisturb",
            "BeRightBack" to "BeRightBack",
            "Away" to "Away",
        )
    }
}
