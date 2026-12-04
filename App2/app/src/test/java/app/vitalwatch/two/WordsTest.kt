package app.vitalwatch.two

import app.vitalwatch.two.data.Board
import app.vitalwatch.two.domain.Access
import app.vitalwatch.two.domain.Alarm
import app.vitalwatch.two.domain.Band
import app.vitalwatch.two.domain.Grants
import app.vitalwatch.two.domain.Live
import app.vitalwatch.two.domain.Mood
import app.vitalwatch.two.domain.Person
import app.vitalwatch.two.domain.Sample
import app.vitalwatch.two.domain.Words
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {
    private val now = Instant.parse("2026-12-04T12:00:00Z")
    private val maria = Person("p1", "Maria")
    private fun alarm(key: String, level: String) = Alarm("a-$key", "p1", key, level, firstSeenAt = "2026-12-04T11:58:00Z", status = "active")
    private fun band(online: Boolean) = Band("d1", 1, online = online, lastSeenAt = "2026-12-04T11:48:00Z", lastSample = Sample(posture = "sitting", movement = "rest"))

    @Test fun `queda vence tudo e vira emergencia`() {
        val r = Words.read(Live(maria, band(true), listOf(alarm("tremor", "warn"), alarm("fall", "critical"))), now)
        assertEquals(Mood.Emergency, r.mood)
        assertEquals("Queda · há 2 min", r.headline)
    }

    @Test fun `alerta de aviso fica em atencao`() {
        assertEquals(Mood.Attention, Words.read(Live(maria, band(true), listOf(alarm("tremor", "warn"))), now).mood)
    }

    @Test fun `pulseira calada diz ha quanto tempo`() {
        val r = Words.read(Live(maria, band(false)), now)
        assertEquals(Mood.Quiet, r.mood)
        assertEquals("Sem notícias há 12 min", r.headline)
    }

    @Test fun `tudo certo fala o que a pessoa esta fazendo`() {
        assertEquals("Está bem · parado", Words.read(Live(maria, band(true)), now).headline)
        assertEquals(Mood.NoBand, Words.read(Live(maria, null), now).mood)
    }

    @Test fun `so ouve canais de quem pode receber alertas`() {
        val people = listOf(
            Person("1", "A", ntfyTopic = "casa-a", myAccess = Access(permissions = Grants(receiveAlerts = true))),
            Person("2", "B", ntfyTopic = "casa-b", myAccess = Access(permissions = Grants(receiveAlerts = false))),
            Person("3", "C", ntfyTopic = " ", myAccess = Access(permissions = Grants(receiveAlerts = true))),
            Person("4", "D", ntfyTopic = "casa-a", myAccess = Access(isAdmin = true)),
        )
        assertEquals(listOf("casa-a"), Board.topicsFor(people))
    }

    @Test fun `admin sem permissoes explicitas pode tudo`() {
        assertTrue(Person("1", "A", myAccess = Access(isAdmin = true)).grants.acknowledgeAlerts)
    }
}
