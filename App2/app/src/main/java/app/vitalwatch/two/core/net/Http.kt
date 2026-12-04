package app.vitalwatch.two.core.net

import app.vitalwatch.two.core.session.TokenKeeper
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/** Erro ja traduzido para quem usa o app. `status` 0 = nao chegou no servidor. */
class ApiError(val status: Int, val code: String, override val message: String) : Exception(message) {
    val isGone get() = status == 404
}

@Serializable private data class ErrorEnvelope(val error: ErrorBody? = null)
@Serializable private data class ErrorBody(
    val code: String = "ERROR",
    val message: String = "Algo deu errado",
    val details: List<FieldIssue> = emptyList(),
)
@Serializable private data class FieldIssue(val field: String = "", val message: String = "")
@Serializable private data class RefreshIn(val refreshToken: String)
@Serializable private data class RefreshOut(val accessToken: String, val refreshToken: String)

/**
 * Cliente da API. Renova o token de acesso uma vez so, mesmo com varias chamadas
 * levando 401 ao mesmo tempo: a primeira renova, as outras reaproveitam.
 */
class Http(
    private val keeper: TokenKeeper,
    val json: Json,
    client: OkHttpClient? = null,
) {
    // 70 s: o plano gratuito do Render leva ~50 s para acordar.
    private val client = client ?: OkHttpClient.Builder()
        .connectTimeout(70, TimeUnit.SECONDS)
        .readTimeout(70, TimeUnit.SECONDS)
        .callTimeout(80, TimeUnit.SECONDS)
        .build()
    private val refreshLock = Mutex()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun <T> get(path: String, out: KSerializer<T>): T = call("GET", path, null, out)

    suspend fun <I, T> post(path: String, body: I, input: KSerializer<I>, out: KSerializer<T>): T =
        call("POST", path, json.encodeToString(input, body), out)

    suspend fun <I, T> patch(path: String, body: I, input: KSerializer<I>, out: KSerializer<T>): T =
        call("PATCH", path, json.encodeToString(input, body), out)

    suspend fun <I> postAnon(path: String, body: I, input: KSerializer<I>): String =
        raw("POST", path, json.encodeToString(input, body), auth = false)

    suspend fun delete(path: String) {
        raw("DELETE", path, null, auth = true)
    }

    suspend fun text(path: String): String = raw("GET", path, null, auth = true)

    private suspend fun <T> call(method: String, path: String, body: String?, out: KSerializer<T>): T {
        val text = raw(method, path, body, auth = true)
        return try {
            json.decodeFromString(out, text.ifBlank { "{}" })
        } catch (e: Exception) {
            throw ApiError(0, "BAD_RESPONSE", "O servidor respondeu algo inesperado")
        }
    }

    private suspend fun raw(method: String, path: String, body: String?, auth: Boolean): String {
        val used = if (auth) keeper.current?.accessToken else null
        val first = send(method, path, body, used)
        if (first.status != 401 || !auth || used == null) return first.unwrap()
        val fresh = renew(used) ?: throw ApiError(401, "SESSION_ENDED", "Sua sessão terminou. Entre de novo.")
        return send(method, path, body, fresh).unwrap()
    }

    /** Devolve um token valido, ou null se a sessao acabou de vez. */
    private suspend fun renew(stale: String): String? = refreshLock.withLock {
        val now = keeper.current ?: return null
        if (now.accessToken != stale) return now.accessToken // alguem ja renovou
        val res = send("POST", "/api/auth/refresh", json.encodeToString(RefreshIn.serializer(), RefreshIn(now.refreshToken)), null)
        if (res.status in 200..299) {
            val t = json.decodeFromString(RefreshOut.serializer(), res.body)
            keeper.saveTokens(t.accessToken, t.refreshToken)
            return t.accessToken
        }
        if (res.status == 0 || res.status >= 500) throw res.error()
        keeper.signOut()
        null
    }

    private class Res(val status: Int, val body: String, val err: ApiError? = null) {
        fun error(): ApiError = err ?: ApiError(status, "ERROR", "Erro $status")
    }

    private fun Res.unwrap(): String {
        if (status in 200..299) return body
        if (err != null) throw err
        val e = runCatching { json.decodeFromString(ErrorEnvelope.serializer(), body).error }.getOrNull()
        val field = e?.details?.firstOrNull()?.field?.let(::fieldProblem)
        throw ApiError(status, e?.code ?: "HTTP_$status", field ?: e?.message ?: friendly(status))
    }

    /** O server responde em ingles nos detalhes de validacao; aqui vira frase. */
    private fun fieldProblem(field: String): String? = when (field.substringAfterLast('.')) {
        "email", "caregiverEmail" -> "Confira o e-mail"
        "password" -> "A senha precisa de pelo menos 10 caracteres"
        "phone" -> "Telefone inválido. Use DDD + número."
        "name" -> "Confira o nome"
        "ntfyTopic" -> "Tópico inválido: use letras, números, - ou _"
        else -> null
    }

    private fun friendly(status: Int) = when (status) {
        403 -> "Você não tem permissão para isso"
        404 -> "Não encontrado"
        429 -> "Muitas tentativas. Espere um pouco."
        in 500..599 -> "O servidor teve um problema. Tente de novo."
        else -> "Erro $status"
    }

    private suspend fun send(method: String, path: String, body: String?, token: String?): Res = withContext(Dispatchers.IO) {
        val reqBody: RequestBody? = body?.toRequestBody(jsonType) ?: if (method == "POST") "".toRequestBody(jsonType) else null
        val req = Request.Builder()
            .url(keeper.serverUrl.trimEnd('/') + path)
            .method(method, reqBody)
            .header("Accept", "application/json")
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()
        try {
            client.newCall(req).execute().use { r -> Res(r.code, r.body?.string().orEmpty()) }
        } catch (e: SocketTimeoutException) {
            Res(0, "", ApiError(0, "TIMEOUT", "O servidor demorou demais. Tente de novo."))
        } catch (e: IOException) {
            Res(0, "", ApiError(0, "OFFLINE", "Sem conexão com o servidor"))
        } catch (e: IllegalArgumentException) {
            Res(0, "", ApiError(0, "BAD_URL", "Endereço do servidor inválido"))
        }
    }
}
