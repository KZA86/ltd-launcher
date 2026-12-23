package com.focolauncher.app.apps

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.PopupMenu
import com.focolauncher.app.R

/**
 * Menu igual para qualquer app (lista de apps ou botão de atalho), ao segurar:
 *  1. atalhos do próprio app (os mesmos do toque longo no ícone do Android — ex.: "Pesquisar" no Spotify);
 *  2. opções do To!Do para aquele lugar (passadas em [extras]);
 *  3. opções do sistema: informações do app e desinstalar.
 * Os atalhos do app só aparecem quando o To!Do é o launcher padrão (regra do Android).
 */
object AppMenu {

    data class Item(val title: String, val action: () -> Unit)

    fun show(context: Context, anchor: View, app: AppEntry, extras: List<Item>) {
        val shortcuts = appShortcuts(context, app.pkg)
        val items = mutableListOf<Item>()
        shortcuts.forEach { sc ->
            items += Item("↗ " + (sc.shortLabel ?: sc.longLabel ?: "")) { startShortcut(context, sc) }
        }
        items += extras
        items += Item(context.getString(R.string.app_info)) {
            open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}")))
        }
        items += Item(context.getString(R.string.app_uninstall)) { uninstall(context, app.pkg) }

        PopupMenu(context, anchor, Gravity.END).apply {
            items.forEachIndexed { i, it -> menu.add(0, i, i, it.title) }
            setOnMenuItemClickListener { mi -> items[mi.itemId].action(); true }
        }.show()
    }

    /** Abre a tela de desinstalação do sistema (exige REQUEST_DELETE_PACKAGES no manifesto). */
    fun uninstall(context: Context, pkg: String) {
        open(context, Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
    }

    private fun appShortcuts(context: Context, pkg: String): List<ShortcutInfo> = runCatching {
        val la = context.getSystemService(LauncherApps::class.java)
        if (!la.hasShortcutHostPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery()
            .setPackage(pkg)
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
        la.getShortcuts(q, Process.myUserHandle()).orEmpty()
            .filter { it.isEnabled }
            .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
            .take(4)
    }.getOrDefault(emptyList())

    private fun startShortcut(context: Context, sc: ShortcutInfo) {
        runCatching {
            context.getSystemService(LauncherApps::class.java).startShortcut(sc, null, null)
        }
    }

    private fun open(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
