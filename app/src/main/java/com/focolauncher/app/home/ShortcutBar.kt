package com.focolauncher.app.home

import com.focolauncher.app.R
import android.app.AlertDialog
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.focolauncher.app.apps.AppEntry
import com.focolauncher.app.apps.AppMenu
import com.focolauncher.app.apps.AppRepository
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.cardBackground
import com.focolauncher.app.ui.cardGradient
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.lift
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp

/**
 * Quatro atalhos: Spotify + três apps escolhidos pelo usuário (padrão: Mihon e ReadEra, se instalados).
 * Toque abre o app. Toque longo: o mesmo menu de app de toda a parte (atalhos do app + sistema),
 * mais trocar app e ícone (logo do app, emoji ou sem ícone). No Spotify, também ⏮ ⏯ ⏭.
 * Emoji padrão: Mihon 💬 (mangás/manhwas), ReadEra 📖 (livros).
 */
class ShortcutBar(context: Context, private val repo: AppRepository) : LinearLayout(context) {

    private val prefs = context.getSharedPreferences("shortcuts", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val hideMedia = Runnable { media.visibility = GONE }

    private val row = LinearLayout(context).apply { orientation = HORIZONTAL; isBaselineAligned = false }
    private val spotify = slotView()
    private val slot1 = slotView()
    private val slot2 = slotView()
    private val slot3 = slotView() // 4º atalho, livre
    /** Controles ⏮ ⏯ ⏭ (toque longo no Spotify). Quem monta a tela decide onde colocar. */
    val media = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        visibility = GONE
        background = context.cardGradient()
    }

    init {
        // Compacto: três botões só com ícone, ao lado da barra de busca
        orientation = HORIZONTAL
        val size = context.dp(48)
        addView(spotify, lp(size, size))
        addView(slot1, lp(size, size).apply { marginStart = context.dp(6) })
        addView(slot2, lp(size, size).apply { marginStart = context.dp(6) })
        addView(slot3, lp(size, size).apply { marginStart = context.dp(6) })

        listOf(
            "⏮" to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            "⏯" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            "⏭" to KeyEvent.KEYCODE_MEDIA_NEXT,
        ).forEach { (sym, code) ->
            media.addView(context.label(sym, 26f, Palette.ACCENT).apply {
                gravity = Gravity.CENTER
                setPadding(context.dp(22), context.dp(6), context.dp(22), context.dp(6))
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    sendMediaKey(code)
                    showMedia() // reinicia o tempo para esconder
                }
            })
        }
        refresh()
    }

    /** Chamado quando a lista de apps muda (instalou/removeu) ou o tema muda. */
    fun refresh() {
        ensureDefaults()
        bindSpotify()
        bindSlot(slot1, KEY_1)
        bindSlot(slot2, KEY_2)
        bindSlot(slot3, KEY_3)
    }

    // ---------- Spotify (fixo; ícone personalizável como os outros) ----------
    private fun bindSpotify() {
        val app = repo.apps.firstOrNull { it.pkg == SPOTIFY }
        if (app == null) {
            spotify.setText("♫", context.getString(R.string.sc_not_installed), Palette.DIM)
            spotify.setOnClickListener(null); spotify.setOnLongClickListener(null)
            return
        }
        showIcon(spotify, KEY_SPOTIFY, app, defaultEmoji = "♫", defaultColor = SPOTIFY_GREEN)
        spotify.setOnClickListener { repo.launch(app) }
        spotify.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            AppMenu.show(context, it, app, listOf(
                AppMenu.Item(context.getString(R.string.sc_media_controls)) { showMedia() },
            ) + iconItems(KEY_SPOTIFY))
            true
        }
    }

    private fun showMedia() {
        media.visibility = VISIBLE
        handler.removeCallbacks(hideMedia)
        handler.postDelayed(hideMedia, 8_000)
    }

    private fun sendMediaKey(code: Int) {
        val am = context.getSystemService(AudioManager::class.java)
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }

    // ---------- Atalhos personalizados ----------
    private fun bindSlot(view: Slot, key: String) {
        val app = prefs.getString(key, null)?.let { k -> repo.apps.firstOrNull { it.key == k } }
        if (app == null) {
            view.setText("＋", context.getString(R.string.sc_choose), Palette.ACCENT)
            view.setOnClickListener { chooseApp(key) }
            view.setOnLongClickListener { chooseApp(key); true }
            return
        }
        showIcon(view, key, app, defaultEmoji = DEFAULT_EMOJI.entries.firstOrNull { app.pkg.startsWith(it.key) }?.value, defaultColor = null)
        view.setOnClickListener { repo.launch(app) }
        view.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            AppMenu.show(context, it, app, listOf(
                AppMenu.Item(context.getString(R.string.sc_change_app)) { chooseApp(key) },
            ) + iconItems(key))
            true
        }
    }

    /** Mostra o logo do app ou o emoji (escolha do usuário); sem emoji, a inicial do nome. */
    private fun showIcon(view: Slot, key: String, app: AppEntry, defaultEmoji: String?, defaultColor: Int?) {
        val mode = prefs.getString("${key}_icon", null)
        if (mode == "logo" || (mode == null && !prefs.contains("${key}_emoji"))) {
            val d = repo.icon(app)
            if (d != null) { view.setImage(d, app.label); return }
        }
        val emoji = if (prefs.contains("${key}_emoji")) prefs.getString("${key}_emoji", "") else defaultEmoji
        if (emoji.isNullOrEmpty()) view.setText(app.label.take(1).uppercase(), app.label, Palette.ACCENT)
        else view.setText(emoji, app.label, if (emoji == defaultEmoji) defaultColor else null)
    }

    /** Opções de ícone, iguais para todos os botões (Spotify incluído). */
    private fun iconItems(key: String) = listOf(
        AppMenu.Item(context.getString(R.string.sc_icon_logo)) {
            prefs.edit().putString("${key}_icon", "logo").apply(); refresh()
        },
        AppMenu.Item(context.getString(R.string.sc_change_emoji)) { chooseEmoji(key) },
        AppMenu.Item(context.getString(R.string.sc_no_emoji)) {
            prefs.edit().putString("${key}_icon", "emoji").putString("${key}_emoji", "").apply(); refresh()
        },
    )

    private fun chooseApp(key: String) {
        val apps = repo.apps.filter { it.key !in repo.hidden && it.pkg != SPOTIFY }
        val names = listOf(context.getString(R.string.sc_empty)) + apps.map { it.label }
        AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.sc_title))
            .setItems(names.toTypedArray()) { _, which ->
                prefs.edit().apply {
                    if (which == 0) putString(key, "") else putString(key, apps[which - 1].key)
                    remove("${key}_emoji") // app novo começa com o ícone padrão dele
                    remove("${key}_icon")
                }.apply()
                refresh()
            }
            .show()
    }

    private fun chooseEmoji(key: String) {
        val suggested = context.resources.getStringArray(R.array.sc_emoji_options).toList()
        val options = suggested + context.getString(R.string.sc_emoji_other)
        fun save(e: String) {
            prefs.edit().putString("${key}_icon", "emoji").putString("${key}_emoji", e).apply(); refresh()
        }
        AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.sc_emoji_title))
            .setItems(options.toTypedArray()) { _, which ->
                if (which < suggested.size) save(suggested[which].substringBefore(' '))
                else {
                    val input = android.widget.EditText(context).apply { isSingleLine = true; hint = context.getString(R.string.sc_emoji_hint) }
                    AlertDialog.Builder(context)
                        .setTitle(context.getString(R.string.sc_emoji_title))
                        .setView(android.widget.FrameLayout(context).apply {
                            setPadding(context.dp(20), context.dp(8), context.dp(20), 0); addView(input)
                        })
                        .setPositiveButton(context.getString(R.string.ok)) { _, _ -> save(input.text.toString().trim().take(8)) }
                        .setNegativeButton(context.getString(R.string.cancel), null)
                        .show()
                }
            }
            .show()
    }

    /** Na primeira vez: Mihon no atalho 1 e ReadEra no 2, se estiverem instalados. "" = vazio por escolha. */
    private fun ensureDefaults() {
        if (repo.apps.isEmpty()) return
        fun firstWithPkg(prefix: String): AppEntry? = repo.apps.firstOrNull { it.pkg.startsWith(prefix) }
        val e = prefs.edit()
        if (!prefs.contains(KEY_1)) firstWithPkg(MIHON)?.let { e.putString(KEY_1, it.key) }
        if (!prefs.contains(KEY_2)) firstWithPkg(READERA)?.let { e.putString(KEY_2, it.key) }
        e.apply()
    }

    private fun slotView() = Slot(context)

    /** Botão de atalho quadrado: mostra um emoji/letra ou o logo do app. */
    class Slot(context: Context) : android.widget.FrameLayout(context) {
        private val text = context.label("", 22f, Palette.TEXT).apply { gravity = Gravity.CENTER }
        private val image = android.widget.ImageView(context).apply { visibility = GONE }

        init {
            background = context.cardGradient()
            lift()
            addView(text, LayoutParams(MATCH, MATCH))
            val s = context.dp(30)
            addView(image, LayoutParams(s, s, Gravity.CENTER))
        }

        /** [color] null = cor própria do emoji. */
        fun setText(t: String, label: String, color: Int?) {
            image.visibility = GONE; text.visibility = VISIBLE
            text.text = t
            text.setTextColor(color ?: Palette.TEXT)
            contentDescription = label
        }

        fun setImage(d: android.graphics.drawable.Drawable, label: String) {
            text.visibility = GONE; image.visibility = VISIBLE
            image.setImageDrawable(d)
            contentDescription = label
        }
    }

    companion object {
        private const val KEY_1 = "slot1"
        private const val KEY_2 = "slot2"
        private const val KEY_3 = "slot3"
        private const val KEY_SPOTIFY = "spotify"
        const val SPOTIFY = "com.spotify.music"
        private const val MIHON = "app.mihon"
        private const val READERA = "org.readera"
        private const val SPOTIFY_GREEN = 0xFF1DB954.toInt()

        /** Emoji padrão por pacote (prefixo). */
        private val DEFAULT_EMOJI = mapOf(
            MIHON to "💬",    // mangás e manhwas (balão de fala dos quadrinhos)
            READERA to "📖",  // livros
        )
    }
}
