package app.vaniala.achievements.android

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import app.vaniala.achievements.Api
import app.vaniala.achievements.ProgressRepository

/** Push e login Google pelo Firebase. Sem o google-services.json, tudo isso fica desligado. */
object Firebase {
    fun available(context: Context) = FirebaseApp.getApps(context).isNotEmpty()

    /** Código deste aparelho para o servidor mandar push, ou null se o Firebase não está ligado. */
    suspend fun deviceToken(context: Context): String? =
        if (available(context)) runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull() else null

    /** idToken do Firebase depois de entrar com o Facebook (fluxo pelo navegador do próprio Firebase); null se cancelou. */
    suspend fun facebookIdToken(activity: Activity): String? {
        if (!available(activity)) return null
        val auth = FirebaseAuth.getInstance()
        val provider = OAuthProvider.newBuilder("facebook.com").setScopes(listOf("email", "public_profile")).build()
        val user = runCatching { auth.startActivityForSignInWithProvider(activity, provider).await().user }.getOrNull() ?: return null
        val token = user.getIdToken(false).await().token
        auth.signOut()
        return token
    }

    /** idToken do Firebase depois de entrar com o Google; null se a pessoa cancelou. */
    suspend fun googleIdToken(activity: Activity): String? {
        val id = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
        if (id == 0 || !available(activity)) return null
        val request = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(activity.getString(id)).build()).build()
        val result = runCatching { CredentialManager.create(activity).getCredential(activity, request) }.getOrNull() ?: return null
        val google = GoogleIdTokenCredential.createFrom(result.credential.data)
        val auth = FirebaseAuth.getInstance()
        val user = auth.signInWithCredential(GoogleAuthProvider.getCredential(google.idToken, null)).await().user ?: return null
        val token = user.getIdToken(false).await().token
        // O servidor é quem guarda a sessão; não precisamos manter o Firebase logado.
        auth.signOut()
        return token
    }
}

class AppMessagingService : FirebaseMessagingService() {
    /** O Firebase troca o código de vez em quando: avisa o servidor se já há login. */
    override fun onNewToken(token: String) {
        CoroutineScope(Dispatchers.Main).launch {
            val api = Api(BuildConfig.API_URL, SecureStore(applicationContext))
            if (api.user != null) ProgressRepository(api).registerDevice(token, "android")
        }
    }

    /** Só chega aqui com o app aberto; em segundo plano o próprio Android mostra o aviso. */
    override fun onMessageReceived(message: RemoteMessage) {
        message.notification?.body?.let { Reminders.show(applicationContext, (System.currentTimeMillis() % 100_000).toInt() + 2000, it) }
    }
}
