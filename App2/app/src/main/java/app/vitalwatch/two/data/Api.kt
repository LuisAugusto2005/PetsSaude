package app.vitalwatch.two.data

import app.vitalwatch.two.core.net.ApiError
import app.vitalwatch.two.core.net.Http
import app.vitalwatch.two.core.session.SessionVault
import app.vitalwatch.two.domain.Alarm
import app.vitalwatch.two.domain.Bond
import app.vitalwatch.two.domain.Bracelet
import app.vitalwatch.two.domain.Grants
import app.vitalwatch.two.domain.Happening
import app.vitalwatch.two.domain.Live
import app.vitalwatch.two.domain.Me
import app.vitalwatch.two.domain.Person
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class AwaitingApproval(val email: String) : Exception("Conta aguardando aprovação")

@Serializable data class ListOf<T>(val items: List<T> = emptyList(), val total: Int = 0)

/** Todas as conversas do app com o server, num lugar so. */
class Api(private val http: Http, private val vault: SessionVault) {

    // ---------- conta ----------

    suspend fun signIn(email: String, password: String) {
        val text = try {
            http.postAnon("/api/auth/login", Credentials(email.trim().lowercase(), password), Credentials.serializer())
        } catch (e: ApiError) {
            if (e.code == "ACCOUNT_PENDING") throw AwaitingApproval(email.trim())
            throw e
        }
        val r = http.json.decodeFromString(AuthOut.serializer(), text)
        vault.signIn(r.accessToken!!, r.refreshToken!!, r.user)
    }

    /** true = ja entrou; false = enfermagem aguardando aprovacao. */
    suspend fun signUp(name: String, email: String, password: String, phone: String?, role: String): Boolean {
        val body = SignUp(email.trim().lowercase(), password, name.trim(), phone?.trim()?.takeIf { it.isNotEmpty() }, listOf(role))
        val r = http.json.decodeFromString(AuthOut.serializer(), http.postAnon("/api/auth/register", body, SignUp.serializer()))
        if (r.accessToken == null || r.refreshToken == null) return false
        vault.signIn(r.accessToken, r.refreshToken, r.user)
        return true
    }

    suspend fun signOut() {
        val refresh = vault.current?.refreshToken
        if (refresh != null) runCatching { http.post("/api/auth/logout", Logout(refresh), Logout.serializer(), JsonObject.serializer()) }
        vault.signOut()
    }

    suspend fun me(): Me = http.get("/api/users/me", Me.serializer()).also { vault.saveMe(it) }

    suspend fun updateMe(name: String, phone: String?): Me {
        val phoneValue = phone?.trim()?.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull
        val body = JsonObject(mapOf("name" to JsonPrimitive(name.trim()), "phone" to phoneValue))
        return http.patch("/api/users/me", body, JsonObject.serializer(), Me.serializer()).also { vault.saveMe(it) }
    }

    suspend fun exportMine(): String = http.text("/api/users/me/export")

    // ---------- pessoas acompanhadas ----------

    suspend fun people(): List<Person> = list("/api/patients?pageSize=100", Person.serializer())

    suspend fun person(id: String): Person = http.get("/api/patients/$id", Person.serializer())

    suspend fun addPerson(name: String): Person =
        http.post("/api/patients", Named(name.trim()), Named.serializer(), Person.serializer())

    // null apaga o topico; por isso o corpo e montado a mao.
    suspend fun setTopic(id: String, topic: String?): Person {
        val v = topic?.trim()?.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull
        return http.patch("/api/patients/$id", JsonObject(mapOf("ntfyTopic" to v)), JsonObject.serializer(), Person.serializer())
    }

    suspend fun live(id: String): Live = http.get("/api/patients/$id/status", Live.serializer())

    suspend fun alarms(id: String, size: Int = 40): List<Alarm> = list("/api/patients/$id/alerts?pageSize=$size", Alarm.serializer())

    suspend fun timeline(id: String): List<Happening> = list("/api/patients/$id/history?pageSize=60", Happening.serializer())

    suspend fun attend(alarmId: String): Alarm =
        http.post("/api/alerts/$alarmId/acknowledge", JsonObject(emptyMap()), JsonObject.serializer(), Alarm.serializer())

    // ---------- quem cuida ----------

    suspend fun bonds(id: String): List<Bond> = list("/api/patients/$id/carelinks", Bond.serializer())

    suspend fun invite(id: String, email: String, relation: String) {
        http.post("/api/patients/$id/carelinks", Invite(email.trim().lowercase(), relation), Invite.serializer(), JsonObject.serializer())
    }

    suspend fun setGrants(bondId: String, grants: Grants) {
        http.patch("/api/carelinks/$bondId", GrantsIn(grants), GrantsIn.serializer(), JsonObject.serializer())
    }

    suspend fun revoke(bondId: String) = http.delete("/api/carelinks/$bondId")

    // ---------- pulseiras ----------

    suspend fun freeBracelets(): List<Bracelet> = list("/api/devices?status=available", Bracelet.serializer())

    suspend fun lend(braceletId: String, personId: String) {
        http.post("/api/devices/$braceletId/assign", Lend(personId), Lend.serializer(), JsonObject.serializer())
    }

    suspend fun giveBack(braceletId: String) {
        http.post("/api/devices/$braceletId/release", GiveBack(false), GiveBack.serializer(), JsonObject.serializer())
    }

    suspend fun beep(braceletId: String) {
        http.post("/api/devices/$braceletId/commands", Command("beep"), Command.serializer(), JsonObject.serializer())
    }

    private suspend fun <T> list(path: String, item: KSerializer<T>): List<T> =
        http.get(path, ListOf.serializer(item)).items

    @Serializable private data class Credentials(val email: String, val password: String)
    @Serializable private data class SignUp(val email: String, val password: String, val name: String, val phone: String? = null, val roles: List<String>)
    @Serializable private data class AuthOut(val user: Me, val accessToken: String? = null, val refreshToken: String? = null)
    @Serializable private data class Logout(val refreshToken: String)
    @Serializable private data class Named(val name: String)
    @Serializable private data class Invite(val caregiverEmail: String, val relation: String)
    @Serializable private data class GrantsIn(val permissions: Grants)
    @Serializable private data class Lend(val patientId: String)
    @Serializable private data class GiveBack(val revokeResponsaveis: Boolean)
    @Serializable private data class Command(val cmd: String)
}
