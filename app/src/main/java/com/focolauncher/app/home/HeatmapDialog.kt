package com.focolauncher.app.home

import com.focolauncher.app.R
import android.app.AlertDialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.focolauncher.app.data.Heatmap
import com.focolauncher.app.data.Streak
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import java.time.LocalDate

/** Histórico de uma meta diária em quadradinhos (16 semanas), com sequência atual, recorde e total. */
object HeatmapDialog {

    private const val WEEKS = 16

    /** Iniciais dos dias (domingo primeiro) no idioma do aparelho. */
    fun weekInitials(): List<String> = listOf(
        java.time.DayOfWeek.SUNDAY, java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.TUESDAY, java.time.DayOfWeek.WEDNESDAY,
        java.time.DayOfWeek.THURSDAY, java.time.DayOfWeek.FRIDAY, java.time.DayOfWeek.SATURDAY,
    ).map { it.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()) }

    fun show(context: Context, title: String, days: Set<Long>, today: LocalDate) {
        val t = today.toEpochDay()
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(22), context.dp(8), context.dp(22), context.dp(4))
        }
        box.addView(context.label(
            context.getString(R.string.heat_stats, Streak.current(days, t), Streak.best(days), days.size),
            13f, Palette.MUTED, Fonts.mono
        ), lp(MATCH, WRAP).apply { bottomMargin = context.dp(14) })

        val grid = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val cell = context.dp(14)
        val gap = context.dp(3)
        // rótulos D..S à esquerda
        val labels = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        weekInitials().forEach {
            labels.addView(context.label(it, 9f, Palette.DIM, Fonts.mono).apply { gravity = android.view.Gravity.CENTER },
                lp(cell, cell).apply { bottomMargin = gap })
        }
        grid.addView(labels, lp(WRAP, WRAP).apply { marginEnd = gap })
        for (week in Heatmap.grid(today, WEEKS)) {
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            for (day in week) {
                col.addView(View(context).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = context.dp(3).toFloat()
                        when {
                            day == null -> setColor(0)
                            day.toEpochDay() in days -> setColor(Palette.ACCENT)
                            else -> setColor(Palette.BORDER)
                        }
                        if (day == today) setStroke(context.dp(1), Palette.TEXT)
                    }
                }, lp(cell, cell).apply { bottomMargin = gap })
            }
            grid.addView(col, lp(WRAP, WRAP).apply { marginEnd = gap })
        }
        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(grid)
            post { fullScroll(View.FOCUS_RIGHT) } // mostra as semanas mais recentes
        }
        box.addView(scroll, lp(MATCH, WRAP))
        box.addView(context.label(context.getString(R.string.heat_legend, WEEKS), 11f, Palette.DIM, Fonts.mono),
            lp(MATCH, WRAP).apply { topMargin = context.dp(8) })

        AlertDialog.Builder(context).setTitle(title).setView(box).setPositiveButton(context.getString(R.string.close), null).show()
    }
}
