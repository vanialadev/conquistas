package app.vaniala.achievements.android

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import app.vaniala.achievements.Store

enum class AppTheme(val title: String, val swatch: Color, val accent: Color) {
    NINTENDO("Nintendo", Color(0xFFC4000E), Color(0xFFFFFFFF)),
    PLAYSTATION("PlayStation", Color(0xFF0057B8), Color(0xFF7FB2FF)),
    XBOX("Xbox", Color(0xFF0E6B0E), Color(0xFF9BF00B)),
    RETRO("RetroArch", Color(0xFF1F4FD8), Color(0xFFFFD93D)),
    STEAM("Steam", Color(0xFF1B6FA8), Color(0xFF66C0F4)),
}

enum class DarkMode(val title: String) { SYSTEM("Aparelho"), LIGHT("Claro"), DARK("Escuro") }

private fun light(primary: Long, container: Long, background: Long, card: Long) = lightColorScheme(
    primary = Color(primary),
    onPrimary = Color.White,
    secondaryContainer = Color(container),
    onSecondaryContainer = Color(0xFF1B1D26),
    background = Color(background),
    surface = Color(background),
    surfaceContainer = Color(card),
    surfaceContainerLow = Color(card),
    surfaceContainerHigh = Color(card),
    surfaceContainerHighest = Color(card),
)

private fun dark(primary: Long, onPrimary: Long, container: Long, background: Long, card: Long) = darkColorScheme(
    primary = Color(primary),
    onPrimary = Color(onPrimary),
    secondaryContainer = Color(container),
    onSecondaryContainer = Color.White,
    background = Color(background),
    surface = Color(background),
    surfaceContainer = Color(card),
    surfaceContainerLow = Color(card),
    surfaceContainerHigh = Color(card),
    surfaceContainerHighest = Color(card),
)

fun AppTheme.colors(isDark: Boolean): ColorScheme = when (this) {
    AppTheme.NINTENDO ->
        if (isDark) dark(0xFFFF8A80, 0xFF4A0005, 0xFF8C1018, 0xFF1A1011, 0xFF2A191B)
        else light(0xFFC4000E, 0xFFFFD5D2, 0xFFFFF8F7, 0xFFFCEBEA)
    AppTheme.PLAYSTATION ->
        if (isDark) dark(0xFF8DBBFF, 0xFF00264F, 0xFF0A4B94, 0xFF0C121C, 0xFF172131)
        else light(0xFF0057B8, 0xFFD3E4FF, 0xFFF7FAFF, 0xFFE8F0FC)
    AppTheme.XBOX ->
        if (isDark) dark(0xFF7EDB6F, 0xFF053900, 0xFF1D5C17, 0xFF0D140C, 0xFF182316)
        else light(0xFF0E6B0E, 0xFFCDEFC6, 0xFFF6FBF4, 0xFFE7F3E4)
    AppTheme.RETRO ->
        if (isDark) dark(0xFFFFD93D, 0xFF14245C, 0xFF2F4AA8, 0xFF0D1636, 0xFF182352)
        else light(0xFF1F4FD8, 0xFFFFE37A, 0xFFFFFBEA, 0xFFFFF1BD)
    AppTheme.STEAM ->
        if (isDark) dark(0xFF66C0F4, 0xFF00344F, 0xFF1F4E6B, 0xFF0E161E, 0xFF182430)
        else light(0xFF1B6FA8, 0xFFD6EAF8, 0xFFF4F9FC, 0xFFE4EFF7)
}

private val Store.appTheme: AppTheme
    get() = when (this) {
        Store.XBOX -> AppTheme.XBOX
        Store.PLAYSTATION -> AppTheme.PLAYSTATION
        Store.NINTENDO -> AppTheme.NINTENDO
        Store.RETROARCH -> AppTheme.RETRO
        Store.STEAM -> AppTheme.STEAM
    }

/** Telas de uma loja usam as cores dela, se a pessoa deixou ligado; senão, o tema favorito. */
@Composable
fun StoreTheme(session: Session, store: Store?, content: @Composable () -> Unit) {
    val isDark = when (session.darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    val theme = store?.takeIf { session.themeFollowsStore }?.appTheme ?: session.theme
    MaterialTheme(colorScheme = theme.colors(isDark), content = content)
}
