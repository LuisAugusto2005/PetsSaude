package app.vitalwatch

import app.vitalwatch.data.Alert
import app.vitalwatch.data.AuthResponse
import app.vitalwatch.data.CareLink
import app.vitalwatch.data.Device
import app.vitalwatch.data.HistoryEvent
import app.vitalwatch.data.Items
import app.vitalwatch.data.Page
import app.vitalwatch.data.Patient
import app.vitalwatch.data.PatientStatus
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Respostas reais do server novo, capturadas em tests/resources/fixtures. */
class ContractTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    private fun <T> load(name: String, s: KSerializer<T>): T {
        val text = javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()
        return json.decodeFromString(s, text)
    }

    @Test
    fun `login e cadastro pendente`() {
        val login = load("login.json", AuthResponse.serializer())
        assertTrue(login.user.isNurse)
        assertNotNull(login.accessToken)
        val pending = load("register-pending.json", AuthResponse.serializer())
        assertNull(pending.accessToken)
        assertEquals("pending", pending.user.status)
    }

    @Test
    fun `pacientes e permissoes`() {
        val list = load("patients.json", Page.serializer(Patient.serializer()))
        val p = list.items.single()
        assertTrue(p.myAccess.isOwner)
        assertTrue(p.permissions(null).acknowledgeAlerts)
        assertNotNull(p.ntfyTopic)
        val one = load("patient.json", Patient.serializer())
        assertEquals(p.id, one.id)
    }

    @Test
    fun `status ao vivo`() {
        val st = load("status.json", PatientStatus.serializer())
        val d = st.device!!
        assertEquals(12, d.bandNumber)
        assertNotNull(d.lastSample)
        assertTrue(st.activeAlerts.isNotEmpty())
    }

    @Test
    fun `alertas, vinculos, historico e pulseiras`() {
        val alerts = load("alerts.json", Page.serializer(Alert.serializer())).items
        assertTrue(alerts.any { it.alertKey == "panic" && it.isLatched })
        assertEquals("acknowledged", load("acknowledge.json", Alert.serializer()).status)
        val links = load("carelinks.json", Items.serializer(CareLink.serializer())).items
        assertTrue(links.any { it.isOwner })
        val history = load("history.json", Page.serializer(HistoryEvent.serializer())).items
        assertTrue(history.any { it.type == "device_assigned" })
        val devices = load("devices.json", Items.serializer(Device.serializer())).items
        assertTrue(devices.any { it.currentPatient != null })
    }
}
