package app.vaniala.achievements.android

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.vaniala.achievements.Connection
import app.vaniala.achievements.Store

@Composable
fun App(session: Session) {
    // Registra o aparelho para push sempre que alguém entra (senha, digital ou Google).
    androidx.compose.runtime.LaunchedEffect(session.user) { if (session.user != null) session.registerPush() }
    val isDark = when (session.darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    // Ícones das barras do sistema acompanham o claro/escuro escolhido no app.
    val activity = LocalContext.current as ComponentActivity
    SideEffect {
        val clear = android.graphics.Color.TRANSPARENT
        val bars = if (isDark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
        activity.enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
    }
    MaterialTheme(colorScheme = session.theme.colors(isDark)) {
        Surface {
            // Entrar ou sair da conta recomeça a navegação do zero.
            val loggedIn = session.user != null
            Box {
                if (loggedIn && session.locked) {
                    LockScreen(session)
                } else {
                    key(loggedIn) { if (loggedIn) MainNav(session) else AuthNav(session) }
                    if (loggedIn && !session.introShown) TrophyIntro { session.introShown = true }
                }
            }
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

private val tabs = listOf(
    Triple("home", "Início", Icons.Default.Home),
    Triple("search", "Busca", Icons.Default.Search),
    Triple("achievements", "Conquistas", Icons.Default.Star),
    Triple("friends", "Amigos", Icons.Default.Face),
    Triple("profile", "Perfil", Icons.Default.Person),
)

@Composable
private fun MainNav(session: Session) {
    val nav = rememberNavController()
    val current by nav.currentBackStackEntryAsState()
    val route = current?.destination?.route
    fun openTab(tab: String) = nav.navigate(tab) {
        popUpTo("home") { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    // Depois de conectar, troca a tela de conexão pela da conta.
    fun showAccount(store: Store) = nav.navigate("account/${store.name}") { popUpTo("home") }
    fun openGame(id: Int) = nav.navigate("game/$id")
    val back: () -> Unit = { nav.popBackStack() }
    Scaffold(
        bottomBar = {
            if (tabs.any { it.first == route }) {
                Column {
                if (!session.billing.premium) AdBanner()
                NavigationBar {
                    tabs.forEach { (tab, title, icon) ->
                        NavigationBarItem(
                            selected = route == tab,
                            onClick = { openTab(tab) },
                            icon = { Icon(icon, null) },
                            label = { Text(title) },
                        )
                    }
                }
                }
            }
        },
    ) { padding ->
        // Só o espaço da barra de baixo: o topo é de cada tela.
        val bottom = Modifier.padding(bottom = padding.calculateBottomPadding())
            .consumeWindowInsets(androidx.compose.foundation.layout.PaddingValues(bottom = padding.calculateBottomPadding()))
        NavHost(nav, startDestination = "home", modifier = bottom) {
            composable("home") {
                HomeScreen(
                    session,
                    onOpen = { c: Connection -> nav.navigate(if (c.connected) "account/${c.store.name}" else "connect/${c.store.name}") },
                    onGame = ::openGame,
                    onWishlist = { nav.navigate("wishlist") },
                    onCalendar = { nav.navigate("calendar") },
                    go = { nav.navigate(it) },
                )
            }
            composable("search") { SearchScreen(session, ::openGame) }
            composable("achievements") { AchievementsScreen(session, ::openGame) }
            composable("profile") {
                ProfileScreen(
                    session,
                    onWishlist = { nav.navigate("wishlist") },
                    onNotifications = { nav.navigate("notifications") },
                    onQuests = { nav.navigate("quests") },
                    onPremium = { nav.navigate("premium") },
                )
            }
            composable("notifications") { NotificationsScreen(session, back) }
            composable("quests") { QuestsScreen(session, back) }
            composable("goals") { GoalsScreen(session, back) { nav.navigate("suggestions") } }
            composable("suggestions") { SuggestionsScreen(session, back, ::openGame) }
            composable("recap") { RecapScreen(session, back) }
            composable("quick") { QuickScreen(session, back, ::openGame) }
            composable("diary") { DiaryScreen(session, back) }
            composable("premium") { PremiumScreen(session, back) }
            composable("evolution") { EvolutionScreen(session, back) }
            composable("compare/{id}") { entry -> CompareScreen(session, entry.arguments!!.getString("id")!!.toInt(), back) }
            composable("wishlist") { WishlistScreen(session, back) }
            composable("calendar") { CalendarScreen(session, back) }
            composable("friends") { FriendsScreen(session) { nav.navigate("friend/$it") } }
            composable("friend/{id}") { entry -> FriendScreen(session, entry.arguments!!.getString("id")!!.toInt(), back) }
            composable("connect/{store}") { entry ->
                val store = Store.valueOf(entry.arguments!!.getString("store")!!)
                StoreTheme(session, store) {
                    when (store) {
                        Store.XBOX -> XboxScreen(session, back) { showAccount(store) }
                        Store.PLAYSTATION -> PlayStationScreen(session, back) { showAccount(store) }
                        Store.NINTENDO -> SwitchScreen(session, back) { showAccount(store) }
                        Store.RETROARCH -> RetroArchScreen(session, back) { showAccount(store) }
                        Store.STEAM -> SteamScreen(session, back) { showAccount(store) }
                    }
                }
            }
            composable("account/{store}") { entry ->
                val store = Store.valueOf(entry.arguments!!.getString("store")!!)
                StoreTheme(session, store) {
                    AccountScreen(session, store, onBack = back, onManage = { nav.navigate("connect/${store.name}") }, onGame = ::openGame)
                }
            }
            composable("game/{id}") { entry ->
                GameScreen(session, entry.arguments!!.getString("id")!!.toInt(), onBack = back) { nav.navigate("compare/$it") }
            }
        }
    }
}
