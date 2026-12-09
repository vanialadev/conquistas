package app.vaniala.achievements.android

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.vaniala.achievements.AchievementsRepository
import app.vaniala.achievements.CommunityRepository
import app.vaniala.achievements.Api
import app.vaniala.achievements.AuthRepository
import app.vaniala.achievements.ConnectionsResult
import app.vaniala.achievements.LibraryResult
import app.vaniala.achievements.StoresRepository

/** Vive no ViewModel para a sessão não se perder ao girar a tela. */
class Session(application: Application) : AndroidViewModel(application) {
    private val api = Api(BuildConfig.API_URL, SecureStore(application))
    val auth = AuthRepository(api)
    val stores = StoresRepository(api)
    val achievements = AchievementsRepository(api)
    val community = CommunityRepository(api)
    var user by mutableStateOf(auth.currentUser())
    private val prefs = application.getSharedPreferences("aparencia", Context.MODE_PRIVATE)
    var theme by mutableStateOf(AppTheme.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: AppTheme.PLAYSTATION)
        private set
    var darkMode by mutableStateOf(DarkMode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: DarkMode.SYSTEM)
        private set
    /** A animação do troféu roda ao abrir o app já logado e logo depois de entrar. */
    var introShown by mutableStateOf(false)

    fun chooseTheme(newTheme: AppTheme, newMode: DarkMode) {
        theme = newTheme
        darkMode = newMode
        prefs.edit().putString("theme", newTheme.name).putString("mode", newMode.name).apply()
    }
    var connections by mutableStateOf<ConnectionsResult?>(null)
        private set
    var library by mutableStateOf<LibraryResult?>(null)
        private set

    init {
        api.onSessionExpired = { signedOut() }
    }

    /** Recarrega contas e jogos. Devolve a mensagem de erro, ou null. */
    suspend fun refresh(): String? {
        val accounts = stores.connections()
        // Se falhar, mantém o que já estava na tela.
        if (accounts.error != null) return accounts.error
        connections = accounts
        library = achievements.library()
        return library?.error
    }

    fun signedOut() {
        user = null
        introShown = false
        connections = null
        library = null
    }

    fun logout() {
        auth.logout()
        signedOut()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = ViewModelProvider(this)[Session::class.java]
        setContent { App(session) }
    }
}
