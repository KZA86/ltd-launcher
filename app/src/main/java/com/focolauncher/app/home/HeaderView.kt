package com.focolauncher.app.home

import com.focolauncher.app.R
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.Gravity
import android.widget.LinearLayout
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.cardGradient
import com.focolauncher.app.ui.lift
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.iconView
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Uma linha só: relógio à esquerda; data (abre o calendário) e saudação ao lado; ajustes no fim.
 * ROM/RAM/BAT ficam em StatusIndicators.
 * Sem polling: ACTION_TIME_TICK (1x por minuto), registrado só com a home visível.
 */
class HeaderView(context: Context, private val classic: Boolean = false) : LinearLayout(context) {

    private val locale = Locale.getDefault() // idioma do aparelho
    private val timeFmt = SimpleDateFormat("HH:mm", locale)
    private val dateFmt = SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale)

    private val clock = if (classic) context.label("", 68f, Palette.TEXT, Fonts.thin).apply { letterSpacing = -0.03f }
        else context.label("", 44f, Palette.TEXT, Fonts.light).apply { letterSpacing = -0.02f }
    private val date = context.label("", 16f, Palette.TEXT, Fonts.medium)
    private val greeting = context.label("", 13f, Palette.MUTED)

    // folhinha do cabeçalho clássico (opção em Configurações)
    private val weekday = context.label("", 10f, Palette.ON_ACCENT, Fonts.medium).apply { gravity = Gravity.CENTER; letterSpacing = 0.12f }
    private val dayNum = context.label("", 30f, Palette.TEXT, Fonts.light).apply { gravity = Gravity.CENTER }
    private val month = context.label("", 10f, Palette.MUTED, Fonts.medium).apply { gravity = Gravity.CENTER; letterSpacing = 0.12f }

    private var registered = false

    /** Chamado a cada minuto (e ao voltar para a home): virada do dia, RAM, metas que expiram. */
    var onTick: (() -> Unit)? = null

    /** Toque na data abre o calendário. */
    var onDateClick: (() -> Unit)? = null

    /** Toque no ícone de ajustes abre as Configurações. */
    var onSettingsClick: (() -> Unit)? = null

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = updateClock()
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        // tocar nas horas abre o app de relógio (alarmes) do aparelho
        clock.setOnClickListener {
            runCatching {
                context.startActivity(android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        val settings = context.iconView(R.drawable.ic_tune, if (classic) Palette.ACCENT else Palette.MUTED, if (classic) 18 else 20).apply {
            contentDescription = context.getString(R.string.settings_title)
            setOnClickListener { onSettingsClick?.invoke() }
        }
        if (classic) buildClassic(settings) else buildCompact(settings)
    }

    /** Uma linha: relógio · data e saudação (abre o calendário) · ajustes. */
    private fun buildCompact(settings: android.view.View) {
        addView(clock, lp(WRAP, WRAP))
        val mid = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(context.dp(14), context.dp(6), context.dp(8), context.dp(6))
            setOnClickListener { onDateClick?.invoke() }
        }
        mid.addView(date, lp(WRAP, WRAP))
        mid.addView(greeting, lp(WRAP, WRAP).apply { topMargin = context.dp(3) })
        addView(mid, lp(0, WRAP, 1f))
        addView(settings, lp(context.dp(44), context.dp(44)))
    }

    /** Clássico: relógio grande e saudação à esquerda; folhinha do dia à direita (abre o calendário). */
    private fun buildClassic(settings: android.view.View) {
        val left = LinearLayout(context).apply { orientation = VERTICAL }
        left.addView(clock, lp(WRAP, WRAP))
        val greetRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        greetRow.addView(greeting, lp(WRAP, WRAP))
        greetRow.addView(settings, lp(context.dp(40), context.dp(32)))
        left.addView(greetRow, lp(WRAP, WRAP).apply { topMargin = context.dp(4); marginStart = context.dp(4) })
        addView(left, lp(0, WRAP, 1f))

        val tile = LinearLayout(context).apply {
            orientation = VERTICAL
            background = context.cardGradient(radiusDp = 14)
            clipToOutline = true
            lift()
            setOnClickListener { onDateClick?.invoke() }
        }
        tile.addView(weekday.apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Palette.ACCENT)
                val r = context.dp(13).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(context.dp(6), context.dp(5), context.dp(6), context.dp(5))
        }, lp(LayoutParams.MATCH_PARENT, WRAP))
        tile.addView(dayNum, lp(LayoutParams.MATCH_PARENT, WRAP).apply { topMargin = context.dp(6) })
        tile.addView(month, lp(LayoutParams.MATCH_PARENT, WRAP).apply { topMargin = context.dp(2); bottomMargin = context.dp(8) })
        addView(tile, lp(context.dp(84), WRAP))
    }

    fun start() {
        updateClock()
        if (registered) return
        registered = true
        context.registerReceiver(tick, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
    }

    fun stop() {
        if (!registered) return
        registered = false
        runCatching { context.unregisterReceiver(tick) }
    }

    private fun updateClock() {
        val now = Date()
        clock.text = timeFmt.format(now)
        date.text = dateFmt.format(now).replaceFirstChar { it.titlecase(locale) }
        if (classic) {
            weekday.text = SimpleDateFormat("EEEE", locale).format(now).substringBefore('-').uppercase(locale)
            dayNum.text = SimpleDateFormat("d", locale).format(now)
            month.text = SimpleDateFormat("MMM yyyy", locale).format(now).replace(".", "").uppercase(locale)
        }
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        greeting.text = context.getString(when (h) {
            in 0..4 -> R.string.greet_night
            in 5..11 -> R.string.greet_morning
            in 12..17 -> R.string.greet_afternoon
            else -> R.string.greet_evening
        })
        onTick?.invoke()
    }
}
