package app.vitalwatch.data

import java.net.URLEncoder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

sealed interface RegisterResult {
    data object LoggedIn : RegisterResult
    data class Pending(val email: String) : RegisterResult
}

class PendingAccountException(val email: String) : Exception("Conta aguardando aprovação")

class Repository(private val api: ApiClient, private val store: SessionStore) {

    // ---------- conta ----------

    suspend fun login(email: String, password: String) {
        try {
            val r = api.post("/api/auth/login", LoginBody(email.trim(), password), LoginBody.serializer(), AuthResponse.serializer(), auth = false)
            store.saveSession(Session(r.accessToken!!, r.refreshToken!!, r.user))
        } catch (e: ApiException) {
            if (e.code == "ACCOUNT_PENDING") throw PendingAccountException(email.trim())
            throw e
        }
    }

    suspend fun register(name: String, email: String, password: String, phone: String?, role: String): RegisterResult {
        val body = RegisterBody(email.trim(), password, name.trim(), phone?.takeIf { it.isNotBlank() }, listOf(role))
        val r = api.post("/api/auth/register", body, RegisterBody.serializer(), AuthResponse.serializer(), auth = false)
        if (r.accessToken == null || r.refreshToken == null) return RegisterResult.Pending(r.user.email)
        store.saveSession(Session(r.accessToken, r.refreshToken, r.user))
        return RegisterResult.LoggedIn
    }

    suspend fun logout() {
        val refresh = store.session.value?.refreshToken
        if (refresh != null) runCatching { api.send("POST", "/api/auth/logout", LogoutBody(refresh), LogoutBody.serializer()) }
        store.clearSession()
    }

    suspend fun refreshMe(): User {
        val me = api.get("/api/users/me", User.serializer())
        store.updateUser(me)
        return me
    }

    suspend fun updateMe(name: String, phone: String?): User {
        val me = api.patch("/api/users/me", MeBody(name.trim(), phone?.takeIf { it.isNotBlank() }), MeBody.serializer(), User.serializer())
        store.updateUser(me)
        return me
    }

    // ---------- pacientes ----------

    suspend fun patients(): List<Patient> =
        api.get("/api/patients?pageSize=100", Page.serializer(Patient.serializer())).items

    suspend fun patient(id: String): Patient = api.get("/api/patients/$id", Patient.serializer())

    suspend fun createPatient(name: String): Patient =
        api.post("/api/patients", NameBody(name.trim()), NameBody.serializer(), Patient.serializer())

    // Montado a mao: o Json do app omite nulos, e aqui o null e o que apaga o topico.
    suspend fun updateNtfyTopic(id: String, topic: String?): Patient {
        val value = topic?.trim()?.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull
        return api.patch("/api/patients/$id", JsonObject(mapOf("ntfyTopic" to value)), JsonObject.serializer(), Patient.serializer())
    }

    suspend fun status(id: String): PatientStatus = api.get("/api/patients/$id/status", PatientStatus.serializer())

    suspend fun alerts(patientId: String, pageSize: Int = 30): List<Alert> =
        api.get("/api/patients/$patientId/alerts?pageSize=$pageSize", Page.serializer(Alert.serializer())).items

    suspend fun history(patientId: String): List<HistoryEvent> =
        api.get("/api/patients/$patientId/history?pageSize=50", Page.serializer(HistoryEvent.serializer())).items

    suspend fun acknowledge(alertId: String): Alert =
        api.post("/api/alerts/$alertId/acknowledge", EmptyBody(), EmptyBody.serializer(), Alert.serializer())

    // ---------- cuidadores ----------

    suspend fun careLinks(patientId: String): List<CareLink> =
        api.get("/api/patients/$patientId/carelinks", Items.serializer(CareLink.serializer())).items

    suspend fun invite(patientId: String, email: String, relation: String) {
        api.post("/api/patients/$patientId/carelinks", InviteBody(email.trim(), relation), InviteBody.serializer(), JsonObject.serializer())
    }

    suspend fun setPermissions(linkId: String, permissions: Permissions) {
        api.patch("/api/carelinks/$linkId", PermissionsBody(permissions), PermissionsBody.serializer(), JsonObject.serializer())
    }

    suspend fun revoke(linkId: String) = api.send<Unit>("DELETE", "/api/carelinks/$linkId", null, null)

    // ---------- pulseiras ----------

    suspend fun devices(status: String? = null): List<Device> {
        val q = status?.let { "?status=${URLEncoder.encode(it, "UTF-8")}" } ?: ""
        return api.get("/api/devices$q", Items.serializer(Device.serializer())).items
    }

    suspend fun assign(deviceId: String, patientId: String) {
        api.post("/api/devices/$deviceId/assign", AssignBody(patientId), AssignBody.serializer(), JsonObject.serializer())
    }

    suspend fun release(deviceId: String, revokeFamily: Boolean) {
        api.post("/api/devices/$deviceId/release", ReleaseBody(revokeFamily), ReleaseBody.serializer(), JsonObject.serializer())
    }

    suspend fun command(deviceId: String, cmd: String, arg: Int? = null) {
        api.post("/api/devices/$deviceId/commands", CommandBody(cmd, arg), CommandBody.serializer(), JsonObject.serializer())
    }

    // ---------- notificacoes ----------

    /** Topicos ntfy dos pacientes em que a pessoa recebe alertas. */
    suspend fun syncAlertTopics(patients: List<Patient>, user: User?): List<String> {
        val topics = patients
            .filter { it.isActive && it.permissions(user).receiveAlerts }
            .mapNotNull { it.ntfyTopic?.takeIf(String::isNotBlank) }
            .distinct()
        store.saveAlertTopics(topics)
        return topics
    }

    @Serializable private data class LoginBody(val email: String, val password: String)
    @Serializable private data class RegisterBody(val email: String, val password: String, val name: String, val phone: String?, val roles: List<String>)
    @Serializable private data class LogoutBody(val refreshToken: String)
    @Serializable private data class MeBody(val name: String, val phone: String?)
    @Serializable private data class NameBody(val name: String)
    @Serializable private class EmptyBody
    @Serializable private data class InviteBody(val caregiverEmail: String, val relation: String)
    @Serializable private data class PermissionsBody(val permissions: Permissions)
    @Serializable private data class AssignBody(val patientId: String)
    @Serializable private data class ReleaseBody(val revokeResponsaveis: Boolean)
    @Serializable private data class CommandBody(val cmd: String, val arg: Int?)
}
