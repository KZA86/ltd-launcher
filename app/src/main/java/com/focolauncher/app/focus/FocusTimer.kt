package com.focolauncher.app.focus

import com.focolauncher.app.R
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.focolauncher.app.MainActivity
import com.focolauncher.app.data.Db
import com.focolauncher.app.data.TaskStore

/**
 * Pomodoro opcional, sessão por sessão. Nada roda em segundo plano durante a sessão:
 * um alarme do sistema acorda o FocusReceiver no fim, que grava os minutos e avisa.
 * A notificação em andamento usa o cronômetro do próprio Android (contagem regressiva, custo zero).
 */
object FocusTimer {

    enum class Phase { FOCUS, BREAK }

    data class Session(val taskId: Long?, val title: String, val phase: Phase, val start: Long, val end: Long) {
        val minutes get() = ((end - start) / 60_000).toInt()
    }

    /** Última sessão concluída (para oferecer a próxima, opcionalmente). */
    data class Finished(val taskId: Long?, val title: String, val phase: Phase)

    const val FOCUS_MIN = 25
    const val BREAK_MIN = 5

    private const val CH_RUNNING = "foco_andamento"
    private const val CH_DONE = "foco_fim"
    private const val NOTIF_ID = 25
    const val ACTION_END = "com.focolauncher.app.FOCUS_END"
    const val ACTION_STOP = "com.focolauncher.app.FOCUS_STOP"

    /** Avisa a tela (se aberta) que o estado mudou. */
    var listener: (() -> Unit)? = null

    private fun prefs(c: Context) = c.getSharedPreferences("focus", Context.MODE_PRIVATE)

    fun current(c: Context): Session? {
        val p = prefs(c)
        val end = p.getLong("end", 0)
        if (end == 0L) return null
        return Session(
            p.getLong("task", -1).takeIf { it >= 0 }, p.getString("title", "") ?: "",
            Phase.valueOf(p.getString("phase", "FOCUS")!!), p.getLong("start", 0), end,
        )
    }

    fun lastFinished(c: Context): Finished? {
        val p = prefs(c)
        val title = p.getString("done_title", null) ?: return null
        return Finished(p.getLong("done_task", -1).takeIf { it >= 0 }, title, Phase.valueOf(p.getString("done_phase", "FOCUS")!!))
    }

    fun dismissFinished(c: Context) {
        prefs(c).edit().remove("done_title").remove("done_task").remove("done_phase").apply()
        listener?.invoke()
    }

    fun start(c: Context, taskId: Long?, title: String, minutes: Int, phase: Phase) {
        val now = System.currentTimeMillis()
        val end = now + minutes * 60_000L
        prefs(c).edit()
            .putLong("task", taskId ?: -1).putString("title", title).putString("phase", phase.name)
            .putLong("start", now).putLong("end", end)
            .remove("done_title").remove("done_task").remove("done_phase")
            .apply()
        scheduleEnd(c, end)
        showRunning(c, title, phase, end)
        listener?.invoke()
    }

    /** Parar antes do fim: grava os minutos já focados (se ≥ 1) e não oferece a próxima sessão. */
    fun stop(c: Context) {
        val s = current(c) ?: return
        clear(c)
        cancelAlarm(c)
        nm(c).cancel(NOTIF_ID)
        val done = ((System.currentTimeMillis() - s.start) / 60_000).toInt()
        if (s.phase == Phase.FOCUS && done >= 1) record(c, s.taskId, done)
        listener?.invoke()
    }

    /** Chamado pelo alarme no fim da sessão. */
    fun finish(c: Context) {
        val s = current(c) ?: return
        clear(c)
        prefs(c).edit().putString("done_title", s.title).putLong("done_task", s.taskId ?: -1)
            .putString("done_phase", s.phase.name).apply()
        if (s.phase == Phase.FOCUS) record(c, s.taskId, s.minutes)
        showDone(c, s)
        listener?.invoke()
    }

    private fun clear(c: Context) = prefs(c).edit().remove("end").remove("start").remove("task").remove("title").remove("phase").apply()

    private fun record(c: Context, taskId: Long?, minutes: Int) {
        Thread { runCatching { TaskStore(Db(c.applicationContext)).addFocus(taskId, minutes, System.currentTimeMillis()) } }.start()
    }

    // ---------- alarme ----------
    private fun endIntent(c: Context) = PendingIntent.getBroadcast(
        c, 1, Intent(c, FocusReceiver::class.java).setAction(ACTION_END),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun scheduleEnd(c: Context, end: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        val exactOk = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exactOk) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, endIntent(c))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, endIntent(c)) // pode atrasar alguns minutos
    }

    private fun cancelAlarm(c: Context) = c.getSystemService(AlarmManager::class.java).cancel(endIntent(c))

    // ---------- notificações ----------
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    private fun channels(c: Context) {
        val m = nm(c)
        if (m.getNotificationChannel(CH_RUNNING) == null) m.createNotificationChannel(
            NotificationChannel(CH_RUNNING, c.getString(R.string.focus_ch_running), NotificationManager.IMPORTANCE_LOW)
        )
        if (m.getNotificationChannel(CH_DONE) == null) m.createNotificationChannel(
            NotificationChannel(CH_DONE, c.getString(R.string.focus_ch_done), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) }
        )
    }

    private fun openApp(c: Context) = PendingIntent.getActivity(
        c, 2, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun showRunning(c: Context, title: String, phase: Phase, end: Long) {
        channels(c)
        val stop = PendingIntent.getBroadcast(
            c, 3, Intent(c, FocusReceiver::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(c, CH_RUNNING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (phase == Phase.FOCUS) c.getString(R.string.focus_notif_title, title) else c.getString(R.string.focus_notif_break))
            .setContentText(c.getString(if (phase == Phase.FOCUS) R.string.focus_notif_text else R.string.focus_notif_break_text))
            .setUsesChronometer(true).setChronometerCountDown(true).setWhen(end).setShowWhen(true)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(openApp(c))
            .addAction(Notification.Action.Builder(null, c.getString(R.string.focus_notif_stop), stop).build())
            .build()
        runCatching { nm(c).notify(NOTIF_ID, n) }
    }

    private fun showDone(c: Context, s: Session) {
        channels(c)
        val n = Notification.Builder(c, CH_DONE)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (s.phase == Phase.FOCUS) c.getString(R.string.focus_notif_done_title, s.minutes) else c.getString(R.string.focus_break_done))
            .setContentText(if (s.phase == Phase.FOCUS) c.getString(R.string.focus_notif_done_text, s.title, BREAK_MIN) else c.getString(R.string.focus_notif_break_over))
            .setAutoCancel(true)
            .setContentIntent(openApp(c))
            .build()
        runCatching { nm(c).notify(NOTIF_ID, n) }
    }
}

/** Recebe o fim da sessão (alarme) e o botão "Parar" da notificação. */
class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            FocusTimer.ACTION_END -> FocusTimer.finish(context)
            FocusTimer.ACTION_STOP -> FocusTimer.stop(context)
        }
    }
}
