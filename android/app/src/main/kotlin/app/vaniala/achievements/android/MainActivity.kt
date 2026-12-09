package app.vaniala.achievements.android

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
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
import app.vaniala.achievements.PlayerProgress
import app.vaniala.achievements.ProgressRepository
import app.vaniala.achievements.StoresRepository

/** Vive no ViewModel para a sessão não se perder ao girar a tela. */
class Session(application: Application) : AndroidViewModel(application) {
    private val api = Api(BuildConfig.API_URL, SecureStore(application))
    val auth = AuthRepository(api)
    val stores = StoresRepository(api)
    val achievements = AchievementsRepository(api)
    val community = CommunityRepository(api)
    val game = ProgressRepository(api)
    val billing = Billing(application)
    /** Nível, missões e notificações não lidas. */
    var progress by mutableStateOf<PlayerProgress?>(null)
        private set

    /** Atualiza o nível e remarca os lembretes. Devolve a mensagem de erro, ou null. */
    suspend fun refreshProgress(): String? {
        val result = game.progress()
        result.progress?.let { progress = it }
        if (result.error == null && Reminders.isOn(getApplication())) {
            val goals = game.goals()
            if (goals.error == null) Reminders.schedule(getApplication(), goals.items)
        }
        return result.error
    }

    var user by mutableStateOf(auth.currentUser())
    private val saved = SecureStore(application, "credentials")
    private val security = application.getSharedPreferences("seguranca", Context.MODE_PRIVATE)
    /** Pedir digital/rosto ao abrir e guardar o login para entrar sem digitar. Ligado por padrão. */
    var biometricsOn by mutableStateOf(security.getBoolean("biometria", true))
        private set
    var locked by mutableStateOf(user != null && biometricsOn && hasBiometrics(application))
    private var leftAt = 0L

    var hasSavedLogin by mutableStateOf(saved.read() != null)
        private set

    fun remember(email: String, password: String) {
        if (!biometricsOn || !hasBiometrics(getApplication())) return
        saved.write("${email.trim()}\n$password")
        hasSavedLogin = true
    }

    fun forgetLogin() {
        saved.write(null)
        hasSavedLogin = false
    }

    fun chooseBiometrics(on: Boolean) {
        biometricsOn = on
        security.edit().putBoolean("biometria", on).apply()
        if (!on) forgetLogin()
    }

    /** Entra com o login salvo. Só chamar depois da digital/rosto. Devolve a mensagem de erro, ou null. */
    suspend fun loginWithSaved(): String? {
        val (email, password) = saved.read()?.split("\n", limit = 2) ?: return "Digite o e-mail e a senha."
        val result = auth.login(email, password)
        user = result.user
        return result.error
    }

    fun left() {
        leftAt = SystemClock.elapsedRealtime()
    }

    /** Volta a pedir a digital depois de 5 minutos fora do app. */
    fun cameBack() {
        val away = leftAt != 0L && SystemClock.elapsedRealtime() - leftAt > 5 * 60_000
        if (away && user != null && biometricsOn && hasBiometrics(getApplication())) locked = true
    }
    private val prefs = application.getSharedPreferences("aparencia", Context.MODE_PRIVATE)
    var theme by mutableStateOf(AppTheme.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: AppTheme.PLAYSTATION)
        private set
    var darkMode by mutableStateOf(DarkMode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: DarkMode.SYSTEM)
        private set
    var themeFollowsStore by mutableStateOf(prefs.getBoolean("seguirLoja", true))
        private set

    fun chooseThemeFollowsStore(on: Boolean) {
        themeFollowsStore = on
        prefs.edit().putBoolean("seguirLoja", on).apply()
    }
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
        locked = false
        introShown = false
        connections = null
        library = null
        progress = null
        // Lembretes são da conta: ao sair, nada fica agendado.
        Reminders.choose(getApplication(), false)
    }

    suspend fun loginSocial(idToken: String): String? {
        val result = auth.loginSocial(idToken)
        user = result.user
        return result.error
    }

    /** Avisa o servidor do código deste aparelho (para o push). Chamado quando há login. */
    suspend fun registerPush() {
        if (!Reminders.isOn(getApplication())) return
        Firebase.deviceToken(getApplication())?.let { game.registerDevice(it, "android") }
    }

    suspend fun unregisterPush() {
        Firebase.deviceToken(getApplication())?.let { game.unregisterDevice(it) }
    }

    fun logout() {
        // UNDISPATCHED: o pedido sai agora, ainda com a sessão, antes de ela ser apagada.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            Firebase.deviceToken(getApplication())?.let { game.unregisterDevice(it) }
        }
        auth.logout()
        signedOut()
    }
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = ViewModelProvider(this)[Session::class.java]
        startAds(this)
        // Confere na Google Play se a assinatura continua valendo.
        lifecycleScope.launch { session.billing.refresh() }
        lifecycleScope.launch { if (session.user != null) session.registerPush() }
        setContent { App(session) }
    }

    override fun onStart() {
        super.onStart()
        ViewModelProvider(this)[Session::class.java].cameBack()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) ViewModelProvider(this)[Session::class.java].left()
    }
}
