package app.vaniala.achievements.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.Store
import app.vaniala.achievements.WishlistResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WishlistScreen(session: Session, onBack: () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var store by rememberSaveable { mutableStateOf(Store.XBOX) }
    var version by remember { mutableIntStateOf(0) }
    val action = rememberAction()
    val result by produceState<WishlistResult?>(null, version) { value = session.achievements.wishlist() }
    Screen(
        "Lista de desejos",
        onBack,
        fab = {
            ExtendedFloatingActionButton(onClick = { adding = true }) {
                Icon(Icons.Default.Add, null)
                Text("Adicionar")
            }
        },
    ) {
        ErrorText(result?.error ?: if (adding) null else action.error)
        if (result == null) CircularProgressIndicator()
        if (result?.error == null && result?.items?.isEmpty() == true) Note("Sua lista está vazia.")
        result?.items?.forEach { wish ->
            Item(
                wish.title,
                { Cover(wish.image, wish.title) },
                trailing = {
                    IconButton({ action.run(onSuccess = { version++ }) { session.achievements.removeWish(wish.id) } }) {
                        Icon(Icons.Default.Delete, "Remover ${wish.title}")
                    }
                },
            ) { Hint(wish.store.shortTitle) }
        }
    }
    if (adding) {
        ModalBottomSheet(onDismissRequest = { adding = false }) {
            Column(Modifier.padding(24.dp).navigationBarsPadding(), Arrangement.spacedBy(12.dp)) {
                Field("Nome do jogo", title, { title = it })
                Chips(Store.entries, store, { it.shortTitle }) { store = it }
                ErrorText(action.error)
                MainButton("Adicionar", enabled = !action.busy) {
                    action.run(onSuccess = { title = ""; adding = false; version++ }) { session.achievements.addWish(title, store) }
                }
            }
        }
    }
}
