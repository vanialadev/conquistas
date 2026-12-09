package app.vaniala.achievements.android

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import app.vaniala.achievements.Api
import app.vaniala.achievements.Goal
import app.vaniala.achievements.ProgressRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val CHANNEL = "lembretes"
private const val INACTIVE = 1
private const val GOAL = 2
private const val NEWS_JOB = 10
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
        if (on) {
            schedule(context, emptyList())
        } else {
            cancel(context)
            context.getSystemService(JobScheduler::class.java).cancel(NEWS_JOB)
        }
    }

    fun schedule(context: Context, goals: List<Goal>) {
        if (!isOn(context)) return
        cancel(context)
        checkNews(context)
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

    /** Confere as novidades dos amigos de hora em hora, sem servidor de push. */
    private fun checkNews(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(NEWS_JOB) != null) return
        jobs.schedule(
            JobInfo.Builder(NEWS_JOB, ComponentName(context, NewsJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(DAY / 24)
                .build(),
        )
    }

    fun show(context: Context, id: Int, message: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Lembretes", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.trophy)
            .setContentTitle("Conquistas")
            .setContentText(message)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(id, notification)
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
        Reminders.show(context, intent.getIntExtra("id", 0), intent.getStringExtra("message").orEmpty())
    }
}

class NewsJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.Main).launch {
            val api = Api(BuildConfig.API_URL, SecureStore(applicationContext))
            if (api.user != null) {
                val seen = getSharedPreferences("lembretes", MODE_PRIVATE)
                val news = ProgressRepository(api).news(seen.getInt("ultima", 0))
                // Ids altos para não substituir os lembretes (1 e 2).
                news.takeLast(5).forEach { Reminders.show(applicationContext, 1000 + it.id, it.message) }
                news.lastOrNull()?.let { seen.edit().putInt("ultima", it.id).apply() }
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }
}
