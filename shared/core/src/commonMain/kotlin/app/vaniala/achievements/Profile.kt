package app.vaniala.achievements

import kotlinx.serialization.Serializable

@Serializable
data class Profile(
    val name: String,
    val email: String,
    val nickname: String = "",
    /** Id de um personagem, "photo" para a foto enviada, ou vazio. */
    val avatar: String = "",
    /** Foto em JPEG codificado em base64, ou vazio. */
    val photo: String = "",
)

/** Personagem original do app. O desenho se chama "avatar_<id>" nos dois sistemas. */
data class Avatar(val id: String, val name: String, val group: Store)

object Avatars {
    const val PHOTO = "photo"

    val all = listOf(
        Avatar("raposa", "Raposa Faísca", Store.NINTENDO),
        Avatar("gosma", "Gosma Pipoca", Store.NINTENDO),
        Avatar("astronauta", "Astronauta Nina", Store.NINTENDO),
        Avatar("gato", "Gato Pixel", Store.NINTENDO),
        Avatar("cavaleiro", "Cavaleiro Anil", Store.PLAYSTATION),
        Avatar("robo", "Robô Bip", Store.PLAYSTATION),
        Avatar("ninja", "Ninja Sombra", Store.PLAYSTATION),
        Avatar("coruja", "Coruja Sábia", Store.PLAYSTATION),
        Avatar("alien", "Alien Zork", Store.XBOX),
        Avatar("dragao", "Dragão Brasa", Store.XBOX),
        Avatar("mago", "Mago Orvalho", Store.XBOX),
        Avatar("sapo", "Sapo Salto", Store.XBOX),
        Avatar("fantasma", "Fantasma 8 Bits", Store.RETROARCH),
        Avatar("pirata", "Capitão Osso", Store.RETROARCH),
        Avatar("monstro", "Monstrinho", Store.RETROARCH),
        Avatar("joystick", "Joca Joystick", Store.RETROARCH),
    )

    fun of(group: Store): List<Avatar> = all.filter { it.group == group }
}
