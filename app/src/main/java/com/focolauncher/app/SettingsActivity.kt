package com.focolauncher.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import com.focolauncher.app.data.Backup
import com.focolauncher.app.home.StatusIndicators
import java.time.LocalDate
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import com.focolauncher.app.apps.HiddenLock
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.Prefs
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.card
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import com.focolauncher.app.ui.sectionLabel

/**
 * Configurações: cores de cada parte (HEX, por modo claro/escuro), ícones na lista de apps
 * e senha dos apps ocultos (com pergunta de recuperação).
 */
class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Palette.apply(this)
        build()
    }

    private fun build() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label("‹  " + getString(R.string.settings_title), 22f, Palette.TEXT, Fonts.medium).apply {
            setPadding(0, dp(4), 0, dp(4))
            setOnClickListener { finish() }
        })

        // ---------- cores ----------
        col.addView(sectionLabel(getString(R.string.settings_colors)), lp(MATCH, WRAP).apply { topMargin = dp(22); bottomMargin = dp(4) })
        col.addView(label(getString(if (Palette.night) R.string.settings_colors_night else R.string.settings_colors_day),
            12f, Palette.MUTED, Fonts.mono), lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        val colors = card()
        Palette.PARTS.forEach { p -> colors.addView(colorRow(p), lp(MATCH, WRAP)) }
        col.addView(colors, lp(MATCH, WRAP))
        col.addView(action(getString(R.string.colors_reset_all)) {
            AlertDialog.Builder(this).setMessage(R.string.colors_reset_confirm)
                .setPositiveButton(R.string.ok) { _, _ -> Palette.resetColors(this); recreate() }
                .setNegativeButton(R.string.cancel, null).show()
        })

        // ---------- lista de apps ----------
        col.addView(sectionLabel(getString(R.string.settings_drawer)), lp(MATCH, WRAP).apply { topMargin = dp(26); bottomMargin = dp(8) })
        col.addView(card().apply {
            addView(Switch(this@SettingsActivity).apply {
                text = getString(R.string.settings_drawer_icons)
                setTextColor(Palette.TEXT)
                isChecked = Prefs.drawerIcons(this@SettingsActivity)
                setOnCheckedChangeListener { _, on -> Prefs.setDrawerIcons(this@SettingsActivity, on) }
            }, lp(MATCH, WRAP))
            addView(Switch(this@SettingsActivity).apply {
                text = getString(R.string.settings_progress)
                setTextColor(Palette.TEXT)
                isChecked = Prefs.showProgress(this@SettingsActivity)
                setOnCheckedChangeListener { _, on -> Prefs.setShowProgress(this@SettingsActivity, on) }
            }, lp(MATCH, WRAP).apply { topMargin = dp(12) })
            addView(Switch(this@SettingsActivity).apply {
                text = getString(R.string.settings_classic_header)
                setTextColor(Palette.TEXT)
                isChecked = Prefs.classicHeader(this@SettingsActivity)
                setOnCheckedChangeListener { _, on -> Prefs.setClassicHeader(this@SettingsActivity, on) }
            }, lp(MATCH, WRAP).apply { topMargin = dp(12) })
            // detalhes de borda: cada um pode ser ocultado
            listOf("ROM" to R.string.settings_show_rom, "RAM" to R.string.settings_show_ram, "BAT" to R.string.settings_show_bat).forEach { (name, text) ->
                addView(Switch(this@SettingsActivity).apply {
                    this.text = getString(text)
                    setTextColor(Palette.TEXT)
                    isChecked = StatusIndicators.isShown(this@SettingsActivity, name)
                    setOnCheckedChangeListener { _, on -> StatusIndicators.setShown(this@SettingsActivity, name, on) }
                }, lp(MATCH, WRAP).apply { topMargin = dp(12) })
            }
        }, lp(MATCH, WRAP))

        // ---------- apps ocultos ----------
        col.addView(sectionLabel(getString(R.string.settings_hidden)), lp(MATCH, WRAP).apply { topMargin = dp(26); bottomMargin = dp(4) })
        col.addView(label(getString(R.string.settings_hidden_note), 12f, Palette.MUTED, Fonts.mono), lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        val lock = card()
        lock.addView(action(getString(R.string.hidden_show)) {
            startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_SHOW_HIDDEN, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish()
        })
        if (!HiddenLock.hasPassword(this)) {
            lock.addView(action(getString(R.string.pw_set)) { HiddenLock.setPassword(this) { recreate() } })
        } else {
            lock.addView(action(getString(R.string.pw_change)) { HiddenLock.unlock(this) { HiddenLock.setPassword(this) { recreate() } } })
            lock.addView(action(getString(if (HiddenLock.hasQuestion(this)) R.string.pw_question_change else R.string.pw_question)) {
                HiddenLock.unlock(this) { HiddenLock.setQuestion(this) { recreate() } }
            })
            lock.addView(action(getString(R.string.pw_remove)) { HiddenLock.removePassword(this) { recreate() } })
        }
        col.addView(lock, lp(MATCH, WRAP))

        // ---------- dados (backup) ----------
        col.addView(sectionLabel(getString(R.string.settings_data)), lp(MATCH, WRAP).apply { topMargin = dp(26); bottomMargin = dp(4) })
        col.addView(label(getString(R.string.settings_data_note), 12f, Palette.MUTED, Fonts.mono), lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        col.addView(card().apply {
            addView(action(getString(R.string.data_export)) {
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip")
                    .putExtra(Intent.EXTRA_TITLE, "todo-backup-${LocalDate.now()}.zip"), REQ_EXPORT)
            })
            addView(action(getString(R.string.data_import)) {
                // Importar troca também a senha dos ocultos, então pede a senha atual primeiro.
                val pick = {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*"), REQ_IMPORT)
                }
                if (HiddenLock.hasPassword(this@SettingsActivity)) HiddenLock.unlock(this@SettingsActivity) { pick() } else pick()
            })
        }, lp(MATCH, WRAP))

        val root = ScrollView(this).apply {
            setBackgroundColor(Palette.BG)
            addView(col)
            setOnApplyWindowInsetsListener { v, insets -> pad(v, insets); insets }
        }
        setContentView(root)
    }

    @Suppress("DEPRECATION")
    private fun pad(v: View, insets: WindowInsets) {
        val p = dp(20)
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(i.left + p, i.top + p, i.right + p, i.bottom + p)
        } else v.setPadding(insets.systemWindowInsetLeft + p, insets.systemWindowInsetTop + p,
            insets.systemWindowInsetRight + p, insets.systemWindowInsetBottom + p)
    }

    private fun hex(argb: Int) = "#%06X".format(argb and 0xFFFFFF)

    private fun swatch(argb: Int, sizeDp: Int = 26) = View(this).apply {
        background = GradientDrawable().apply {
            setColor(argb); cornerRadius = dp(6).toFloat(); setStroke(dp(1), Palette.BORDER)
        }
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    /** Linha: amostra · nome da parte · código HEX. Toque edita. */
    private fun colorRow(p: Palette.Part): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(10), dp(4), dp(10))
        addView(swatch(p.get()))
        addView(label(getString(p.label), 15f), lp(0, WRAP, 1f).apply { marginStart = dp(14) })
        addView(label(hex(p.get()), 14f, Palette.MUTED, Fonts.mono))
        setOnClickListener { editColor(p) }
    }

    /** Diálogo de cor: código HEX (#RRGGBB) com prévia ao vivo; "Padrão" volta à cor original. */
    private fun editColor(p: Palette.Part) {
        val preview = swatch(p.get(), 40)
        val input = EditText(this).apply {
            setText(hex(p.get()))
            setSelection(text.length)
            isSingleLine = true
            typeface = Fonts.mono
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    parseHex(s.toString())?.let { (preview.background as GradientDrawable).setColor(it) }
                }
            })
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(preview)
            addView(input, lp(0, WRAP, 1f).apply { marginStart = dp(14) })
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle(getString(p.label))
            .setView(box)
            .setPositiveButton(R.string.save, null)
            .setNeutralButton(R.string.color_default) { _, _ -> Palette.saveColor(this, p, null); Palette.apply(this); recreate() }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val c = parseHex(input.text.toString())
            if (c == null) { input.error = getString(R.string.color_invalid); return@setOnClickListener }
            Palette.saveColor(this, p, c)
            dlg.dismiss()
            recreate()
        }
    }

    private fun action(text: String, onClick: () -> Unit) = label(text, 15f, Palette.ACCENT, Fonts.medium).apply {
        setPadding(dp(4), dp(12), dp(4), dp(12))
        setOnClickListener { onClick() }
    }

    @Suppress("OVERRIDE_DEPRECATION") // Activity puro, sem AndroidX: não há Activity Result API
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_EXPORT -> {
                val ok = runCatching { contentResolver.openOutputStream(uri)!!.use { Backup.export(this, it) } }.isSuccess
                toast(if (ok) R.string.data_exported else R.string.data_failed)
            }
            REQ_IMPORT -> AlertDialog.Builder(this).setMessage(R.string.data_import_confirm)
                .setPositiveButton(R.string.ok) { _, _ ->
                    val ok = runCatching { contentResolver.openInputStream(uri)!!.use { Backup.import(this, it) } }
                    when {
                        ok.isFailure -> toast(R.string.data_failed)
                        ok.getOrNull() == false -> toast(R.string.data_bad_file)
                        // Banco e prefs ficam em cache: reinicia o processo; o Android reabre o launcher.
                        else -> { finishAffinity(); Process.killProcess(Process.myPid()) }
                    }
                }
                .setNegativeButton(R.string.cancel, null).show()
        }
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_LONG).show()

    companion object {
        private const val REQ_EXPORT = 21
        private const val REQ_IMPORT = 22

        /** "#RRGGBB" ou "RRGGBB" → cor opaca; qualquer outra coisa → null. */
        fun parseHex(text: String): Int? {
            val t = text.trim().removePrefix("#")
            if (!Regex("[0-9a-fA-F]{6}").matches(t)) return null
            return (0xFF000000 or t.toLong(16)).toInt()
        }
    }
}
