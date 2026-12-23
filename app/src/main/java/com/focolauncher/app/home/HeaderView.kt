package com.focolauncher.app.home

import com.focolauncher.app.R
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.cardGradient
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.lift
import com.focolauncher.app.ui.iconView
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Relógio grande + saudação à esquerda; "folhinha" de calendário à direita (dia da semana / data),
 * que abre a agenda ao toque. ROM/RAM/BAT ficam em StatusIndicators.
 * Sem polling: ACTION_TIME_TICK (1x por minuto), registrado só com a home visível.
 */
class HeaderView(context: Context) : LinearLayout(context) {

    private val ptBr = Locale.getDefault() // idioma do aparelho
    private val timeFmt = SimpleDateFormat("HH:mm", ptBr)

    private val clock = context.label("", 68f, Palette.TEXT, Fonts.thin).apply { letterSpacing = -0.03f }
    private val greeting = context.label("", 13f, Palette.MUTED, Fonts.mono).apply { letterSpacing = 0.06f }

    // folhinha
    private val weekday = context.label("", 10f, Palette.ON_ACCENT, Fonts.medium).apply {
        gravity = Gravity.CENTER; letterSpacing = 0.12f
    }
    private val dayNum = context.label("", 30f, Palette.TEXT, Fonts.light).apply { gravity = Gravity.CENTER }
    private val month = context.label("", 10f, Palette.MUTED, Fonts.mono).apply { gravity = Gravity.CENTER; letterSpacing = 0.12f }

    private var registered = false

    /** Chamado a cada minuto (e ao voltar para a home): virada do dia, RAM, metas que expiram. */
    var onTick: (() -> Unit)? = null

    /** Toque na folhinha abre o calendário. */
    var onDateClick: (() -> Unit)? = null

    /** Toque na engrenagem abre as Configurações. */
    var onSettingsClick: (() -> Unit)? = null

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = updateClock()
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL

        val left = LinearLayout(context).apply { orientation = VERTICAL }
        left.addView(clock, lp(WRAP, WRAP))
        // tocar nas horas abre o app de relógio (alarmes) do aparelho
        clock.setOnClickListener {
            runCatching {
                context.startActivity(android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        val greetRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        greetRow.addView(greeting, lp(WRAP, WRAP))
        greetRow.addView(context.iconView(R.drawable.ic_tune, Palette.ACCENT, 18).apply {
            contentDescription = context.getString(R.string.settings_title)
            setOnClickListener { onSettingsClick?.invoke() }
        }, lp(context.dp(40), context.dp(32)))
        left.addView(greetRow, lp(WRAP, WRAP).apply { topMargin = context.dp(4); marginStart = context.dp(4) })
        addView(left, lp(0, WRAP, 1f))

        val tile = LinearLayout(context).apply {
            orientation = VERTICAL
            background = context.cardGradient(radiusDp = 14)
            clipToOutline = true
            lift()
            setOnClickListener { onDateClick?.invoke() }
        }
        // faixa roxa com o dia da semana
        tile.addView(weekday.apply {
            background = GradientDrawable().apply {
                setColor(Palette.ACCENT)
                val r = context.dp(13).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(context.dp(6), context.dp(5), context.dp(6), context.dp(5))
        }, lp(MATCH, WRAP))
        tile.addView(dayNum, lp(MATCH, WRAP).apply { topMargin = context.dp(6) })
        tile.addView(month, lp(MATCH, WRAP).apply { topMargin = context.dp(2); bottomMargin = context.dp(8) })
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
        weekday.text = SimpleDateFormat("EEEE", ptBr).format(now).substringBefore('-').uppercase(ptBr)
        dayNum.text = SimpleDateFormat("d", ptBr).format(now)
        month.text = SimpleDateFormat("MMM yyyy", ptBr).format(now).replace(".", "").uppercase(ptBr)
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        greeting.text = when (h) {
            in 5..11 -> context.getString(R.string.greet_morning)
            in 12..17 -> context.getString(R.string.greet_afternoon)
            else -> context.getString(R.string.greet_evening)
        }
        onTick?.invoke()
    }
}
