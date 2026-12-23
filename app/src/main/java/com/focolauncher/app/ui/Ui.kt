package com.focolauncher.app.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Paleta do To!Do. Segue o modo do sistema (claro/escuro). Cores da marca (logo):
 * roxo #6340DA (destaque), laranja #F87C45 (ação: foco, streak, atrasos), creme #EBDFD3 (fundo claro).
 * Os valores são definidos por [Palette.apply] antes de montar a tela.
 */
object Palette {
    var night = true; private set

    var BG = 0; private set          // fundo
    var CARD = 0; private set        // superfície dos cartões
    var CARD_2 = 0; private set      // superfície levemente mais clara (topo do degradê)
    var BORDER = 0; private set
    var TEXT = 0; private set
    var MUTED = 0; private set
    var DIM = 0; private set
    var ACCENT = 0; private set      // roxo principal (bullets, setas, seleção)
    var ACCENT_SOFT = 0; private set // roxo de fundo (linha selecionada)
    var ON_ACCENT = 0; private set   // texto sobre o roxo
    var SELECT = 0; private set
    var GREEN = 0; private set
    var AMBER = 0; private set
    var RED = 0; private set

    fun isNight(context: Context) =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun apply(context: Context) {
        night = isNight(context)
        if (night) {
            BG = 0xFF000000.toInt(); CARD = 0xFF0D0A14.toInt(); CARD_2 = 0xFF151022.toInt()
            BORDER = 0xFF2A2338.toInt(); TEXT = 0xFFEDE9F5.toInt(); MUTED = 0xFF8F889E.toInt()
            DIM = 0xFF5A5468.toInt(); ACCENT = 0xFF9475F2.toInt(); ACCENT_SOFT = 0xFF1E1638.toInt() // roxo da marca clareado p/ contraste no preto
            ON_ACCENT = 0xFF12091F.toInt(); SELECT = 0xFF1C1430.toInt()
            GREEN = 0xFF81C784.toInt(); AMBER = 0xFFF87C45.toInt(); RED = 0xFFEF5350.toInt()
        } else {
            BG = 0xFFF5EFE8.toInt(); CARD = 0xFFFFFFFF.toInt(); CARD_2 = 0xFFFFFDFA.toInt() // creme da marca, mais claro
            BORDER = 0xFFE6DCD0.toInt(); TEXT = 0xFF1F1A17.toInt(); MUTED = 0xFF6E655D.toInt()
            DIM = 0xFFA99F94.toInt(); ACCENT = 0xFF6340DA.toInt(); ACCENT_SOFT = 0xFFECE6FB.toInt()
            ON_ACCENT = 0xFFFFFFFF.toInt(); SELECT = 0xFFF2EDFC.toInt()
            GREEN = 0xFF2E7D32.toInt(); AMBER = 0xFFB24A17.toInt(); RED = 0xFFD32F2F.toInt()
        }
        // cores escolhidas pelo usuário (Configurações), separadas por modo claro/escuro
        val custom = colorPrefs(context)
        PARTS.forEach { p -> if (custom.contains(key(p))) p.set(custom.getInt(key(p), 0)) }
    }

    /** Uma parte da paleta que o usuário pode trocar em Configurações. */
    class Part(val id: String, val label: Int, val get: () -> Int, val set: (Int) -> Unit)

    val PARTS = listOf(
        Part("BG", com.focolauncher.app.R.string.color_bg, { BG }, { BG = it }),
        Part("CARD", com.focolauncher.app.R.string.color_card, { CARD }, { CARD = it }),
        Part("CARD_2", com.focolauncher.app.R.string.color_card2, { CARD_2 }, { CARD_2 = it }),
        Part("BORDER", com.focolauncher.app.R.string.color_border, { BORDER }, { BORDER = it }),
        Part("TEXT", com.focolauncher.app.R.string.color_text, { TEXT }, { TEXT = it }),
        Part("MUTED", com.focolauncher.app.R.string.color_muted, { MUTED }, { MUTED = it }),
        Part("DIM", com.focolauncher.app.R.string.color_dim, { DIM }, { DIM = it }),
        Part("ACCENT", com.focolauncher.app.R.string.color_accent, { ACCENT }, { ACCENT = it }),
        Part("ACCENT_SOFT", com.focolauncher.app.R.string.color_accent_soft, { ACCENT_SOFT }, { ACCENT_SOFT = it }),
        Part("ON_ACCENT", com.focolauncher.app.R.string.color_on_accent, { ON_ACCENT }, { ON_ACCENT = it }),
        Part("GREEN", com.focolauncher.app.R.string.color_green, { GREEN }, { GREEN = it }),
        Part("AMBER", com.focolauncher.app.R.string.color_amber, { AMBER }, { AMBER = it }),
        Part("RED", com.focolauncher.app.R.string.color_red, { RED }, { RED = it }),
    )

    fun colorPrefs(c: Context) = c.getSharedPreferences("colors", Context.MODE_PRIVATE)
    fun key(p: Part) = (if (night) "night_" else "day_") + p.id

    /** Salva (ou apaga, com null) a cor de uma parte no modo atual. */
    fun saveColor(c: Context, p: Part, argb: Int?) {
        colorPrefs(c).edit().apply { if (argb == null) remove(key(p)) else putInt(key(p), argb) }.apply()
        bumpRevision(c)
    }

    fun resetColors(c: Context) {
        val prefix = if (night) "night_" else "day_"
        val prefs = colorPrefs(c)
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith(prefix) }.forEach { remove(it) } }.apply()
        bumpRevision(c)
    }

    /** Muda a cada troca de cor: a tela inicial compara e se redesenha. */
    fun revision(c: Context) = colorPrefs(c).getInt("rev", 0)
    private fun bumpRevision(c: Context) = colorPrefs(c).edit().putInt("rev", revision(c) + 1).apply()
}

/** Preferências de aparência que não são cores. */
object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("ui", Context.MODE_PRIVATE)
    fun drawerIcons(c: Context) = sp(c).getBoolean("drawer_icons", false)
    fun setDrawerIcons(c: Context, on: Boolean) = sp(c).edit().putBoolean("drawer_icons", on).apply()
    fun classicHeader(c: Context) = sp(c).getBoolean("classic_header", false)
    fun setClassicHeader(c: Context, on: Boolean) = sp(c).edit().putBoolean("classic_header", on).apply()
    fun showProgress(c: Context) = sp(c).getBoolean("progress", true)
    fun setShowProgress(c: Context, on: Boolean) = sp(c).edit().putBoolean("progress", on).apply()
}

object Fonts {
    val mono: Typeface = Typeface.MONOSPACE
    val light: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    val thin: Typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.label(
    text: CharSequence = "",
    sp: Float = 15f,
    color: Int = Palette.TEXT,
    face: Typeface = Fonts.regular,
): TextView = TextView(this).apply {
    this.text = text
    setTextColor(color)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    typeface = face
    includeFontPadding = false
}

/** Título de seção: texto normal em peso médio, sem caixa alta nem enfeite. */
fun Context.sectionLabel(text: String): TextView = label(text, 14f, Palette.MUTED, Fonts.medium)

fun Context.cardBackground(stroke: Int = Palette.BORDER, fill: Int = Palette.CARD, radiusDp: Int = 14) =
    GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), stroke)
        cornerRadius = dp(radiusDp).toFloat()
    }

/** Cartão com leve degradê vertical (dá profundidade sem pesar). */
fun Context.cardGradient(stroke: Int = Palette.BORDER, radiusDp: Int = 16) =
    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Palette.CARD_2, Palette.CARD)).apply {
        setStroke(dp(1), stroke)
        cornerRadius = dp(radiusDp).toFloat()
    }

fun Context.card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = cardGradient()
    setPadding(dp(14), dp(12), dp(14), dp(12))
    lift()
}

/** Sombra suave só no modo claro (no preto AMOLED ela não aparece e só gastaria GPU). */
fun android.view.View.lift() {
    if (!Palette.night) elevation = context.dp(2).toFloat()
}

/** Ícone vetorial do app, tingido com [color]. */
fun Context.tinted(res: Int, color: Int, sizeDp: Int = 20): android.graphics.drawable.Drawable =
    getDrawable(res)!!.mutate().apply {
        setTint(color)
        setBounds(0, 0, dp(sizeDp), dp(sizeDp))
    }

fun Context.iconView(res: Int, color: Int = Palette.ACCENT, sizeDp: Int = 22) = android.widget.ImageView(this).apply {
    // o ImageView usa o tamanho "natural" do desenho; a camada força o tamanho pedido
    setImageDrawable(android.graphics.drawable.LayerDrawable(arrayOf(tinted(res, color, sizeDp))).apply {
        setLayerSize(0, dp(sizeDp), dp(sizeDp))
    })
    scaleType = android.widget.ImageView.ScaleType.CENTER
}

/** Caixinha de seleção arredondada: contorno roxo; marcada = preenchida com ✓. */
fun Context.checkBox(checked: Boolean): TextView = TextView(this).apply {
    gravity = Gravity.CENTER
    includeFontPadding = false
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
    typeface = Fonts.medium
    text = if (checked) "✓" else ""
    setTextColor(Palette.ON_ACCENT)
    background = GradientDrawable().apply {
        cornerRadius = dp(6).toFloat()
        if (checked) setColor(Palette.ACCENT) else setColor(0)
        setStroke(dp(2), if (checked) Palette.ACCENT else Palette.ACCENT and 0x00FFFFFF or (0x99 shl 24))
    }
    layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
}

fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
