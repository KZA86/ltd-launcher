package com.focolauncher.app.home

import com.focolauncher.app.R
import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import com.focolauncher.app.data.Kind
import com.focolauncher.app.data.Task
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp

/** Diálogo para criar/editar tarefa: título, tipo (do dia / diária / mensal) e alvo do mês. */
object TaskDialog {

    fun show(context: Context, existing: Task?, onSave: (title: String, kind: Kind, target: Int, study: Boolean, review: Set<com.focolauncher.app.data.ReviewStep>) -> Unit) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(22), context.dp(8), context.dp(22), 0)
        }
        val title = EditText(context).apply {
            hint = context.getString(R.string.dlg_task_hint)
            setText(existing?.title.orEmpty())
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        box.addView(title, lp(MATCH, WRAP))

        val ids = mapOf(Kind.ONCE to 1, Kind.DAILY to 2, Kind.MONTHLY to 3)
        val group = RadioGroup(context).apply { orientation = RadioGroup.VERTICAL }
        listOf(
            Kind.ONCE to context.getString(R.string.kind_once),
            Kind.DAILY to context.getString(R.string.kind_daily),
            Kind.MONTHLY to context.getString(R.string.kind_monthly),
        ).forEach { (k, text) ->
            group.addView(RadioButton(context).apply { id = ids.getValue(k); this.text = text })
        }
        group.check(ids.getValue(existing?.kind ?: Kind.ONCE))
        box.addView(group, lp(MATCH, WRAP).apply { topMargin = context.dp(10) })

        val targetRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        targetRow.addView(context.label(context.getString(R.string.dlg_times_month), 15f, Palette.MUTED))
        val target = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((existing?.target?.takeIf { it > 0 } ?: 10).toString())
            setEms(3)
        }
        targetRow.addView(target, lp(WRAP, WRAP).apply { marginStart = context.dp(10) })
        box.addView(targetRow, lp(MATCH, WRAP))

        val study = android.widget.CheckBox(context).apply {
            text = context.getString(R.string.dlg_study)
            isChecked = existing?.study ?: false
        }
        box.addView(study, lp(MATCH, WRAP).apply { topMargin = context.dp(6) })

        // Lembrete de revisão (só para tarefa de hoje): revisões a partir do dia em que for concluída
        val reviewBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        reviewBox.addView(context.label(context.getString(R.string.dlg_review), 14f, Palette.MUTED),
            lp(MATCH, WRAP).apply { topMargin = context.dp(10) })
        val steps = com.focolauncher.app.data.ReviewStep.entries
        val checks = steps.associateWith { st ->
            android.widget.CheckBox(context).apply {
                text = context.getString(st.label)
                textSize = 13f
                isChecked = existing?.review?.contains(st) ?: false
            }
        }
        steps.chunked(3).forEach { rowSteps ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            rowSteps.forEach { st -> row.addView(checks.getValue(st), lp(0, WRAP, 1f)) }
            repeat(3 - rowSteps.size) { row.addView(android.view.View(context), lp(0, 1, 1f)) }
            reviewBox.addView(row, lp(MATCH, WRAP))
        }
        reviewBox.addView(context.label(context.getString(R.string.dlg_review_all), 13f, Palette.ACCENT, com.focolauncher.app.ui.Fonts.mono).apply {
            setPadding(0, context.dp(6), 0, context.dp(4))
            setOnClickListener { val all = checks.values.all { it.isChecked }; checks.values.forEach { it.isChecked = !all } }
        })
        box.addView(reviewBox, lp(MATCH, WRAP))

        fun syncTarget() {
            targetRow.visibility = if (group.checkedRadioButtonId == ids.getValue(Kind.MONTHLY)) View.VISIBLE else View.GONE
            reviewBox.visibility = if (group.checkedRadioButtonId == ids.getValue(Kind.ONCE)) View.VISIBLE else View.GONE
        }
        group.setOnCheckedChangeListener { _, _ -> syncTarget() }
        syncTarget()

        val dialog = AlertDialog.Builder(context)
            .setTitle(context.getString(if (existing == null) R.string.dlg_new_task else R.string.dlg_edit))
            .setView(android.widget.ScrollView(context).apply { addView(box) })
            .setPositiveButton(context.getString(R.string.save), null) // tratado abaixo para não fechar com título vazio
            .setNegativeButton(context.getString(R.string.cancel), null)
            .create()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()

        val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        save.setOnClickListener {
            val t = title.text.toString().trim()
            if (t.isEmpty()) {
                title.error = context.getString(R.string.dlg_task_required)
                title.requestFocus()
                return@setOnClickListener
            }
            val kind = ids.entries.first { it.value == group.checkedRadioButtonId }.key
            val n = target.text.toString().toIntOrNull()?.coerceIn(1, 31) ?: 10
            val review = if (kind == Kind.ONCE) checks.filterValues { it.isChecked }.keys else emptySet()
            onSave(t, kind, if (kind == Kind.MONTHLY) n else 0, study.isChecked, review)
            dialog.dismiss()
        }
        // Enter/“concluído” no teclado também salva
        title.setOnEditorActionListener { _, _, ev ->
            // Enter físico chega duas vezes (apertar e soltar): só salva no "apertar"
            if (ev == null || ev.action == android.view.KeyEvent.ACTION_DOWN) save.performClick()
            true
        }
        title.requestFocus()
    }
}
