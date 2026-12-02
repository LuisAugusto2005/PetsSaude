package app.vitalwatch.ui.patients

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.vitalwatch.container
import app.vitalwatch.data.Alert
import app.vitalwatch.data.ApiException
import app.vitalwatch.data.CareLink
import app.vitalwatch.data.Device
import app.vitalwatch.data.HistoryEvent
import app.vitalwatch.data.Patient
import app.vitalwatch.data.PatientStatus
import app.vitalwatch.data.Permissions
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PatientViewModel(app: Application, val patientId: String) : AndroidViewModel(app) {
    private val repo = app.container.repository
    private val store = app.container.store

    var patient by mutableStateOf<Patient?>(null)
        private set
    var status by mutableStateOf<PatientStatus?>(null)
        private set
    var alerts by mutableStateOf<List<Alert>>(emptyList())
        private set
    var history by mutableStateOf<List<HistoryEvent>>(emptyList())
        private set
    var careLinks by mutableStateOf<List<CareLink>>(emptyList())
        private set
    var freeDevices by mutableStateOf<List<Device>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    val me get() = store.session.value?.user
    val permissions: Permissions get() = patient?.myAccess?.permissions ?: if (me?.isAdmin == true) Permissions.ALL else Permissions()
    val isOwner get() = patient?.myAccess?.isOwner == true || me?.isAdmin == true
    val canManageFamily get() = isOwner || patient?.myAccess?.relation == "responsavel"

    init {
        viewModelScope.launch { load() }
    }

    suspend fun load() {
        try {
            val p = repo.patient(patientId)
            patient = p
            val perms = permissions
            val st = viewModelScope.async { repo.status(patientId) }
            val links = viewModelScope.async { runCatching { repo.careLinks(patientId) }.getOrDefault(emptyList()) }
            val al = viewModelScope.async { if (perms.viewHistory) runCatching { repo.alerts(patientId, 50) }.getOrDefault(emptyList()) else emptyList() }
            val hi = viewModelScope.async { if (perms.viewHistory) runCatching { repo.history(patientId) }.getOrDefault(emptyList()) else emptyList() }
            status = st.await()
            careLinks = links.await()
            alerts = al.await()
            history = hi.await()
            freeDevices = if (perms.manageDevice && status?.device == null && (me?.isNurse == true || me?.isAdmin == true)) {
                runCatching { repo.devices("available") }.getOrDefault(emptyList())
            } else emptyList()
            error = null
        } catch (e: ApiException) {
            error = e.message
        }
    }

    suspend fun pollStatus() {
        while (true) {
            delay(10_000)
            runCatching { repo.status(patientId) }.getOrNull()?.let { status = it }
        }
    }

    fun retry() {
        error = null
        viewModelScope.launch { load() }
    }

    fun acknowledge(alert: Alert) = act("Alerta marcado como atendido") { repo.acknowledge(alert.id) }

    fun invite(email: String, relation: String, onDone: () -> Unit) = act("Pessoa vinculada") {
        repo.invite(patientId, email, relation)
        onDone()
    }

    fun revoke(link: CareLink) = act(if (link.caregiver.id == me?.id) "Você deixou de acompanhar" else "Vínculo removido") {
        repo.revoke(link.id)
    }

    fun setPermission(link: CareLink, permissions: Permissions) = act(null) { repo.setPermissions(link.id, permissions) }

    fun assign(device: Device) = act("Pulseira ${device.bandNumber} colocada") { repo.assign(device.id, patientId) }

    fun release(revokeFamily: Boolean) = act("Pulseira retirada") {
        repo.release(status!!.device!!.id, revokeFamily)
    }

    fun beep() = act("Bipe enviado. A pulseira toca no próximo envio.") {
        repo.command(status!!.device!!.id, "beep", 2)
    }

    fun saveTopic(topic: String) = act("Tópico de alertas salvo") { repo.updateNtfyTopic(patientId, topic) }

    private fun act(success: String?, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
                load()
                if (success != null) message = success
            } catch (e: ApiException) {
                message = e.message
            } finally {
                busy = false
            }
        }
    }
}
