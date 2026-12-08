package app.vaniala.achievements

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

private class MemoryStore(var value: String? = null) : SessionStore {
    override fun read() = value
    override fun write(value: String?) { this.value = value }
}

private const val SAVED = """{"name":"Ana","email":"ana@exemplo.com","token":"token-de-teste"}"""

private fun api(store: SessionStore, status: HttpStatusCode, body: String) = Api(
    "http://teste.local",
    store,
    MockEngine { respond(body, status, headersOf(HttpHeaders.ContentType, "application/json")) },
)

class StoresTest {
    @Test
    fun entraEGuardaASessao() = runTest {
        val store = MemoryStore()
        val auth = AuthRepository(api(store, HttpStatusCode.OK, SAVED))
        assertEquals("Ana", auth.login("ana@exemplo.com", "senha-de-teste").user?.name)
        assertNotNull(store.value)
        auth.logout()
        assertNull(store.value)
    }

    @Test
    fun mostraAMensagemDoServidorSemDeslogar() = runTest {
        val store = MemoryStore(SAVED)
        val stores = StoresRepository(api(store, HttpStatusCode.UnprocessableEntity, """{"error":"Chave recusada."}"""))
        assertEquals("Chave recusada.", stores.connectXbox("chave-de-teste"))
        assertNotNull(store.value)
    }

    @Test
    fun sessaoVencidaDesloga() = runTest {
        val store = MemoryStore(SAVED)
        val api = api(store, HttpStatusCode.Unauthorized, """{"error":"Entre na sua conta de novo."}""")
        var expired = false
        api.onSessionExpired = { expired = true }
        assertNotNull(StoresRepository(api).connections().error)
        assertEquals(true, expired)
        assertNull(store.value)
    }
}
