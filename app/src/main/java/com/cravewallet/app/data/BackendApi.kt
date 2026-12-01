package com.cravewallet.app.data

import android.content.Context
import androidx.core.content.edit
import com.cravewallet.app.BuildConfig
import com.cravewallet.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.util.concurrent.TimeUnit
import java.net.URL

class ApiException(val status: Int, message: String) : Exception(message)

/**
 * REST transport. Refresh is serialized because each refresh token is single-use.
 * The access token, refresh token and email are stored encrypted with [cipher]; only the API URL is plain.
 */
class BackendApi(private val context: Context, private val cipher: SessionCipher = KeystoreSessionCipher()) {
    private val prefs = context.getSharedPreferences("backend_session", Context.MODE_PRIVATE)
    private val refreshLock = Mutex()
    private val client = OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS)
        .readTimeout(170,TimeUnit.SECONDS).callTimeout(180,TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    val hasSession get() = prefs.contains(ACCESS)
    val baseUrl get() = prefs.getString("url", null) ?: BuildConfig.API_BASE_URL
    val email get() = read(EMAIL).orEmpty()

    init { migratePlainSession() }

    /** Builds before TB2 stored the session in plain text: encrypt it and delete the readable copy. */
    private fun migratePlainSession() {
        val legacy = LEGACY_KEYS.mapNotNull { (old, new) -> prefs.getString(old, null)?.let { new to it } }
        if (legacy.isEmpty()) return
        prefs.edit(commit = true) {
            legacy.forEach { (key, value) -> putString(key, cipher.encrypt(value)) }
            LEGACY_KEYS.keys.forEach(::remove)
        }
    }

    /** A value that no longer decrypts ends the session instead of sending a broken token. */
    private fun read(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return cipher.decrypt(stored) ?: run { clearSession(); null }
    }

    private fun accessToken() = read(ACCESS)

    fun configure(url: String) {
        val parsed = URL(url.trim())
        require(parsed.protocol == "https" || (BuildConfig.DEBUG && parsed.protocol == "http")) {
            context.getString(R.string.err_https_required)
        }
        require(parsed.userInfo == null && parsed.query == null && parsed.ref == null) {
            context.getString(R.string.err_url_no_credentials)
        }
        require(parsed.path.isEmpty() || parsed.path == "/") {
            context.getString(R.string.err_url_host_port_only)
        }
        prefs.edit(commit = true) { putString("url", url.trim().trimEnd('/')) }
    }

    private fun saveSession(body: JSONObject) {
        prefs.edit(commit = true) {
            putString(ACCESS, cipher.encrypt(body.getString("accessToken")))
            putString(REFRESH, cipher.encrypt(body.getString("refreshToken")))
            putString(EMAIL, cipher.encrypt(body.getJSONObject("user").getString("email")))
        }
    }

    fun clearSession() {
        prefs.edit(commit = true) { (SESSION_KEYS + LEGACY_KEYS.keys).forEach(::remove) }
    }

    suspend fun authenticate(email: String, password: String, register: Boolean): JSONObject = withContext(Dispatchers.IO) {
        val result = raw("POST", if (register) "/api/v1/auth/register" else "/api/v1/auth/login",
            JSONObject().put("email", email).put("password", password), null)
        saveSession(result)
        result.getJSONObject("user")
    }

    suspend fun request(method: String, path: String, body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
        val token = accessToken() ?: throw ApiException(401, context.getString(R.string.err_sign_in_required))
        try { raw(method, path, body, token) }
        catch (e: ApiException) {
            if (e.status != 401) throw e
            refreshLock.withLock {
                if (accessToken() == token) {
                    try {
                        val refresh = read(REFRESH) ?: throw e
                        saveSession(raw("POST", "/api/v1/auth/refresh", JSONObject().put("refreshToken", refresh), null))
                    } catch (failure: ApiException) {
                        if (failure.status == 401) clearSession()
                        throw failure
                    }
                }
            }
            try {raw(method, path, body, accessToken() ?: throw e)} catch(retry:ApiException) {if(retry.status==401) clearSession();throw retry}
        }
    }

    /** The local session is deleted even if the server cannot be reached. */
    suspend fun logout() { try { request("POST", "/api/v1/auth/logout") } finally { clearSession() } }

    private fun raw(method: String, path: String, body: JSONObject?, token: String?): JSONObject {
        val requestBody = body?.toString()?.toRequestBody("application/json; charset=utf-8".toMediaType())
            ?: if(method in setOf("POST","PUT","PATCH")) "".toRequestBody(null) else null
        val builder = Request.Builder().url(baseUrl + path).header("Accept","application/json").method(method,requestBody)
        token?.let { builder.header("Authorization","Bearer $it") }
        client.newCall(builder.build()).execute().use { response ->
            val status = response.code
            val text = response.body?.string().orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(text).optString("detail", "") }.getOrNull()
                    ?.takeUnless { it.isBlank() || it == "null" }
                val message = when (status) {
                    401 -> context.getString(R.string.err_invalid_session)
                    404 -> if (path == "/api/v1/premium/checkout") context.getString(R.string.err_premium_checkout_not_found)
                        else context.getString(R.string.err_record_not_found)
                    503 -> if (path.startsWith("/api/v1/premium/")) {
                        detail ?: context.getString(R.string.err_premium_503)
                    } else {
                        context.getString(R.string.err_fx_503)
                    }
                    else -> detail ?: context.getString(R.string.err_operation_status, status)
                }
                throw ApiException(status, message)
            }
            return when {
                text.isBlank() -> JSONObject()
                text.trimStart().startsWith("[") -> JSONObject().put("items", JSONArray(text))
                else -> JSONObject(text)
            }
        }
    }

    private companion object {
        const val ACCESS = "access_enc"
        const val REFRESH = "refresh_enc"
        const val EMAIL = "email_enc"
        val SESSION_KEYS = listOf(ACCESS, REFRESH, EMAIL)
        /** Plain keys written before TB2, mapped to their encrypted replacements. */
        val LEGACY_KEYS = mapOf("access" to ACCESS, "refresh" to REFRESH, "email" to EMAIL)
    }
}
