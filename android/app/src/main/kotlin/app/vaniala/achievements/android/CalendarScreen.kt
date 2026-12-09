package app.vaniala.achievements.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.CalendarMonth
import app.vaniala.achievements.CalendarResult
import app.vaniala.achievements.PlayDay
import app.vaniala.achievements.Store
import java.util.Calendar

@Composable
private fun Dot(color: Color, size: Int = 7) = Box(Modifier.size(size.dp).clip(CircleShape).background(color))

@Composable
private fun DayCell(number: Int, day: PlayDay?, selected: Boolean, today: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val several = day?.several == true
    Column(
        modifier.aspectRatio(1f).padding(2.dp).clip(shape)
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.secondaryContainer
                    day != null -> MaterialTheme.colorScheme.surfaceContainer
                    else -> Color.Transparent
                },
            )
            // Contorno marca os dias com mais de uma plataforma.
            .border(2.dp, if (several) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .clickable(onClick = onClick),
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        Text("$number", fontWeight = if (today) FontWeight.Bold else FontWeight.Normal, color = if (today) MaterialTheme.colorScheme.primary else Color.Unspecified)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            day?.stores?.forEach { Dot(Color(it.colorHex)) }
        }
    }
}

@Composable
fun CalendarScreen(session: Session, onBack: () -> Unit) {
    val now = remember { Calendar.getInstance() }
    val current = remember { CalendarMonth(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1) }
    var month by remember { mutableStateOf(current) }
    var selected by remember { mutableStateOf(now.get(Calendar.DAY_OF_MONTH)) }
    val result by produceState<CalendarResult?>(null, month) {
        value = null
        value = session.community.calendar(month)
    }
    val days = result?.days.orEmpty().associateBy { it.dayOfMonth }
    Screen("Calendário", onBack) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ month = month.previous(); selected = 1 }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mês anterior") }
                    Text(month.title, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                    IconButton({ month = month.next(); selected = 1 }, enabled = month != current) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Próximo mês")
                    }
                }
                Row { listOf("D", "S", "T", "Q", "Q", "S", "S").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center) } }
                val cells = List(month.leadingBlanks) { 0 } + (1..month.days).toList()
                cells.chunked(7).forEach { week ->
                    Row {
                        week.forEach { number ->
                            if (number == 0) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                DayCell(
                                    number, days[number], selected == number,
                                    today = month == current && number == now.get(Calendar.DAY_OF_MONTH),
                                    modifier = Modifier.weight(1f),
                                ) { selected = number }
                            }
                        }
                        repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Store.entries.forEach { store ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(Color(store.colorHex), 10)
                    Text(store.shortTitle, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)))
            Text("Contorno: mais de uma plataforma no dia", style = MaterialTheme.typography.labelMedium)
        }
        ErrorText(result?.error)
        val day = days[selected]
        Text("Dia $selected", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        if (day == null) Hint("Nada registrado nesse dia.")
        day?.games?.forEach { game -> Item(game.title, { StoreBadge(game.store) }) { Hint(game.store.shortTitle) } }
        Note("Os dias vêm da última partida e das datas das conquistas que cada plataforma informa. Para marcar hoje, abra um jogo e toque em \"Joguei hoje\".")
    }
}
