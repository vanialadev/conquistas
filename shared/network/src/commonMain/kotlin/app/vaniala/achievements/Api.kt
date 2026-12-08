package app.vaniala.achievements

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Cada plataforma guarda este texto num lugar protegido (Keystore no Android, Keychain no iOS). */
interface SessionStore {
    fun read(): String?
    fun write(value: String?)
}

@Serializable
data class Session(val name: String, val email: String, val token: String)

@Serializable
data class AuthRequest(val email: String, val password: String = "", val name: String = "")

@Serializable
data class ConnectRequest(val credential: String, val username: String = "")

@Serializable
data class ImportRequest(val content: String)

@Serializable
private data class ErrorBody(val error: String)

/** Erro com mensagem pronta para mostrar na tela. */
class ApiException(message: String) : Exception(message)

class Api(private val baseUrl: String, private val store: SessionStore, engine: HttpClientEngine?) {
    constructor(baseUrl: String, store: SessionStore) : this(baseUrl, store, null)

    private val json = Json { ignoreUnknownKeys = true }
    private val configure: HttpClientConfig<*>.() -> Unit = {
        install(ContentNegotiation) { json(this@Api.json) }
        // O servidor grátis dorme e pode levar cerca de um minuto para acordar.
        install(HttpTimeout) { requestTimeoutMillis = 90_000; socketTimeoutMillis = 90_000 }
    }
    private val client = if (engine == null) HttpClient(configure) else HttpClient(engine, configure)

    private var session: Session? =
        store.read()?.let { runCatching { json.decodeFromString<Session>(it) }.getOrNull() }

    val user: User? get() = session?.let { User(it.name, it.email) }

    /** Chamado quando o servidor não aceita mais o login salvo. */
    var onSessionExpired: (() -> Unit)? = null

    fun logout() {
        session = null
        store.write(null)
    }

    suspend fun register(request: AuthRequest): User = signIn(send(HttpMethod.Post, "/auth/register", request).body())
    suspend fun login(request: AuthRequest): User = signIn(send(HttpMethod.Post, "/auth/login", request).body())
    suspend fun forgotPassword(email: String) { send(HttpMethod.Post, "/auth/forgot", AuthRequest(email)) }
    suspend fun deleteAccount() {
        send(HttpMethod.Delete, "/me")
        logout()
    }

    suspend fun connections(): List<Connection> = send(HttpMethod.Get, "/connections").body()
    suspend fun connect(store: Store, request: ConnectRequest) { send(HttpMethod.Post, "/connections/${store.name}", request) }
    suspend fun sync(store: Store) { send(HttpMethod.Post, "/connections/${store.name}/sync") }
    suspend fun disconnect(store: Store) { send(HttpMethod.Delete, "/connections/${store.name}") }
    suspend fun importSwitch(content: String) { send(HttpMethod.Post, "/import/switch", ImportRequest(content)) }
    suspend fun addGame(game: Game) { send(HttpMethod.Post, "/games/manual", game) }
    suspend fun games(store: Store): List<Game> = send(HttpMethod.Get, "/achievements/${store.name}").body()

    private fun signIn(new: Session): User {
        session = new
        store.write(json.encodeToString(new))
        return User(new.name, new.email)
    }

    private suspend fun send(method: HttpMethod, path: String): HttpResponse = send<Unit>(method, path, null)

    private suspend inline fun <reified T> send(method: HttpMethod, path: String, payload: T?): HttpResponse {
        val token = session?.token
        val response = try {
            client.request(baseUrl.trimEnd('/') + path) {
                this.method = method
                token?.let { bearerAuth(it) }
                if (payload != null && payload != Unit) {
                    contentType(ContentType.Application.Json)
                    setBody(payload)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("Sem conexão com o servidor. Confira a internet e tente de novo.")
        }
        if (response.status.isSuccess()) return response
        if (response.status.value == 401 && token != null && !path.startsWith("/auth/")) {
            logout()
            onSessionExpired?.invoke()
        }
        val message = runCatching { response.body<ErrorBody>().error }.getOrNull()
        throw ApiException(message ?: "O servidor respondeu com erro (${response.status.value}).")
    }
}

/** Roda a chamada e devolve a mensagem de erro, ou null se deu certo. */
suspend fun errorOf(block: suspend () -> Unit): String? = try {
    block()
    null
} catch (e: CancellationException) {
    throw e
} catch (e: ApiException) {
    e.message
} catch (e: Exception) {
    "Algo deu errado. Tente de novo."
}
