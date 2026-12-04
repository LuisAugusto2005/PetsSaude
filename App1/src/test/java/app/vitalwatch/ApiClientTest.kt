package app.vitalwatch

import app.vitalwatch.data.ApiClient
import app.vitalwatch.data.ApiException
import app.vitalwatch.data.TokenPair
import app.vitalwatch.data.TokenSource
import app.vitalwatch.data.User
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ApiClientTest {
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private class FakeTokens(val url: String) : TokenSource {
        @Volatile var access: String? = "old-access"
        @Volatile var refresh: String? = "old-refresh"
        var expired = false
        override fun baseUrl() = url
        override fun accessToken() = access
        override fun refreshToken() = refresh
        override suspend fun onTokensRefreshed(tokens: TokenPair) {
            access = tokens.accessToken
            refresh = tokens.refreshToken
        }
        override suspend fun onSessionExpired() {
            expired = true
        }
    }

    private val me = """{"id":"u1","email":"a@b.com","name":"Ana","roles":["responsavel"],"extra":1}"""

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    @Test
    fun `erro do servidor vira ApiException com codigo e mensagem`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"code":"ACCOUNT_PENDING","message":"Aguardando"}}"""))
        val api = ApiClient(FakeTokens(server.url("/").toString()), json)
        try {
            api.get("/api/users/me", User.serializer())
            fail("deveria falhar")
        } catch (e: ApiException) {
            assertEquals(403, e.status)
            assertEquals("ACCOUNT_PENDING", e.code)
            assertEquals("Aguardando", e.message)
        }
    }

    @Test
    fun `varias chamadas com token vencido renovam uma vez so`() = runBlocking {
        val refreshes = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/api/auth/refresh") {
                    refreshes.incrementAndGet()
                    Thread.sleep(100)
                    return MockResponse().setBody("""{"accessToken":"new-access","refreshToken":"new-refresh","expiresIn":900}""")
                }
                return if (request.getHeader("Authorization") == "Bearer new-access") MockResponse().setBody(me)
                else MockResponse().setResponseCode(401).setBody("""{"error":{"code":"UNAUTHORIZED","message":"Token expirado"}}""")
            }
        }
        val tokens = FakeTokens(server.url("/").toString())
        val api = ApiClient(tokens, json)
        val users = (1..5).map { async { api.get("/api/users/me", User.serializer()) } }.awaitAll()
        assertEquals(5, users.size)
        assertEquals(1, refreshes.get())
        assertEquals("new-refresh", tokens.refresh)
        assertFalse(tokens.expired)
    }

    @Test
    fun `refresh recusado encerra a sessao`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setResponseCode(401).setBody("""{"error":{"code":"UNAUTHORIZED","message":"x"}}""")
        }
        val tokens = FakeTokens(server.url("/").toString())
        try {
            ApiClient(tokens, json).get("/api/users/me", User.serializer())
            fail("deveria falhar")
        } catch (e: ApiException) {
            assertEquals("SESSION_EXPIRED", e.code)
        }
        assertTrue(tokens.expired)
    }

    @Test
    fun `sem rede vira erro amigavel`() = runBlocking {
        val tokens = FakeTokens("http://127.0.0.1:1")
        try {
            ApiClient(tokens, json).get("/health", User.serializer())
            fail("deveria falhar")
        } catch (e: ApiException) {
            assertTrue(e.isNetwork)
        }
    }

    @Test
    fun `tempo relativo`() {
        val now = Instant.parse("2026-12-02T15:00:00Z")
        assertEquals("agora", app.vitalwatch.ui.Time.ago("2026-12-02T14:59:40Z", now))
        assertEquals("há 5 min", app.vitalwatch.ui.Time.ago("2026-12-02T14:55:00Z", now))
        assertEquals("há 3 h", app.vitalwatch.ui.Time.ago("2026-12-02T12:00:00Z", now))
        assertEquals("—", app.vitalwatch.ui.Time.ago(null, now))
    }
}
