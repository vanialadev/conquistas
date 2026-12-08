package app.vaniala.achievements.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.vaniala.achievements.Connection
import app.vaniala.achievements.Store

val Ink = Color(0xFF231F20)

@Composable
fun App(session: Session) {
    MaterialTheme(colorScheme = lightColorScheme(primary = Ink, background = Color.White, surface = Color.White)) {
        Surface {
            // Entrar ou sair da conta recomeça a navegação do zero.
            val loggedIn = session.user != null
            key(loggedIn) { if (loggedIn) MainNav(session) else AuthNav(session) }
        }
    }
}

@Composable
private fun AuthNav(session: Session) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "login") {
        composable("login") {
            LoginScreen(session, onForgot = { nav.navigate("forgot") }, onRegister = { nav.navigate("register") })
        }
        composable("register") { RegisterScreen(session, onLogin = { nav.popBackStack() }) }
        composable("forgot") { ForgotScreen(session, onBack = { nav.popBackStack() }) }
    }
}

@Composable
private fun MainNav(session: Session) {
    val nav = rememberNavController()
    // Depois de conectar, troca a tela de conexão pela lista de conquistas.
    fun showGames(store: Store) = nav.navigate("games/${store.name}") { popUpTo("home") }
    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(session, onOpen = { c: Connection ->
                nav.navigate(if (c.connected) "games/${c.store.name}" else "connect/${c.store.name}")
            })
        }
        composable("connect/{store}") { entry ->
            val store = Store.valueOf(entry.arguments!!.getString("store")!!)
            val back = { nav.popBackStack(); Unit }
            when (store) {
                Store.XBOX -> XboxScreen(session, back) { showGames(store) }
                Store.PLAYSTATION -> PlayStationScreen(session, back) { showGames(store) }
                Store.NINTENDO -> SwitchScreen(session, back) { showGames(store) }
                Store.RETROARCH -> RetroArchScreen(session, back) { showGames(store) }
            }
        }
        composable("games/{store}") { entry ->
            val store = Store.valueOf(entry.arguments!!.getString("store")!!)
            GamesScreen(session, store, onBack = { nav.popBackStack() }, onManage = { nav.navigate("connect/${store.name}") })
        }
    }
}
