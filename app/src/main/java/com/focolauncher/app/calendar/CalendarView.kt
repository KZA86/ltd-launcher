package com.focolauncher.app.calendar

import com.focolauncher.app.R
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.cardBackground
import com.focolauncher.app.ui.cardGradient
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.tinted
import com.focolauncher.app.ui.iconView
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import com.focolauncher.app.ui.sectionLabel
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor

/**
 * Calendário mês/semana com os eventos do Google Agenda (CalendarContract: sem login, sem internet).
 * Toque num dia: lista os eventos dele. Toque num evento: abre no Google Agenda. "+ evento": cria no Google Agenda.
 * Semana começa no domingo (padrão brasileiro).
 */
class CalendarView(
    context: Context,
    private val io: Executor,
    private val onRequestPermission: () -> Unit,
    private val onClose: () -> Unit,
) : LinearLayout(context) {

    private enum class Mode { MONTH, WEEK }

    private val ptBr = Locale.getDefault() // formata datas no idioma do aparelho
    private val zone get() = ZoneId.systemDefault()
    private var mode = Mode.MONTH
    private var anchor: LocalDate = LocalDate.now()   // mês/semana visível
    private var selected: LocalDate = LocalDate.now()
    private var byDay: Map<LocalDate, List<CalendarSource.Event>> = emptyMap()
    private var loadToken = 0

    private val title = context.label("", 18f, Palette.TEXT, Fonts.medium)
    private val monthTab = tab(context.getString(R.string.cal_month)) { mode = Mode.MONTH; reload() }
    private val weekTab = tab(context.getString(R.string.cal_week)) { mode = Mode.WEEK; anchor = selected; reload() }
    private val body = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(body)
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.BG)

        // Linha 1: ‹ título ›            ×
        val nav = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nav.addView(arrow(R.drawable.ic_chevron_left) { shift(-1) })
        nav.addView(title, lp(0, WRAP, 1f).apply { marginStart = context.dp(6) })
        nav.addView(arrow(R.drawable.ic_chevron_right) { shift(1) })
        nav.addView(context.iconView(R.drawable.ic_close, Palette.MUTED, 22).apply {
            contentDescription = context.getString(R.string.close)
            setOnClickListener { onClose() }
        }, lp(context.dp(44), context.dp(44)).apply { marginStart = context.dp(8) })
        addView(nav, lp(MATCH, WRAP))

        // Linha 2: MÊS | SEMANA       hoje   + evento
        val tabs = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        tabs.addView(monthTab)
        tabs.addView(weekTab, lp(WRAP, WRAP).apply { marginStart = context.dp(8) })
        tabs.addView(View(context), lp(0, 1, 1f))
        tabs.addView(context.label(context.getString(R.string.cal_today), 13f, Palette.ACCENT, Fonts.medium).apply {
            setPadding(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
            setOnClickListener { selected = LocalDate.now(); anchor = selected; reload() }
        })
        tabs.addView(context.label(context.getString(R.string.cal_new_event), 13f, Palette.ACCENT, Fonts.medium).apply {
            gravity = Gravity.CENTER_VERTICAL
            setCompoundDrawablesRelative(context.tinted(R.drawable.ic_add, Palette.ACCENT, 14), null, null, null)
            compoundDrawablePadding = context.dp(4)
            setPadding(context.dp(10), context.dp(8), 0, context.dp(8))
            setOnClickListener { newEvent() }
        })
        addView(tabs, lp(MATCH, WRAP).apply { topMargin = context.dp(4); bottomMargin = context.dp(10) })

        addView(scroll, lp(MATCH, 0, 1f))
    }

    // =====================================================================
    // Navegação
    // =====================================================================

    fun open() {
        selected = LocalDate.now(); anchor = selected
        reload()
    }

    /** -1 = anterior, +1 = próximo (mês ou semana). Também usado pelo gesto lateral. */
    fun shift(dir: Int) {
        anchor = if (mode == Mode.MONTH) anchor.plusMonths(dir.toLong()) else anchor.plusWeeks(dir.toLong())
        val now = LocalDate.now()
        selected = when {
            mode == Mode.WEEK -> anchor
            java.time.YearMonth.from(anchor) == java.time.YearMonth.from(now) -> now
            else -> anchor.withDayOfMonth(1)
        }
        reload()
    }

    fun isAtTop() = scroll.scrollY == 0

    // ---------- volume / botão de seleção ----------
    /** Vol↓/↑: dia seguinte/anterior (troca de mês ou semana quando precisa). */
    fun navMove(dir: Int) {
        selected = selected.plusDays(dir.toLong())
        val (from, to) = range()
        val outside = selected.isBefore(from) || !selected.isBefore(to) ||
            (mode == Mode.MONTH && selected.month != anchor.month)
        if (outside) { anchor = selected; reload() } else { renderHeader(); render() }
    }

    /** Botão de seleção: alterna entre mês e semana. */
    fun toggleMode() {
        mode = if (mode == Mode.MONTH) Mode.WEEK else Mode.MONTH
        anchor = selected
        reload()
    }

    private fun hasPermission() =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Intervalo visível: grade do mês (6 semanas) ou a semana. */
    private fun range(): Pair<LocalDate, LocalDate> = when (mode) {
        Mode.MONTH -> {
            val start = anchor.withDayOfMonth(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
            start to start.plusDays(42)
        }
        Mode.WEEK -> {
            val start = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
            start to start.plusDays(7)
        }
    }

    fun reload() {
        renderHeader()
        if (!hasPermission()) { renderNoPermission(); return }
        val (from, to) = range()
        val token = ++loadToken
        render() // desenha já com o que tem; eventos chegam em seguida
        io.execute {
            val fromMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
            val toMs = to.atStartOfDay(zone).toInstant().toEpochMilli()
            val result = runCatching { CalendarSource.events(context, fromMs, toMs, limit = 1000) }
            post {
                if (token != loadToken) return@post
                byDay = result.getOrDefault(emptyList()).let(::groupByDay)
                render()
            }
        }
    }

    /** Distribui cada evento pelos dias que ele ocupa (eventos de dia inteiro são gravados em UTC). */
    private fun groupByDay(events: List<CalendarSource.Event>): Map<LocalDate, List<CalendarSource.Event>> {
        val map = HashMap<LocalDate, MutableList<CalendarSource.Event>>()
        for (e in events) {
            val z = if (e.allDay) ZoneOffset.UTC else zone
            val first = Instant.ofEpochMilli(e.begin).atZone(z).toLocalDate()
            val last = Instant.ofEpochMilli(maxOf(e.begin, e.end - 1)).atZone(z).toLocalDate()
            var d = first
            var n = 0
            while (!d.isAfter(last) && n < 62) { map.getOrPut(d) { mutableListOf() } += e; d = d.plusDays(1); n++ }
        }
        map.values.forEach { list -> list.sortWith(compareBy({ !it.allDay }, { it.begin })) }
        return map
    }

    // =====================================================================
    // Desenho
    // =====================================================================

    private fun renderHeader() {
        title.text = when (mode) {
            Mode.MONTH -> SimpleDateFormat("MMMM yyyy", ptBr).format(toDate(anchor.withDayOfMonth(1))).cap()
            Mode.WEEK -> {
                val (from, to) = range()
                val f = SimpleDateFormat("d MMM", ptBr)
                "${f.format(toDate(from))} – ${f.format(toDate(to.minusDays(1)))}"
            }
        }
        styleTab(monthTab, mode == Mode.MONTH)
        styleTab(weekTab, mode == Mode.WEEK)
    }

    private fun renderNoPermission() {
        body.removeAllViews()
        body.addView(context.label(context.getString(R.string.cal_permission_text), 15f, Palette.MUTED))
        body.addView(context.label(context.getString(R.string.cal_permission_button), 15f, Palette.ACCENT, Fonts.medium).apply {
            setPadding(0, context.dp(16), 0, context.dp(16))
            setOnClickListener { onRequestPermission() }
        })
    }

    private fun render() {
        body.removeAllViews()
        if (mode == Mode.MONTH) renderMonth() else renderWeek()
    }

    private fun renderMonth() {
        val (start, _) = range()
        val today = LocalDate.now()
        // cabeçalho D S T Q Q S S
        val head = LinearLayout(context).apply { orientation = HORIZONTAL }
        com.focolauncher.app.home.HeatmapDialog.weekInitials().forEach {
            head.addView(context.label(it, 12f, Palette.MUTED).apply { gravity = Gravity.CENTER }, lp(0, WRAP, 1f))
        }
        body.addView(head, lp(MATCH, WRAP).apply { bottomMargin = context.dp(6) })

        for (w in 0 until 6) {
            val row = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (d in 0 until 7) {
                val day = start.plusDays((w * 7 + d).toLong())
                row.addView(dayCell(day, inMonth = day.month == anchor.month, today = day == today), lp(0, context.dp(48), 1f))
            }
            body.addView(row, lp(MATCH, WRAP))
        }

        body.addView(context.sectionLabel(dayTitle(selected)), lp(MATCH, WRAP).apply {
            topMargin = context.dp(18); bottomMargin = context.dp(8)
        })
        body.addView(eventList(byDay[selected].orEmpty(), emptyText = context.getString(R.string.cal_no_events)), lp(MATCH, WRAP))

        // dia sem eventos: mostra os próximos dias que têm (dentro do que já foi carregado), até 3
        if (byDay[selected].isNullOrEmpty()) {
            val next = byDay.keys.filter { it.isAfter(selected) }.sorted().take(3)
            if (next.isNotEmpty()) body.addView(context.sectionLabel(context.getString(R.string.cal_upcoming)).apply {
                setTextColor(Palette.ACCENT)
            }, lp(MATCH, WRAP).apply { topMargin = context.dp(22); bottomMargin = context.dp(4) })
            next.forEach { d ->
                body.addView(context.label(dayTitle(d), 13f, Palette.MUTED), lp(MATCH, WRAP).apply {
                    topMargin = context.dp(10); bottomMargin = context.dp(6)
                })
                body.addView(eventList(byDay[d].orEmpty(), emptyText = ""), lp(MATCH, WRAP))
            }
        }
    }

    private fun renderWeek() {
        val (start, _) = range()
        val today = LocalDate.now()
        for (i in 0 until 7) {
            val day = start.plusDays(i.toLong())
            val label = context.sectionLabel(dayTitle(day)).apply {
                if (day == today) setTextColor(Palette.ACCENT)
                if (day == selected) {
                    background = context.cardBackground(stroke = Palette.ACCENT, fill = Palette.ACCENT_SOFT, radiusDp = 8)
                    setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
                }
            }
            body.addView(label, lp(MATCH, WRAP).apply { topMargin = if (i == 0) 0 else context.dp(16); bottomMargin = context.dp(6) })
            body.addView(eventList(byDay[day].orEmpty(), emptyText = "—"), lp(MATCH, WRAP))
        }
    }

    private fun dayCell(day: LocalDate, inMonth: Boolean, today: Boolean): View {
        val count = byDay[day]?.size ?: 0
        val sb = SpannableStringBuilder(day.dayOfMonth.toString())
        sb.append("\n")
        val dots = when { count == 0 -> " "; count == 1 -> "•"; count == 2 -> "••"; else -> "•••" }
        val s = sb.length
        sb.append(dots)
        sb.setSpan(ForegroundColorSpan(Palette.ACCENT), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(RelativeSizeSpan(0.8f), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return TextView(context).apply {
            text = sb
            gravity = Gravity.CENTER
            textSize = 15f
            typeface = if (today) Fonts.medium else Fonts.regular
            setTextColor(
                when {
                    day == selected -> Palette.ON_ACCENT
                    today -> Palette.ACCENT
                    inMonth -> Palette.TEXT
                    else -> Palette.DIM
                }
            )
            if (day == selected) background = context.cardBackground(stroke = Palette.ACCENT, fill = Palette.ACCENT, radiusDp = 10)
            else if (today) background = context.cardBackground(stroke = Palette.ACCENT, fill = Palette.ACCENT_SOFT, radiusDp = 10)
            setOnClickListener {
                selected = day
                if (day.month != anchor.month) anchor = day
                renderHeader(); render()
            }
        }
    }

    private fun eventList(events: List<CalendarSource.Event>, emptyText: String): View {
        val box = LinearLayout(context).apply { orientation = VERTICAL }
        if (events.isEmpty()) {
            box.addView(context.label(emptyText, 14f, Palette.MUTED).apply { setPadding(context.dp(4), 0, 0, 0) })
            return box
        }
        val hour = SimpleDateFormat("HH:mm", ptBr)
        for (e in events) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = context.cardGradient()
                setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
                setOnClickListener { CalendarSource.open(context, e) }
            }
            row.addView(context.label(if (e.allDay) context.getString(R.string.cal_all_day) else hour.format(Date(e.begin)), 13f, Palette.ACCENT, Fonts.medium),
                lp(context.dp(72), WRAP))
            row.addView(context.label(e.title, 15f, Palette.TEXT).apply { maxLines = 2 }, lp(0, WRAP, 1f))
            box.addView(row, lp(MATCH, WRAP).apply { bottomMargin = context.dp(6) })
        }
        return box
    }

    /** Cria evento no Google Agenda (ou na agenda padrão) já no dia selecionado, 9h–10h. */
    private fun newEvent() {
        val begin = selected.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 60 * 60 * 1000)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val google = Intent(intent).setPackage("com.google.android.calendar")
        runCatching { context.startActivity(if (google.resolveActivity(context.packageManager) != null) google else intent) }
    }

    // ---------- auxiliares ----------
    private fun dayTitle(d: LocalDate) = SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(ptBr, "EEEEdMMMM"), ptBr).format(toDate(d)).cap()
    private fun String.cap() = replaceFirstChar { it.titlecase(ptBr) }
    private fun toDate(d: LocalDate) = Date.from(d.atStartOfDay(zone).toInstant())

    private fun arrow(icon: Int, onClick: () -> Unit) = context.iconView(icon, Palette.ACCENT, 24).apply {
        layoutParams = lp(context.dp(40), context.dp(44))
        setOnClickListener { onClick() }
    }

    private fun tab(t: String, onClick: () -> Unit) = context.label(t, 13f, Palette.MUTED, Fonts.medium).apply {
        setPadding(context.dp(12), context.dp(6), context.dp(12), context.dp(6))
        setOnClickListener { onClick() }
    }

    private fun styleTab(v: TextView, active: Boolean) {
        v.setTextColor(if (active) Palette.ON_ACCENT else Palette.MUTED)
        v.background = if (active) context.cardBackground(stroke = Palette.ACCENT, fill = Palette.ACCENT, radiusDp = 6)
        else context.cardBackground(stroke = Palette.BORDER, fill = Palette.CARD, radiusDp = 6)
    }
}
