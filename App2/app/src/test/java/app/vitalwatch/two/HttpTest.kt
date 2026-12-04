package app.vitalwatch.two

import app.vitalwatch.two.core.net.ApiError
import app.vitalwatch.two.core.net.Http
import app.vitalwatch.two.core.session.Session
import app.vitalwatch.two.core.session.TokenKeeper
import app.vitalwatch.two.domain.Live
import app.vitalwatch.two.domain.Me
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class HttpTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private lateinit var server: MockWebServer
    private lateinit var keeper: FakeKeeper

    class FakeKeeper(override val serverUrl: String) : TokenKeeper {
        override var current: Session? = Session("old", "r1", Me("u1", "a@b.c", "Ana"))
        var signedOut = false
        override suspend fun saveTokens(access: String, refresh: String) {
            current = current!!.copy(accessToken = access, refreshToken = refresh)
        }
        override suspend fun signOut() {
            signedOut = true
            current = null
        }
    }

    @Before fun up() {
        server = MockWebServer().apply { start() }
        keeper = FakeKeeper(server.url("/").toString())
    }

    @After fun down() = server.shutdown()

    @Test fun `varias chamadas com 401 renovam o token uma vez so`() = runBlocking {
        val refreshes = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/auth/refresh" -> {
                    refreshes.incrementAndGet()
                    Thread.sleep(150)
                    MockResponse().setBody("""{"accessToken":"new","refreshToken":"r2"}""")
                }
                request.getHeader("Authorization") == "Bearer new" -> MockResponse().setBody("{}")
                else -> MockResponse().setResponseCode(401).setBody("""{"error":{"code":"TOKEN_EXPIRED","message":"x"}}""")
            }
        }
        val http = Http(keeper, json)
        (1..5).map { async { http.get("/api/users/me", JsonObject.serializer()) } }.awaitAll()
        assertEquals(1, refreshes.get())
        assertEquals("new", keeper.current?.accessToken)
        assertEquals("r2", keeper.current?.refreshToken)
    }

    @Test fun `refresh recusado encerra a sessao`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setResponseCode(401).setBody("{}")
        }
        try {
            Http(keeper, json).get("/api/patients", JsonObject.serializer())
            fail("devia falhar")
        } catch (e: ApiError) {
            assertEquals("SESSION_ENDED", e.code)
        }
        assertTrue(keeper.signedOut)
        assertNull(keeper.current)
    }

    @Test fun `envelope de erro vira mensagem e detalhe de campo vira frase`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":{"code":"CONFLICT","message":"Ja existe uma conta com este e-mail"}}"""))
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"code":"BAD_REQUEST","message":"Dados invalidos","details":[{"field":"phone","message":"Telefone invalido"}]}}"""))
        val http = Http(keeper, json)
        val a = runCatching { http.get("/x", JsonObject.serializer()) }.exceptionOrNull() as ApiError
        assertEquals(409, a.status)
        assertEquals("Ja existe uma conta com este e-mail", a.message)
        val b = runCatching { http.get("/y", JsonObject.serializer()) }.exceptionOrNull() as ApiError
        assertTrue(b.message.startsWith("Telefone inválido"))
    }

    @Test fun `servidor fora do ar vira erro de conexao`() = runBlocking {
        server.shutdown()
        val e = runCatching { Http(keeper, json).get("/x", JsonObject.serializer()) }.exceptionOrNull() as ApiError
        assertEquals(0, e.status)
    }

    @Test fun `status ao vivo do server e lido inteiro`() = runBlocking {
        server.enqueue(MockResponse().setBody(LIVE))
        val live = Http(keeper, json).get("/api/patients/p1/status", Live.serializer())
        assertEquals("Maria", live.patient.name)
        assertEquals(1, live.device?.bandNumber)
        assertEquals("standing", live.device?.lastSample?.posture)
        assertEquals("fall", live.activeAlerts.single().alertKey)
        assertTrue(live.activeAlerts.single().isCritical)
    }

    companion object {
        val LIVE = """
            {"patient":{"id":"p1","name":"Maria","isActive":true,"ntfyTopic":null,"createdBy":"u1","createdAt":"2026-12-01T10:00:00.000Z"},
             "device":{"id":"d1","bandNumber":1,"firmware":"1.2.0","batteryPct":87,"rssi":-58,"lastSeenAt":"2026-12-04T12:00:00.000Z",
                       "online":true,"assignedAt":"2026-12-02T10:00:00.000Z",
                       "lastSample":{"at":"2026-12-04T12:00:00.000Z","posture":"standing","movement":"walking","fallDetected":true,"panicActive":false,"alertWorst":"critical"}},
             "activeAlerts":[{"id":"a1","patientId":"p1","deviceId":"d1","alertKey":"fall","level":"critical","detail":null,
                              "firstSeenAt":"2026-12-04T11:59:00.000Z","lastSeenAt":"2026-12-04T12:00:00.000Z","status":"active","isLatched":true}]}
        """.trimIndent()
    }
}
