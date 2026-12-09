package app.vaniala.achievements.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.Avatars
import app.vaniala.achievements.Store
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Recorta no centro, reduz para 256 px e devolve o JPEG em base64. */
private fun encodePhoto(context: Context, uri: Uri): String? = runCatching {
    val source: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(maxOf(1, minOf(info.size.width, info.size.height) / 512))
        }
    } else {
        context.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })!!
        }
    }
    val side = minOf(source.width, source.height)
    val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
    val out = ByteArrayOutputStream()
    Bitmap.createScaledBitmap(square, 256, 256, true).compress(Bitmap.CompressFormat.JPEG, 80, out)
    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}.getOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(session: Session, onWishlist: () -> Unit, onNotifications: () -> Unit, onQuests: () -> Unit, onPremium: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var avatar by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf("") }
    // null: a foto não mudou e não precisa ser reenviada.
    var newPhoto by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    val action = rememberAction()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        action.run {
            val result = session.auth.profile()
            result.profile?.let {
                name = it.name; nickname = it.nickname; email = it.email; avatar = it.avatar; photo = it.photo
                loaded = true
            }
            result.error
        }
    }
    LaunchedEffect(Unit) { session.refreshProgress() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) action.run {
            val encoded = withContext(Dispatchers.IO) { encodePhoto(context, uri) }
            if (encoded == null) {
                "Não consegui abrir essa imagem."
            } else {
                photo = encoded; newPhoto = encoded; avatar = Avatars.PHOTO; saved = false
                null
            }
        }
    }
    Screen("Perfil") {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Box(Modifier.clip(CircleShape).clickable { choosing = true }) { AvatarImage(avatar, photo, 112.dp) }
            if (nickname.isNotBlank()) Text("@$nickname", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ choosing = true }) { Text("Personagens") }
                FilledTonalButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Text("Minha foto")
                }
            }
        }
        session.progress?.let { LevelCard(it, onQuests) }
        Item(if (session.billing.premium) "Premium ativo" else "Assinar Premium", { Text("⭐") }, onPremium) {
            Hint(if (session.billing.premium) "Sem anúncios. Gerenciar assinatura" else "Sem anúncios · 14 dias grátis")
        }
        val unread = session.progress?.unread ?: 0
        Item(
            "Notificações",
            { Text("🔔") },
            onNotifications,
            trailing = if (unread > 0) ({ androidx.compose.material3.Badge { Text("$unread") } }) else null,
        ) { Hint(if (unread > 0) "$unread sem ler" else "Tudo o que você recebeu") }
        Field("Nome", name, { name = it; saved = false })
        Field("Apelido (nickname)", nickname, { nickname = it.take(30); saved = false })
        Item("E-mail", leading = {}) { Hint(email) }
        ErrorText(action.error)
        MainButton(if (saved) "Salvo" else "Salvar perfil", enabled = loaded && !action.busy && !saved) {
            action.run(onSuccess = { saved = true; newPhoto = null }) {
                val result = session.auth.saveProfile(name, nickname, avatar, newPhoto)
                result.profile?.let { session.user = session.auth.currentUser() }
                result.error
            }
        }
        Text("Tema", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        AppTheme.entries.forEach { theme ->
            Item(
                theme.title,
                leading = {
                    Box(Modifier.size(40.dp).clip(CircleShape).border(4.dp, theme.accent, CircleShape).padding(4.dp)) {
                        androidx.compose.foundation.Canvas(Modifier.size(32.dp)) { drawCircle(theme.swatch) }
                    }
                },
                onClick = { session.chooseTheme(theme, session.darkMode) },
                trailing = {
                    androidx.compose.material3.RadioButton(session.theme == theme, { session.chooseTheme(theme, session.darkMode) })
                },
            )
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            DarkMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    session.darkMode == mode,
                    { session.chooseTheme(session.theme, mode) },
                    SegmentedButtonDefaults.itemShape(index, DarkMode.entries.size),
                ) { Text(mode.title) }
            }
        }
        Item(
            "Tema segue a loja aberta",
            leading = {},
            trailing = { androidx.compose.material3.Switch(session.themeFollowsStore, { session.chooseThemeFollowsStore(it) }) },
        ) { Hint("Telas de uma loja usam as cores dela. No resto vale o tema acima.") }
        if (hasBiometrics(context)) {
            Item(
                "Entrar com digital ou rosto",
                leading = {},
                trailing = { androidx.compose.material3.Switch(session.biometricsOn, { session.chooseBiometrics(it) }) },
            ) { Hint("Pede ao abrir o app e guarda o login cifrado neste aparelho.") }
        }
        Item("Lista de desejos", { Icon(Icons.Default.Favorite, null, tint = MaterialTheme.colorScheme.primary) }, onWishlist)
        Link("Sair") { session.logout() }
        TextButton({ confirming = true }, Modifier.align(Alignment.CenterHorizontally)) {
            Text("Excluir minha conta", color = MaterialTheme.colorScheme.error)
        }
    }
    if (choosing) {
        var group by remember { mutableStateOf(Store.NINTENDO) }
        ModalBottomSheet(onDismissRequest = { choosing = false }) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(24.dp).navigationBarsPadding(),
                Arrangement.spacedBy(16.dp),
            ) {
                Text("Escolha um personagem", style = MaterialTheme.typography.titleLarge)
                Chips(Store.entries, group, { it.shortTitle }) { group = it }
                Avatars.of(group).chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                        pair.forEach { option ->
                            Column(
                                Modifier.clickable { avatar = option.id; saved = false; choosing = false }.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier.border(3.dp, if (avatar == option.id) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                                        .padding(5.dp),
                                ) { AvatarImage(option.id, "", 88.dp) }
                                Hint(option.name)
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Excluir conta?") },
            text = { Text("Apaga sua conta, a foto, as chaves das lojas, a lista de jogos e a de desejos. Não dá para desfazer.") },
            confirmButton = {
                TextButton({
                    confirming = false
                    action.run(onSuccess = { session.forgetLogin(); session.signedOut() }) { session.auth.deleteAccount() }
                }) { Text("Excluir") }
            },
            dismissButton = { TextButton({ confirming = false }) { Text("Cancelar") } },
        )
    }
}
