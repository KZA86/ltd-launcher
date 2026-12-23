package com.focolauncher.app.home

import com.focolauncher.app.R
import android.content.Context
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.focolauncher.app.data.Kind
import com.focolauncher.app.data.TaskState
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.card
import com.focolauncher.app.ui.checkBox
import com.focolauncher.app.ui.cardBackground
import com.focolauncher.app.ui.cardGradient
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.tinted
import com.focolauncher.app.ui.iconView
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import com.focolauncher.app.ui.sectionLabel

/**
 * Lista da home: HOJE (tarefas do dia), METAS DIÁRIAS (com 🔥 streak) e METAS DO MÊS (com barra).
 * O cursor do volume percorre todas as linhas na ordem em que aparecem.
 */
class TodayView(
    context: Context,
    private val onToggle: (TaskState) -> Unit,
    private val onAdd: () -> Unit,
    private val onLongPress: (TaskState, View) -> Unit,
    private val onFocus: (TaskState) -> Unit,
) : LinearLayout(context) {

    private var items: List<TaskState> = emptyList()
    private var cursor = 0
    var navMode = false
        set(value) { field = value; render() }

    init { orientation = VERTICAL }

    /** Tarefa que acabou de ser marcada (toque ou volume): o ✓ dela anima no próximo desenho. */
    var animateNext: Long? = null

    fun setData(list: List<TaskState>) {
        // ordem de exibição = ordem do cursor: prioridades primeiro, depois cada tipo
        val reviews = list.filter { it.reviewInfo != null }
        val rest = list.filterNot { it.task.pinned || it.reviewInfo != null }
        items = list.filter { it.task.pinned && it.reviewInfo == null } + reviews +
            rest.filter { it.task.kind == Kind.ONCE } +
            rest.filter { it.task.kind == Kind.DAILY } +
            rest.filter { it.task.kind == Kind.MONTHLY }
        cursor = cursor.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        render()
    }

    fun hasItems() = items.isNotEmpty()

    fun move(delta: Int) {
        if (items.isEmpty()) return
        cursor = (cursor + delta + items.size) % items.size
        render()
    }

    fun current(): TaskState? = items.getOrNull(cursor)

    private fun render() {
        removeAllViews()
        val groups: List<Pair<(TaskState) -> Boolean, Int>> = listOf(
            { s: TaskState -> s.task.pinned && s.reviewInfo == null } to R.string.sec_priorities,
            { s: TaskState -> s.reviewInfo != null } to R.string.sec_reviews,
            { s: TaskState -> !s.task.pinned && s.reviewInfo == null && s.task.kind == Kind.ONCE } to R.string.sec_today,
            { s: TaskState -> !s.task.pinned && s.task.kind == Kind.DAILY } to R.string.sec_daily,
            { s: TaskState -> !s.task.pinned && s.task.kind == Kind.MONTHLY } to R.string.sec_monthly,
        )
        var first = true
        for ((match, title) in groups) {
            val group = items.withIndex().filter { match(it.value) }
            if (group.isEmpty()) continue
            addView(context.sectionLabel(context.getString(title)), lp(MATCH, WRAP).apply {
                topMargin = if (first) 0 else context.dp(24); bottomMargin = context.dp(4); marginStart = context.dp(4)
            })
            first = false
            // só as prioridades ganham cartão; o resto fica solto, separado pelo espaço
            val box = if (title == R.string.sec_priorities) context.card().apply {
                setPadding(context.dp(6), context.dp(4), context.dp(6), context.dp(4))
                background = context.cardGradient(stroke = Palette.ACCENT)
            } else LinearLayout(context).apply { orientation = VERTICAL; setPadding(context.dp(6), 0, context.dp(6), 0) }
            group.forEach { (i, s) -> box.addView(row(s, navMode && i == cursor), lp(MATCH, WRAP)) }
            addView(box, lp(MATCH, WRAP))
        }

        if (items.isEmpty()) {
            addView(context.sectionLabel(context.getString(R.string.sec_today)), lp(MATCH, WRAP).apply { bottomMargin = context.dp(8) })
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(context.dp(20), context.dp(22), context.dp(20), context.dp(22))
                // o relógio do logo, discreto, como ilustração
                addView(android.widget.ImageView(context).apply {
                    setImageResource(R.drawable.ic_launcher_foreground)
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(context.getColor(R.color.ic_launcher_bg))
                    }
                    alpha = 0.9f
                }, lp(context.dp(88), context.dp(88)))
                addView(context.label(context.getString(R.string.empty_title), 16f, Palette.TEXT, Fonts.medium).apply { gravity = Gravity.CENTER },
                    lp(MATCH, WRAP).apply { topMargin = context.dp(14) })
                addView(context.label(context.getString(R.string.empty_hint), 13f, Palette.MUTED).apply { gravity = Gravity.CENTER },
                    lp(MATCH, WRAP).apply { topMargin = context.dp(6) })
            }, lp(MATCH, WRAP))
        }

        // + adicionar  ·  dica do volume
        val footer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(4), context.dp(12), context.dp(4), 0)
        }
        footer.addView(context.label(context.getString(R.string.add), 13f, Palette.ACCENT, Fonts.medium).apply {
            gravity = Gravity.CENTER_VERTICAL
            setCompoundDrawablesRelative(context.tinted(R.drawable.ic_add, Palette.ACCENT, 16), null, null, null)
            compoundDrawablePadding = context.dp(6)
            background = context.cardBackground(stroke = Palette.ACCENT, fill = Palette.ACCENT_SOFT, radiusDp = 20)
            setPadding(context.dp(14), context.dp(8), context.dp(14), context.dp(8))
            setOnClickListener { onAdd() }
        })
        footer.addView(View(context), lp(0, 1, 1f))
        footer.addView(
            context.label(
                context.getString(if (navMode) R.string.vol_on else R.string.vol_off),
                12f, if (navMode) Palette.ACCENT else Palette.MUTED
            )
        )
        addView(footer, lp(MATCH, WRAP))
    }

    private fun row(s: TaskState, selected: Boolean): View {
        val ctx = context
        val outer = LinearLayout(ctx).apply {
            orientation = VERTICAL
            setPadding(ctx.dp(10), ctx.dp(9), ctx.dp(10), ctx.dp(9))
            if (selected) background = ctx.cardBackground(stroke = Palette.ACCENT, fill = Palette.ACCENT_SOFT, radiusDp = 10)
            setOnClickListener { animateNext = s.task.id; onToggle(s) }
            setOnLongClickListener { onLongPress(s, it); true }
        }
        val line = LinearLayout(ctx).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val done = s.checkedToday
        line.addView(ctx.checkBox(done).also { box ->
            if (s.task.id == animateNext) {
                animateNext = null
                // "pulinho" do ✓: encolhe e volta passando um pouco do tamanho
                box.scaleX = 0.6f; box.scaleY = 0.6f
                box.animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
            }
        })
        val strike = done && s.task.kind == Kind.ONCE
        if (s.reviewInfo != null) line.addView(ctx.iconView(R.drawable.ic_repeat, Palette.ACCENT, 16),
            lp(WRAP, WRAP).apply { marginStart = ctx.dp(10) })
        line.addView(
            ctx.label(s.task.title, 16f, if (strike) Palette.DIM else Palette.TEXT, if (s.task.pinned) Fonts.medium else Fonts.regular).apply {
                if (strike) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                maxLines = 2
            },
            lp(0, WRAP, 1f).apply { marginStart = ctx.dp(12); marginEnd = ctx.dp(8) }
        )
        when (s.task.kind) {
            Kind.DAILY -> {
                val alive = s.streak > 0
                line.addView(
                    ctx.label("🔥 ${s.streak}", 15f, if (alive) Palette.AMBER else Palette.DIM, Fonts.mono)
                )
            }
            Kind.MONTHLY -> line.addView(
                ctx.label(
                    "${s.monthCount}/${s.task.target}", 15f,
                    if (s.monthCount >= s.task.target) Palette.GREEN else Palette.TEXT, Fonts.mono
                )
            )
            Kind.ONCE -> Unit
        }
        // tarefa de estudo: botão ▶ para iniciar uma sessão de foco (opcional)
        if (s.task.study) line.addView(ctx.iconView(R.drawable.ic_play, Palette.AMBER, 14).apply {
            contentDescription = ctx.getString(R.string.menu_focus, com.focolauncher.app.focus.FocusTimer.FOCUS_MIN)
            background = ctx.cardBackground(stroke = Palette.AMBER, fill = 0, radiusDp = 16)
            setOnClickListener { onFocus(s) }
        }, lp(ctx.dp(32), ctx.dp(32)).apply { marginStart = ctx.dp(10) })
        outer.addView(line, lp(MATCH, WRAP))

        val tags = buildList {
            if (s.task.kind == Kind.DAILY && s.best > 0) add(ctx.resources.getQuantityString(R.plurals.tag_best, s.best, s.best))
            if (s.task.study) add(if (s.focusMinutesToday > 0) ctx.getString(R.string.tag_focus_today, s.focusMinutesToday) else ctx.getString(R.string.tag_study))
            s.reviewInfo?.let { r ->
                add(ctx.getString(R.string.tag_review_of, ctx.getString(r.step.label)))
                if (r.overdueDays > 0) add(ctx.resources.getQuantityString(R.plurals.tag_overdue, r.overdueDays, r.overdueDays))
            }
            if (s.reviewInfo == null && s.task.review.isNotEmpty() && !s.checkedToday) add(ctx.getString(R.string.tag_reviews_on_done, s.task.review.size))
        }
        val late = (s.reviewInfo?.overdueDays ?: 0) > 0
        if (tags.isNotEmpty()) outer.addView(
            ctx.label(tags.joinToString("  ·  "), 12f, if (late) Palette.AMBER else Palette.MUTED),
            lp(MATCH, WRAP).apply { marginStart = ctx.dp(32); topMargin = ctx.dp(3) }
        )

        if (s.task.kind == Kind.MONTHLY && s.checkedUntil != null) {
            val hhmm = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(s.checkedUntil))
            outer.addView(
                ctx.label(ctx.getString(R.string.tag_checked_until, hhmm), 12f, Palette.MUTED),
                lp(MATCH, WRAP).apply { marginStart = ctx.dp(32); topMargin = ctx.dp(3) }
            )
        }
        if (s.task.kind == Kind.MONTHLY && s.task.target > 0) {
            outer.addView(progressBar(s.monthCount, s.task.target), lp(MATCH, ctx.dp(4)).apply {
                marginStart = ctx.dp(32); topMargin = ctx.dp(8)
            })
        }
        return outer
    }

    private fun progressBar(value: Int, target: Int): View {
        val ctx = context
        val v = value.coerceIn(0, target)
        return LinearLayout(ctx).apply {
            orientation = HORIZONTAL
            background = ctx.cardBackground(stroke = Palette.BG, fill = Palette.BORDER, radiusDp = 2)
            if (v > 0) addView(View(ctx).apply {
                background = ctx.cardBackground(
                    stroke = Palette.BG, fill = if (v >= target) Palette.GREEN else Palette.ACCENT, radiusDp = 2
                )
            }, lp(0, MATCH, v.toFloat()))
            if (target - v > 0) addView(View(ctx), lp(0, MATCH, (target - v).toFloat()))
        }
    }
}
