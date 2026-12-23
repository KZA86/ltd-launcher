package com.focolauncher.app.calendar

import com.focolauncher.app.R
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract

/**
 * Leitura do Google Agenda pelo CalendarContract (testada na fase 0 no Moto One Fusion).
 * A tela de calendário usa isto na fase 5.
 */
object CalendarSource {

    data class Event(
        val id: Long, val title: String, val begin: Long, val end: Long,
        val allDay: Boolean, val calendar: String,
    )

    private const val GOOGLE_CALENDAR = "com.google.android.calendar"

    fun events(context: Context, from: Long, to: Long, limit: Int = 200): List<Event> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val out = mutableListOf<Event>()
        context.contentResolver.query(
            uri,
            arrayOf(
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            ),
            "${CalendarContract.Instances.VISIBLE} = 1",
            null,
            "${CalendarContract.Instances.BEGIN} ASC"
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                out += Event(
                    id = c.getLong(0),
                    title = c.getString(1) ?: context.getString(R.string.cal_untitled),
                    begin = c.getLong(2),
                    end = c.getLong(3),
                    allDay = c.getInt(4) == 1,
                    calendar = c.getString(5) ?: "",
                )
            }
        }
        return out
    }

    /** Abre no Google Agenda quando instalado; senão no app de agenda padrão (ex.: Samsung Calendar). */
    fun open(context: Context, ev: Event): Boolean {
        val intent = Intent(
            Intent.ACTION_VIEW,
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ev.id)
        ).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, ev.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, ev.end)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val google = Intent(intent).setPackage(GOOGLE_CALENDAR)
        val target = if (google.resolveActivity(context.packageManager) != null) google else intent
        return runCatching { context.startActivity(target) }.isSuccess
    }
}
