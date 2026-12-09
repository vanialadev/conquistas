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
import io.ktor.http.encodeURLParameter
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
data class SocialRequest(val idToken: String)

@Serializable
data class DeviceRequest(val token: String, val platform: String = "")

@Serializable
data class ConnectRequest(val credential: String, val username: String = "")

@Serializable
data class ImportRequest(val content: String)

@Serializable
data class StatusRequest(val status: StatusChoice)

@Serializable
data class WishRequest(val title: String, val store: Store)

@Serializable
data class ProfileRequest(val name: String, val nickname: String, val avatar: String, val photo: String? = null)

@Serializable
data class FriendRequest(val code: String)

@Serializable
data class GoalRequest(val gameId: Int, val days: Int)

@Serializable
data class ReactionRequest(val reaction: String)

@Serializable
data class NotifyRequest(val on: Boolean)

@Serializable
data class ReviewRequest(val stars: Int, val comment: String = "")

@Serializable
data class SuggestRequest(val gameId: Int, val kind: String, val achievement: String, val note: String = "", val source: String)

@Serializable
data class InviteRequest(val friendId: Int, val achievement: String)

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
    suspend fun loginSocial(idToken: String): User = signIn(send(HttpMethod.Post, "/auth/social", SocialRequest(idToken)).body())
    suspend fun registerDevice(token: String, platform: String) { send(HttpMethod.Put, "/devices", DeviceRequest(token, platform)) }
    suspend fun unregisterDevice(token: String) { send(HttpMethod.Delete, "/devices", DeviceRequest(token)) }
    suspend fun forgotPassword(email: String) { send(HttpMethod.Post, "/auth/forgot", AuthRequest(email)) }
    suspend fun deleteAccount() {
        send(HttpMethod.Delete, "/me")
        logout()
    }

    suspend fun profile(): Profile = send(HttpMethod.Get, "/me").body()
    suspend fun saveProfile(request: ProfileRequest): Profile {
        val saved: Profile = send(HttpMethod.Put, "/me", request).body()
        // O nome novo vale também para a sessão guardada no aparelho.
        session?.let { signIn(it.copy(name = saved.name)) }
        return saved
    }

    suspend fun connections(): List<Connection> = send(HttpMethod.Get, "/connections").body()
    suspend fun connect(store: Store, request: ConnectRequest) { send(HttpMethod.Post, "/connections/${store.name}", request) }
    suspend fun sync(store: Store) { send(HttpMethod.Post, "/connections/${store.name}/sync") }
    suspend fun disconnect(store: Store) { send(HttpMethod.Delete, "/connections/${store.name}") }
    suspend fun importSwitch(content: String) { send(HttpMethod.Post, "/import/switch", ImportRequest(content)) }
    suspend fun addGame(game: Game) { send(HttpMethod.Post, "/games/manual", game) }

    suspend fun library(): List<LibraryGame> = send(HttpMethod.Get, "/library").body()
    suspend fun achievements(gameId: Int): AchievementList = send(HttpMethod.Get, "/games/$gameId/achievements").body()
    suspend fun setStatus(gameId: Int, status: StatusChoice) { send(HttpMethod.Put, "/games/$gameId/status", StatusRequest(status)) }
    suspend fun wishlist(): List<Wish> = send(HttpMethod.Get, "/wishlist").body()
    suspend fun addWish(request: WishRequest) { send(HttpMethod.Post, "/wishlist", request) }
    suspend fun removeWish(id: Int) { send(HttpMethod.Delete, "/wishlist/$id") }

    suspend fun calendar(month: String): List<PlayDay> = send(HttpMethod.Get, "/calendar?month=$month").body()
    suspend fun markPlayed(gameId: Int) { send(HttpMethod.Post, "/games/$gameId/played") }
    suspend fun friends(): Friends = send(HttpMethod.Get, "/friends").body()
    suspend fun addFriend(request: FriendRequest) { send(HttpMethod.Post, "/friends", request) }
    suspend fun acceptFriend(id: Int) { send(HttpMethod.Post, "/friends/$id/accept") }
    suspend fun removeFriend(id: Int) { send(HttpMethod.Delete, "/friends/$id") }
    suspend fun friend(id: Int): FriendPage = send(HttpMethod.Get, "/friends/$id").body()
    suspend fun ranking(): List<RankEntry> = send(HttpMethod.Get, "/ranking").body()

    suspend fun progress(): PlayerProgress = send(HttpMethod.Get, "/progress").body()
    suspend fun goals(): List<Goal> = send(HttpMethod.Get, "/goals").body()
    suspend fun addGoal(request: GoalRequest) { send(HttpMethod.Post, "/goals", request) }
    suspend fun removeGoal(id: Int) { send(HttpMethod.Delete, "/goals/$id") }
    suspend fun notifications(): List<Notice> = send(HttpMethod.Get, "/notifications").body()
    suspend fun readNotifications() { send(HttpMethod.Post, "/notifications/read") }
    suspend fun feed(): List<FeedItem> = send(HttpMethod.Get, "/feed").body()
    suspend fun react(eventId: Int, reaction: Reaction?) { send(HttpMethod.Put, "/feed/$eventId/reaction", ReactionRequest(reaction?.name.orEmpty())) }
    suspend fun recap(period: String): Recap = send(HttpMethod.Get, "/recap?period=$period").body()
    suspend fun suggestions(): List<Suggestion> = send(HttpMethod.Get, "/suggestions").body()

    suspend fun evolution(): List<ScoreSeries> = send(HttpMethod.Get, "/evolution").body()
    suspend fun comparableFriends(gameId: Int): List<ComparedFriend> = send(HttpMethod.Get, "/games/$gameId/compare").body()
    suspend fun compare(gameId: Int, friendId: Int): Comparison = send(HttpMethod.Get, "/games/$gameId/compare/$friendId").body()
    suspend fun insights(gameId: Int): GameInsights = send(HttpMethod.Get, "/games/$gameId/insights").body()
    suspend fun quick(hours: Int?): QuickList = send(HttpMethod.Get, if (hours == null) "/quick" else "/quick?hours=$hours").body()
    suspend fun partners(gameId: Int, achievement: String): Partners =
        send(HttpMethod.Get, "/games/$gameId/partners?achievement=${achievement.encodeURLParameter()}").body()
    suspend fun invitePartner(gameId: Int, request: InviteRequest) { send(HttpMethod.Post, "/games/$gameId/partners/invite", request) }
    suspend fun suggestFlag(request: SuggestRequest) { send(HttpMethod.Post, "/flags/suggest", request) }
    suspend fun saveReview(gameId: Int, request: ReviewRequest) { send(HttpMethod.Put, "/games/$gameId/review", request) }
    suspend fun removeReview(gameId: Int) { send(HttpMethod.Delete, "/games/$gameId/review") }
    suspend fun diary(): List<DiaryEntry> = send(HttpMethod.Get, "/diary").body()
    suspend fun setFriendNotify(friendId: Int, on: Boolean) { send(HttpMethod.Put, "/friends/$friendId/notify", NotifyRequest(on)) }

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
        if (response.status.isSuccess()) {
            // O servidor renova o login de quem está usando o app.
            response.headers["x-token"]?.let { fresh -> session?.let { signIn(it.copy(token = fresh)) } }
            return response
        }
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
