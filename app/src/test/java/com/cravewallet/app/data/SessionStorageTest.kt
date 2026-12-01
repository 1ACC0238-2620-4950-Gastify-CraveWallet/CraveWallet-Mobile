package com.cravewallet.app.data

import android.app.Application
import android.content.Context
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Robolectric has no Android Keystore, so the tests use a reversible cipher that is not plain text. */
object TestSessionCipher : SessionCipher {
    override fun encrypt(plain: String) = "enc:" + plain.reversed()
    override fun decrypt(stored: String) = if (stored.startsWith("enc:")) stored.removePrefix("enc:").reversed() else null
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SessionStorageTest {
    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private val prefs get() = context.getSharedPreferences("backend_session", 0)
    private val auth = """{"accessToken":"access-1","refreshToken":"refresh-1","user":{"id":"u1","email":"demo@example.com","referenceCurrency":"PEN"}}"""

    @Before fun setup() {
        context = RuntimeEnvironment.getApplication()
        prefs.edit().clear().commit()
        server = MockWebServer().apply { start() }
    }

    @After fun close() = server.shutdown()

    private fun api() = BackendApi(context, TestSessionCipher).also { it.configure(server.url("/").toString()) }

    @Test fun signingInStoresNoReadableToken() = runBlocking {
        server.enqueue(MockResponse().setBody(auth))
        val api = api()
        api.authenticate("demo@example.com", "Example123", register = false)

        assertTrue(api.hasSession)
        assertEquals("demo@example.com", api.email)
        val stored = prefs.all.values.joinToString(" ")
        assertFalse(stored.contains("access-1"))
        assertFalse(stored.contains("refresh-1"))
        assertFalse(stored.contains("demo@example.com"))
    }

    @Test fun aPlainSessionFromAnEarlierBuildIsEncryptedOnStart() {
        prefs.edit().putString("access", "old-access").putString("refresh", "old-refresh")
            .putString("email", "demo@example.com").commit()

        val api = BackendApi(context, TestSessionCipher)

        assertTrue(api.hasSession)
        assertEquals("demo@example.com", api.email)
        listOf("access", "refresh", "email").forEach { assertFalse(it, prefs.contains(it)) }
        assertFalse(prefs.all.values.joinToString(" ").contains("old-access"))
    }

    @Test fun signingOutDeletesTheSessionEvenIfTheServerFails() = runBlocking {
        server.enqueue(MockResponse().setBody(auth))
        server.enqueue(MockResponse().setResponseCode(500).setBody("{}"))
        val api = api()
        api.authenticate("demo@example.com", "Example123", register = false)

        runCatching { api.logout() }

        assertFalse(api.hasSession)
        listOf("access_enc", "refresh_enc", "email_enc").forEach { assertFalse(it, prefs.contains(it)) }
        assertFalse(BackendApi(context, TestSessionCipher).hasSession)
    }

    @Test fun aValueThatNoLongerDecryptsEndsTheSession() = runBlocking {
        prefs.edit().putString("access_enc", "unreadable").putString("refresh_enc", "unreadable").commit()
        val api = api()

        val error = runCatching { api.request("GET", "/api/v1/users/me") }.exceptionOrNull() as ApiException
        assertEquals(401, error.status)
        assertFalse(api.hasSession)
        assertNull(prefs.getString("refresh_enc", null))
        assertEquals(0, server.requestCount)
    }
}
