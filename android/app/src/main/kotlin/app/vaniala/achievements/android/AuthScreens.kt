package app.vaniala.achievements.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.compose.ui.text.input.KeyboardType

@Composable
fun LoginScreen(session: Session, onForgot: () -> Unit, onRegister: () -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val action = rememberAction()
    val context = LocalContext.current
    Screen("Entrar") {
        Field("E-mail", email, { email = it }, keyboard = KeyboardType.Email)
        Field("Senha", password, { password = it }, password = true)
        ErrorText(action.error)
        MainButton("Entrar", enabled = !action.busy) {
            action.run {
                val result = session.auth.login(email, password)
                if (result.user != null) session.remember(email, password)
                session.user = result.user
                result.error
            }
        }
        if (session.hasSavedLogin && session.biometricsOn && hasBiometrics(context)) {
            MainButton("Entrar com digital ou rosto", enabled = !action.busy) {
                askBiometrics(context as FragmentActivity, "Entrar no Conquistas") { action.run { session.loginWithSaved() } }
            }
        }
        if (Firebase.available(context)) {
            MainButton("Entrar com Google", enabled = !action.busy) {
                action.run {
                    val token = Firebase.googleIdToken(context as FragmentActivity)
                    if (token == null) null else session.loginSocial(token)
                }
            }
        }
        if (Firebase.available(context)) {
            MainButton("Entrar com Facebook", enabled = !action.busy) {
                action.run {
                    val token = Firebase.facebookIdToken(context as FragmentActivity)
                    if (token == null) null else session.loginSocial(token)
                }
            }
        }
        Link("Esqueci a senha", onForgot)
        Link("Criar conta", onRegister)
    }
}

@Composable
fun RegisterScreen(session: Session, onLogin: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmation by rememberSaveable { mutableStateOf("") }
    val action = rememberAction()
    Screen("Criar conta") {
        Field("Nome", name, { name = it })
        Field("E-mail", email, { email = it }, keyboard = KeyboardType.Email)
        Field("Senha", password, { password = it }, password = true)
        Field("Confirmar senha", confirmation, { confirmation = it }, password = true)
        ErrorText(action.error)
        MainButton("Criar conta", enabled = !action.busy) {
            action.run {
                val result = session.auth.register(name, email, password, confirmation)
                if (result.user != null) session.remember(email, password)
                session.user = result.user
                result.error
            }
        }
        Link("Já tem conta? Entrar", onLogin)
    }
}

@Composable
fun ForgotScreen(session: Session, onBack: () -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    val action = rememberAction()
    Screen("Recuperar senha", onBack) {
        Hint("Te mandamos um link por e-mail.")
        Field("E-mail", email, { email = it; sent = false }, keyboard = KeyboardType.Email)
        ErrorText(action.error)
        MainButton("Enviar link", enabled = !action.busy) {
            action.run(onSuccess = { sent = true }) { session.auth.forgotPassword(email) }
        }
        if (sent) Note("Se existir uma conta com esse e-mail, o link chega em instantes. Olhe também o spam.")
    }
}
