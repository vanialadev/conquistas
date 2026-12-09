package app.vaniala.achievements.android

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.vaniala.achievements.Goal

private const val CHANNEL = "lembretes"
private const val INACTIVE = 1
private const val GOAL = 2
private const val DAY = 86_400_000L

/**
 * Lembretes agendados no próprio aparelho, sem servidor de push.
 * São remarcados a cada abertura do app; reiniciar o celular apaga os agendados.
 */
object Reminders {
    private fun prefs(context: Context) = context.getSharedPreferences("lembretes", Context.MODE_PRIVATE)

    fun isOn(context: Context) = prefs(context).getBoolean("ligados", false)

    fun choose(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("ligados", on).apply()
        if (on) schedule(context, emptyList()) else cancel(context)
    }

    fun schedule(context: Context, goals: List<Goal>) {
        if (!isOn(context)) return
        cancel(context)
        set(context, INACTIVE, 3 * DAY, "Faz 3 dias que você não aparece. Que tal uma partida?")
        // Avisa um dia antes da meta que vence primeiro.
        goals.filter { !it.done && it.daysLeft >= 2 }.minByOrNull { it.daysLeft }?.let {
            set(context, GOAL, (it.daysLeft - 1) * DAY, "Sua meta de ${it.title} vence amanhã.")
        }
    }

    fun cancel(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        listOf(INACTIVE, GOAL).forEach { alarms.cancel(intent(context, it, "")) }
    }

    private fun set(context: Context, id: Int, delay: Long, message: String) {
        context.getSystemService(AlarmManager::class.java)
            .set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delay, intent(context, id, message))
    }

    private fun intent(context: Context, id: Int, message: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        id,
        Intent(context, ReminderReceiver::class.java).putExtra("id", id).putExtra("message", message),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Lembretes", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.trophy)
            .setContentTitle("Conquistas")
            .setContentText(intent.getStringExtra("message"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(intent.getIntExtra("id", 0), notification)
    }
}
