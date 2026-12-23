package com.focolauncher.app.home

import com.focolauncher.app.R
import android.content.Context
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Chronometer
import android.widget.LinearLayout
import android.widget.TextView
import com.focolauncher.app.focus.FocusTimer
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.card
import com.focolauncher.app.ui.cardBackground
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.tinted
import com.focolauncher.app.ui.iconView
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import com.focolauncher.app.ui.sectionLabel

/**
 * Cartão do timer de foco na home. Aparece só quando há sessão em andamento ou acabou de terminar
 * (aí oferece, opcionalmente, a pausa ou outra sessão). Contagem pelo Chronometer do Android.
 */
class FocusCard(
    context: Context,
    private val onStart: (taskId: Long?, title: String, minutes: Int, phase: FocusTimer.Phase) -> Unit,
    private val onStop: () -> Unit,
    private val onDismiss: () -> Unit,
    private val onTimeUp: () -> Unit,
) : LinearLayout(context) {

    init { orientation = VERTICAL; visibility = GONE }

    fun bind(session: FocusTimer.Session?, finished: FocusTimer.Finished?, minutesToday: Int) {
        removeAllViews()
        if (session == null && finished == null) { visibility = GONE; return }
        visibility = VISIBLE
        addView(context.sectionLabel(context.getString(if (session?.phase == FocusTimer.Phase.BREAK) R.string.break_section else R.string.focus_section)),
            lp(MATCH, WRAP).apply { bottomMargin = context.dp(8) })
        val box = context.card()
        if (session != null) running(box, session) else done(box, finished!!)
        if (minutesToday > 0) box.addView(
            context.label(context.getString(R.string.focus_today_total, minutesToday), 11f, Palette.MUTED, Fonts.mono),
            lp(MATCH, WRAP).apply { topMargin = context.dp(10) }
        )
        addView(box, lp(MATCH, WRAP))
    }

    private fun running(box: LinearLayout, s: FocusTimer.Session) {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val left = LinearLayout(context).apply { orientation = VERTICAL }
        left.addView(context.label(if (s.phase == FocusTimer.Phase.FOCUS) s.title else context.getString(R.string.focus_break_of, s.minutes), 15f, Palette.TEXT, Fonts.medium))
        val chrono = Chronometer(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            typeface = Fonts.thin
            setTextColor(Palette.ACCENT)
            isCountDown = true
            base = SystemClock.elapsedRealtime() + (s.end - System.currentTimeMillis())
            setOnChronometerTickListener { c -> if (c.base - SystemClock.elapsedRealtime() <= 0) { c.stop(); onTimeUp() } }
            start()
        }
        left.addView(chrono, lp(WRAP, WRAP).apply { topMargin = context.dp(2) })
        row.addView(left, lp(0, WRAP, 1f))
        row.addView(pill(context.getString(R.string.focus_stop), R.drawable.ic_stop) { onStop() })
        box.addView(row, lp(MATCH, WRAP))
    }

    private fun done(box: LinearLayout, f: FocusTimer.Finished) {
        box.addView(context.label(
            if (f.phase == FocusTimer.Phase.FOCUS) context.getString(R.string.focus_done, f.title) else context.getString(R.string.focus_break_done),
            15f, Palette.TEXT, Fonts.medium
        ))
        val actions = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (f.phase == FocusTimer.Phase.FOCUS)
            actions.addView(pill(context.getString(R.string.focus_offer_break, FocusTimer.BREAK_MIN)) { onStart(f.taskId, f.title, FocusTimer.BREAK_MIN, FocusTimer.Phase.BREAK) })
        actions.addView(pill(context.getString(R.string.focus_offer_focus, FocusTimer.FOCUS_MIN), R.drawable.ic_play) { onStart(f.taskId, f.title, FocusTimer.FOCUS_MIN, FocusTimer.Phase.FOCUS) },
            lp(WRAP, WRAP).apply { marginStart = context.dp(8) })
        actions.addView(View(context), lp(0, 1, 1f))
        actions.addView(context.iconView(R.drawable.ic_close, Palette.MUTED, 20).apply {
            contentDescription = context.getString(R.string.close)
            setOnClickListener { onDismiss() }
        }, lp(context.dp(40), context.dp(40)))
        box.addView(actions, lp(MATCH, WRAP).apply { topMargin = context.dp(10) })
    }

    private fun pill(t: String, icon: Int? = null, onClick: () -> Unit): TextView = context.label(t, 13f, Palette.ACCENT, Fonts.medium).apply {
        background = context.cardBackground(stroke = Palette.ACCENT, fill = Palette.ACCENT_SOFT, radiusDp = 20)
        setPadding(context.dp(14), context.dp(8), context.dp(14), context.dp(8))
        gravity = android.view.Gravity.CENTER_VERTICAL
        if (icon != null) {
            setCompoundDrawablesRelative(context.tinted(icon, Palette.ACCENT, 14), null, null, null)
            compoundDrawablePadding = context.dp(6)
        }
        setOnClickListener { onClick() }
    }
}
