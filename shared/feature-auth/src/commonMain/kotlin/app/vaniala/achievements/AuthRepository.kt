package app.vaniala.achievements

data class AuthResult(val user: User? = null, val error: String? = null)

/** As funções que devolvem String? retornam a mensagem de erro, ou null em caso de sucesso. */
class AuthRepository(private val api: Api) {
    fun currentUser(): User? = api.user

    fun logout() = api.logout()

    suspend fun register(name: String, email: String, password: String, confirmation: String): AuthResult =
        Validators.register(name, email, password, confirmation)?.let { AuthResult(error = it) }
            ?: signIn { api.register(AuthRequest(email.trim(), password, name.trim())) }

    suspend fun login(email: String, password: String): AuthResult =
        (Validators.email(email) ?: Validators.password(password))?.let { AuthResult(error = it) }
            ?: signIn { api.login(AuthRequest(email.trim(), password)) }

    suspend fun forgotPassword(email: String): String? =
        Validators.email(email) ?: errorOf { api.forgotPassword(email.trim()) }

    suspend fun deleteAccount(): String? = errorOf { api.deleteAccount() }

    private suspend fun signIn(block: suspend () -> User): AuthResult {
        var user: User? = null
        val error = errorOf { user = block() }
        return AuthResult(user, error)
    }
}
