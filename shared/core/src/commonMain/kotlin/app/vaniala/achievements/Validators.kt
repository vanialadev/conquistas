package app.vaniala.achievements

/** Cada função devolve a mensagem de erro, ou null quando está tudo certo. */
object Validators {
    private val emailRegex = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun email(value: String): String? =
        if (emailRegex.matches(value.trim())) null else "Digite um e-mail válido."

    fun password(value: String): String? =
        if (value.length >= 8) null else "A senha precisa de pelo menos 8 caracteres."

    fun register(name: String, email: String, password: String, confirmation: String): String? = when {
        name.isBlank() -> "Digite seu nome."
        else -> email(email) ?: password(password)
            ?: if (password == confirmation) null else "As senhas não são iguais."
    }

    fun manualGame(title: String, unlocked: Int, total: Int): String? = when {
        title.isBlank() -> "Digite o nome do jogo."
        total <= 0 -> "O total precisa ser maior que zero."
        unlocked !in 0..total -> "Desbloqueadas precisa ficar entre 0 e o total."
        else -> null
    }
}
