package app.vaniala.achievements

data class AuthResult(val user: User? = null, val error: String? = null)
data class ProfileResult(val profile: Profile? = null, val error: String? = null)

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

    /** idToken do Firebase, depois do login com Google ou Apple. */
    suspend fun loginSocial(idToken: String): AuthResult = signIn { api.loginSocial(idToken) }

    suspend fun forgotPassword(email: String): String? =
        Validators.email(email) ?: errorOf { api.forgotPassword(email.trim()) }

    suspend fun profile(): ProfileResult {
        var profile: Profile? = null
        val error = errorOf { profile = api.profile() }
        return ProfileResult(profile, error)
    }

    /** photo: null mantém a atual, vazio apaga. */
    suspend fun saveProfile(name: String, nickname: String, avatar: String, photo: String?): ProfileResult {
        if (name.isBlank()) return ProfileResult(error = "Digite seu nome.")
        var profile: Profile? = null
        val error = errorOf { profile = api.saveProfile(ProfileRequest(name.trim(), nickname.trim(), avatar, photo)) }
        return ProfileResult(profile, error)
    }

    suspend fun deleteAccount(): String? = errorOf { api.deleteAccount() }

    private suspend fun signIn(block: suspend () -> User): AuthResult {
        var user: User? = null
        val error = errorOf { user = block() }
        return AuthResult(user, error)
    }
}
