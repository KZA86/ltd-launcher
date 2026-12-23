package com.focolauncher.app.home

import com.focolauncher.app.R
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.cardBackground
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Quanto do dia, do mês e do ano já passou — três barrinhas discretas, atualizadas a cada minuto. */
class ProgressRow(context: Context) : LinearLayout(context) {

    private data class Bar(val label: android.widget.TextView, val fill: View, val rest: View)
    private val names = listOf(R.string.progress_day, R.string.progress_month, R.string.progress_year).map { context.getString(it) }
    private val bars = names.map { name -> make(name) }

    init {
        orientation = HORIZONTAL
        bars.forEachIndexed { i, b ->
            val col = LinearLayout(context).apply { orientation = VERTICAL }
            col.addView(b.label, lp(MATCH, WRAP))
            val track = LinearLayout(context).apply {
                orientation = HORIZONTAL
                background = context.cardBackground(stroke = Palette.BORDER, fill = Palette.BORDER, radiusDp = 2)
            }
            track.addView(b.fill, lp(0, MATCH, 0f))
            track.addView(b.rest, lp(0, MATCH, 1f))
            col.addView(track, lp(MATCH, context.dp(3)).apply { topMargin = context.dp(5) })
            addView(col, lp(0, WRAP, 1f).apply { if (i > 0) marginStart = context.dp(14) })
        }
        update()
    }

    private fun make(name: String) = Bar(
        context.label(name, 10f, Palette.MUTED, Fonts.mono).apply { letterSpacing = 0.1f },
        View(context).apply { background = context.cardBackground(stroke = Palette.ACCENT, fill = Palette.ACCENT, radiusDp = 2) },
        View(context),
    )

    fun update() {
        val now = LocalDateTime.now()
        val day = now.toLocalDate().atStartOfDay()
        val month = day.withDayOfMonth(1)
        val year = day.withDayOfYear(1)
        val fr = listOf(
            frac(day, day.plusDays(1), now),
            frac(month, month.plusMonths(1), now),
            frac(year, year.plusYears(1), now),
        )
        names.forEachIndexed { i, n ->
            val f = fr[i]
            bars[i].label.text = "$n ${(f * 100).toInt()}%"
            (bars[i].fill.layoutParams as LayoutParams).weight = f
            (bars[i].rest.layoutParams as LayoutParams).weight = 1f - f
            bars[i].fill.requestLayout()
        }
    }

    private fun frac(a: LocalDateTime, b: LocalDateTime, now: LocalDateTime): Float =
        (ChronoUnit.SECONDS.between(a, now).toFloat() / ChronoUnit.SECONDS.between(a, b)).coerceIn(0f, 1f)
}
