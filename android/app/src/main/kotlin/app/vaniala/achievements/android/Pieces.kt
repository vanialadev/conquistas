package app.vaniala.achievements.android

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.Avatars
import app.vaniala.achievements.LibraryGame
import app.vaniala.achievements.Store
import coil.compose.AsyncImage

@Composable
fun StoreBadge(store: Store, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Color(store.colorHex)), Alignment.Center) {
        Text(store.badge, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

/** Capa do jogo. Sem imagem (ou enquanto carrega) fica a primeira letra. */
@Composable
fun Cover(image: String, title: String, size: Dp = 56.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
        Alignment.Center,
    ) {
        Text(title.take(1).uppercase(), style = MaterialTheme.typography.titleLarge)
        if (image.isNotEmpty()) AsyncImage(image, null, Modifier.size(size), contentScale = ContentScale.Crop)
    }
}

val avatarDrawables = mapOf(
    "raposa" to R.drawable.avatar_raposa, "gosma" to R.drawable.avatar_gosma,
    "astronauta" to R.drawable.avatar_astronauta, "gato" to R.drawable.avatar_gato,
    "cavaleiro" to R.drawable.avatar_cavaleiro, "robo" to R.drawable.avatar_robo,
    "ninja" to R.drawable.avatar_ninja, "coruja" to R.drawable.avatar_coruja,
    "alien" to R.drawable.avatar_alien, "dragao" to R.drawable.avatar_dragao,
    "mago" to R.drawable.avatar_mago, "sapo" to R.drawable.avatar_sapo,
    "fantasma" to R.drawable.avatar_fantasma, "pirata" to R.drawable.avatar_pirata,
    "monstro" to R.drawable.avatar_monstro, "joystick" to R.drawable.avatar_joystick,
)

/** Foto enviada, personagem escolhido ou um ícone de pessoa. */
@Composable
fun AvatarImage(avatar: String, photo: String, size: Dp) {
    val modifier = Modifier.size(size).clip(CircleShape)
    val bitmap = remember(photo) {
        runCatching {
            val bytes = Base64.decode(photo, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    val drawable = avatarDrawables[avatar]
    when {
        avatar == Avatars.PHOTO && bitmap != null -> Image(bitmap, "Foto de perfil", modifier, contentScale = ContentScale.Crop)
        drawable != null -> Image(painterResource(drawable), "Personagem", modifier)
        else -> Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
            Icon(Icons.Default.Person, "Sem foto", Modifier.size(size / 2))
        }
    }
}

@Composable
fun Progress(value: Float) {
    LinearProgressIndicator(progress = { value }, drawStopIndicator = {}, modifier = Modifier.fillMaxWidth())
}

/** Item de lista do Material dentro de um cartão. */
@Composable
fun Item(
    title: String,
    leading: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    supporting: @Composable () -> Unit = {},
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        ListItem(
            headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
            supportingContent = supporting,
            leadingContent = leading,
            trailingContent = trailing,
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        )
    }
}

/** Uma linha de chips para escolher uma opção; rola de lado se não couber. */
@Composable
fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

/** Jogo: capa e, para cada plataforma, o progresso e o status. */
@Composable
fun GameItem(game: LibraryGame, onClick: () -> Unit) {
    Item(game.title, { Cover(game.image, game.title) }, onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            game.copies.forEach { copy ->
                Hint("${copy.summary} · ${copy.label}")
                if (copy.total > 0) Progress(copy.progress)
            }
        }
    }
}
