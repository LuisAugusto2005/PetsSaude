package app.vitalwatch.data

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class ApiException(val status: Int, val code: String, override val message: String) : Exception(message) {
    val isNetwork get() = status == 0
}

/** De onde o cliente tira endereco e tokens, e para onde devolve tokens novos. */
interface TokenSource {
    fun baseUrl(): String
    fun accessToken(): String?
    fun refreshToken(): String?
    suspend fun onTokensRefreshed(tokens: TokenPair)
    suspend fun onSessionExpired()
}

class ApiClient(
    private val tokens: TokenSource,
    val json: Json,
    // O Render gratuito hiberna: a primeira requisicao depois disso leva ~50 s.
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(70, TimeUnit.SECONDS)
        .readTimeout(70, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .build(),
) {
    private val refreshMutex = Mutex()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun <T> get(path: String, out: KSerializer<T>): T = decode(call("GET", path, null, true), out)

    suspend fun <B, T> post(path: String, body: B, bodySer: KSerializer<B>, out: KSerializer<T>, auth: Boolean = true): T =
        decode(call("POST", path, json.encodeToString(bodySer, body), auth), out)

    suspend fun <B, T> patch(path: String, body: B, bodySer: KSerializer<B>, out: KSerializer<T>): T =
        decode(call("PATCH", path, json.encodeToString(bodySer, body), true), out)

    /** POST sem corpo de resposta que interesse. */
    suspend fun <B> send(method: String, path: String, body: B?, bodySer: KSerializer<B>?) {
        call(method, path, if (body != null && bodySer != null) json.encodeToString(bodySer, body) else null, true)
    }

    private fun <T> decode(body: String, out: KSerializer<T>): T = json.decodeFromString(out, body)

    private suspend fun call(method: String, path: String, body: String?, auth: Boolean): String {
        val usedToken = if (auth) tokens.accessToken() else null
        val first = execute(method, path, body, usedToken)
        if (first.status != 401 || !auth) return first.unwrap()

        // Renovacao unica: quem chegar depois de outro ja ter renovado so repete.
        val renewed = refreshMutex.withLock {
            val current = tokens.accessToken()
            if (current != null && current != usedToken) return@withLock true
            refresh()
        }
        if (!renewed) {
            tokens.onSessionExpired()
            throw ApiException(401, "SESSION_EXPIRED", "Sua sessão expirou. Entre de novo.")
        }
        return execute(method, path, body, tokens.accessToken()).unwrap()
    }

    private suspend fun refresh(): Boolean {
        val refreshToken = tokens.refreshToken() ?: return false
        val res = execute("POST", "/api/auth/refresh", json.encodeToString(RefreshBody.serializer(), RefreshBody(refreshToken)), null)
        if (res.status !in 200..299) return false
        tokens.onTokensRefreshed(json.decodeFromString(TokenPair.serializer(), res.body))
        return true
    }

    private class Raw(val status: Int, val body: String, val json: Json) {
        fun unwrap(): String {
            if (status in 200..299) return body.ifEmpty { "{}" }
            val err = runCatching { json.decodeFromString(ApiErrorBody.serializer(), body).error }.getOrNull()
            throw ApiException(status, err?.code ?: "HTTP_$status", err?.message ?: "Erro $status no servidor")
        }
    }

    private suspend fun execute(method: String, path: String, body: String?, token: String?): Raw =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(tokens.baseUrl().trimEnd('/') + path)
                .method(method, body?.toRequestBody(jsonType) ?: if (method == "GET") null else ByteArray(0).toRequestBody(jsonType))
                .apply { if (token != null) header("Authorization", "Bearer $token") }
                .build()
            try {
                http.newCall(request).execute().use { Raw(it.code, it.body?.string().orEmpty(), json) }
            } catch (e: SocketTimeoutException) {
                throw ApiException(0, "TIMEOUT", "O servidor demorou a responder. Tente de novo.")
            } catch (e: IOException) {
                throw ApiException(0, "NETWORK", "Sem conexão com o servidor.")
            } catch (e: IllegalArgumentException) {
                throw ApiException(0, "BAD_URL", "Endereço do servidor inválido.")
            }
        }

    @kotlinx.serialization.Serializable
    private data class RefreshBody(val refreshToken: String)
}
