package com.focolauncher.app.review

import com.focolauncher.app.R
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focolauncher.app.MainActivity
import com.focolauncher.app.data.DayClock
import com.focolauncher.app.data.Db
import com.focolauncher.app.data.TaskStore
import java.time.LocalDate
import java.time.ZoneId

/**
 * Aviso das revisões: um único alarme do sistema, às 9h do próximo dia com revisão pendente.
 * Ao tocar, avisa quantas revisões há e agenda o próximo. Sem nada rodando no meio tempo.
 */
object ReviewAlarm {
    private const val HOUR = 9
    private const val CHANNEL = "revisoes"
    private const val NOTIF_ID = 77

    /** Recalcula o próximo aviso. Chamar fora da thread principal (lê o banco). */
    fun schedule(c: Context, store: TaskStore = TaskStore(Db(c.applicationContext))) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = DayClock.logicalDay(now)
        val todayAt9 = today.atTime(HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        // se ainda não passou das 9h de hoje, hoje conta; senão, a partir de amanhã
        val from = if (now < todayAt9) today else today.plusDays(1)
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = intent(c)
        val next = store.nextReviewDay(from.toEpochDay())
        if (next == null) { am.cancel(pi); return }
        val at = LocalDate.ofEpochDay(next).atTime(HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) // horário aproximado basta para "revise hoje"
    }

    private fun intent(c: Context) = PendingIntent.getBroadcast(
        c, 7, Intent(c, ReviewReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun notifyDue(c: Context, count: Int) {
        if (count <= 0) return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.review_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            c, 8, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(c.resources.getQuantityString(R.plurals.review_due_title, count, count))
            .setContentText(c.getString(R.string.review_due_text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
    }
}

/** Alarme das 9h e religamento do aparelho (alarmes somem ao reiniciar). */
class ReviewReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            runCatching {
                val store = TaskStore(Db(context.applicationContext))
                if (intent.action != Intent.ACTION_BOOT_COMPLETED) {
                    val today = DayClock.logicalDay(System.currentTimeMillis()).toEpochDay()
                    ReviewAlarm.notifyDue(context, store.pendingReviewsUntil(today))
                }
                ReviewAlarm.schedule(context, store)
            }
            pending.finish()
        }.start()
    }
}
