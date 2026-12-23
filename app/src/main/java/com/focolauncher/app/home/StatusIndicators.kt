package com.focolauncher.app.home

import com.focolauncher.app.R
import android.app.ActivityManager
import android.app.usage.StorageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import com.focolauncher.app.ui.WRAP
import java.util.Locale
import java.util.concurrent.Executor

/**
 * ROM (armazenamento), RAM e BAT como detalhes de borda.
 * Cada um pode ir para um dos 4 cantos (toque longo). Os que estão no mesmo canto ficam na mesma linha,
 * sempre na ordem ROM · RAM · BAT. Toque em ROM ou RAM alterna o formato.
 * Sem polling: ROM ao voltar para a home, RAM a cada minuto (tick do relógio), BAT pelo broadcast do sistema.
 */
class StatusIndicators(
    private val context: Context,
    private val io: Executor,
    /** Linhas de cima e de baixo: cada uma com um grupo à esquerda e um à direita. */
    private val topStart: LinearLayout, private val topEnd: LinearLayout,
    private val bottomStart: LinearLayout, private val bottomEnd: LinearLayout,
    private val topRow: View, private val bottomRow: View,
) {
    companion object {
        private const val HIDE = 99
        /** Mostrar ROM, RAM ou BAT (nome do item); todos aparecem por padrão. */
        fun isShown(c: Context, name: String) = c.getSharedPreferences("status", Context.MODE_PRIVATE).getBoolean("show_$name", true)
        fun setShown(c: Context, name: String, on: Boolean) =
            c.getSharedPreferences("status", Context.MODE_PRIVATE).edit().putBoolean("show_$name", on).apply()
    }

    enum class Corner(val label: Int) {
        TOP_START(R.string.corner_top_start), TOP_END(R.string.corner_top_end),
        BOTTOM_START(R.string.corner_bottom_start), BOTTOM_END(R.string.corner_bottom_end),
    }

    private enum class Item(val title: String, val defaultCorner: Corner) {
        ROM("ROM", Corner.TOP_START), RAM("RAM", Corner.TOP_START), BAT("BAT", Corner.TOP_END)
    }

    private val prefs = context.getSharedPreferences("status", Context.MODE_PRIVATE)
    private val ptBr = Locale.getDefault() // vírgula/ponto decimal conforme o idioma
    private val views = Item.entries.associateWith { item ->
        context.label("", 11f, Palette.MUTED, Fonts.mono).apply {
            setPadding(0, context.dp(2), 0, context.dp(2))
            setOnLongClickListener { cornerMenu(item, it); true }
            if (item != Item.BAT) setOnClickListener {
                prefs.edit().putInt("fmt_${item.name}", prefs.getInt("fmt_${item.name}", 0) + 1).apply()
                render()
            }
        }
    }

    // valores atuais
    private var romUsed = 0L; private var romTotal = 0L
    private var ramUsed = 0L; private var ramTotal = 0L
    private var batPct = -1; private var plugged = false
    private var registered = false

    private val battery = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { i?.let(::readBattery); render() }
    }

    init { place() }

    // ---------- ciclo de vida ----------
    fun start() {
        place() // a escolha de mostrar/ocultar pode ter mudado nas Configurações
        if (!registered) {
            registered = true
            context.registerReceiver(battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::readBattery)
        }
        readRam()
        render()
        io.execute {
            val (u, t) = readRom()
            views.getValue(Item.ROM).post { romUsed = u; romTotal = t; render() }
        }
    }

    fun stop() {
        if (!registered) return
        registered = false
        runCatching { context.unregisterReceiver(battery) }
    }

    /** Chamado a cada minuto pelo relógio. */
    fun tick() { readRam(); render() }

    // ---------- leitura ----------
    private fun readRom(): Pair<Long, Long> = runCatching {
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        val t = ssm.getTotalBytes(StorageManager.UUID_DEFAULT) // total "de fábrica", como em Configurações
        (t - ssm.getFreeBytes(StorageManager.UUID_DEFAULT)) to t
    }.getOrElse {
        val s = StatFs(Environment.getDataDirectory().path)
        (s.totalBytes - s.availableBytes) to s.totalBytes
    }

    private fun readRam() {
        val mi = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        ramTotal = mi.totalMem; ramUsed = mi.totalMem - mi.availMem
    }

    private fun readBattery(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) batPct = level * 100 / scale
        plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }

    // ---------- texto ----------
    private fun dec(v: Double) = if (v >= 100 || v == Math.floor(v)) String.format(ptBr, "%.0f", v) else String.format(ptBr, "%.1f", v)
    private fun gbSi(b: Long) = dec(b / 1_000_000_000.0)          // armazenamento: GB decimal (como Configurações)
    private fun gbRam(b: Long) = dec(b / (1024.0 * 1024 * 1024))  // RAM: GiB

    private fun render() {
        val rom = views.getValue(Item.ROM)
        if (romTotal > 0) {
            val free = romTotal - romUsed
            rom.text = when (prefs.getInt("fmt_ROM", 0) % 4) {
                0 -> "ROM ${gbSi(romUsed)}/${gbSi(romTotal)}G"
                1 -> "ROM ${context.getString(R.string.st_free)} ${gbSi(free)}G"
                2 -> "ROM ${romUsed * 100 / romTotal}%"
                else -> "ROM ${gbSi(romUsed)}/${gbSi(romTotal)}G · ${context.getString(R.string.st_free)} ${gbSi(free)}G"
            }
            rom.setTextColor(alert(romUsed * 100 / romTotal, 85, 95))
        }

        val ram = views.getValue(Item.RAM)
        if (ramTotal > 0) {
            ram.text = when (prefs.getInt("fmt_RAM", 0) % 3) {
                0 -> "RAM ${gbRam(ramUsed)}/${gbRam(ramTotal)}G"
                1 -> "RAM ${ramUsed * 100 / ramTotal}%"
                else -> "RAM ${context.getString(R.string.st_free)} ${gbRam(ramTotal - ramUsed)}G"
            }
        }

        val bat = views.getValue(Item.BAT)
        if (batPct >= 0) {
            bat.text = "${if (plugged) "⚡" else ""}BAT $batPct%"
            bat.setTextColor(
                when {
                    batPct <= 15 -> 0xFFEF5350.toInt()
                    batPct <= 30 -> Palette.AMBER
                    else -> Palette.GREEN
                }
            )
        }
    }

    private fun alert(pct: Long, warn: Int, crit: Int) = when {
        pct >= crit -> 0xFFEF5350.toInt()
        pct >= warn -> Palette.AMBER
        else -> Palette.MUTED
    }

    // ---------- posição ----------
    private fun cornerOf(item: Item): Corner =
        Corner.entries.getOrElse(prefs.getInt("pos_${item.name}", item.defaultCorner.ordinal)) { item.defaultCorner }

    private fun group(c: Corner) = when (c) {
        Corner.TOP_START -> topStart
        Corner.TOP_END -> topEnd
        Corner.BOTTOM_START -> bottomStart
        Corner.BOTTOM_END -> bottomEnd
    }

    /** Recoloca os itens: mesmo canto = mesma linha, na ordem ROM · RAM · BAT. */
    private fun place() {
        listOf(topStart, topEnd, bottomStart, bottomEnd).forEach { it.removeAllViews() }
        for (item in Item.entries) { // a ordem do enum é a ordem na linha
            if (!isShown(context, item.name)) continue
            val g = group(cornerOf(item))
            g.addView(views.getValue(item), lp(WRAP, WRAP).apply {
                if (g.childCount > 0) marginStart = context.dp(12)
            })
        }
        topRow.visibility = if (topStart.childCount + topEnd.childCount > 0) View.VISIBLE else View.GONE
        bottomRow.visibility = if (bottomStart.childCount + bottomEnd.childCount > 0) View.VISIBLE else View.GONE
        render()
    }

    private fun cornerMenu(item: Item, anchor: View) {
        val current = cornerOf(item)
        PopupMenu(context, anchor).apply {
            menu.add(0, -1, 0, context.getString(R.string.st_move_to, item.title)).isEnabled = false
            Corner.entries.forEachIndexed { i, c ->
                menu.add(0, i, i + 1, (if (c == current) "● " else "○ ") + context.getString(c.label))
            }
            menu.add(0, HIDE, 10, context.getString(R.string.st_hide))
            setOnMenuItemClickListener { mi ->
                if (mi.itemId == HIDE) { setShown(context, item.name, false); place() }
                else if (mi.itemId >= 0) {
                    prefs.edit().putInt("pos_${item.name}", mi.itemId).apply()
                    place()
                }
                true
            }
        }.show()
    }
}
