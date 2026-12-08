package app.vaniala.achievements.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import android.graphics.Color
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.vaniala.achievements.AchievementsRepository
import app.vaniala.achievements.Api
import app.vaniala.achievements.AuthRepository
import app.vaniala.achievements.StoresRepository

/** Vive no ViewModel para a sessão não se perder ao girar a tela. */
class Session(application: Application) : AndroidViewModel(application) {
    private val api = Api(BuildConfig.API_URL, SecureStore(application))
    val auth = AuthRepository(api)
    val stores = StoresRepository(api)
    val achievements = AchievementsRepository(api)
    var user by mutableStateOf(auth.currentUser())

    init {
        api.onSessionExpired = { user = null }
    }

    fun logout() {
        auth.logout()
        user = null
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val session = ViewModelProvider(this)[Session::class.java]
        setContent { App(session) }
    }
}
