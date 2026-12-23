package com.focolauncher.app.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import com.focolauncher.app.data.Db
import com.focolauncher.app.data.Folder
import java.text.Normalizer
import java.util.concurrent.Executors

data class AppEntry(
    val key: String,          // "pacote/atividade"
    val label: String,
    val pkg: String,
    val component: ComponentName,
    val norm: String,         // rótulo sem acento, minúsculo (para busca e ordenação)
)

/**
 * Lista de apps instalados em memória + pastas/ocultos/aberturas do banco.
 * Atualiza sozinha quando um app é instalado/removido (LauncherApps.Callback), sem polling.
 * Todo acesso a disco roda numa única thread de fundo; os resultados voltam para a thread principal.
 */
class AppRepository(private val context: Context, private val db: Db) {

    var apps: List<AppEntry> = emptyList(); private set
    var folders: List<Folder> = emptyList(); private set
    var folderOf: Map<String, Long> = emptyMap(); private set
    var hidden: Set<String> = emptySet(); private set
    var launches: Map<String, Int> = emptyMap(); private set

    /** Chamado na thread principal sempre que algo mudou. */
    var onChanged: (() -> Unit)? = null

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val launcherApps = context.getSystemService(LauncherApps::class.java)

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reload()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload()
        override fun onPackagesAvailable(p: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
        override fun onPackagesUnavailable(p: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
    }

    fun start() {
        launcherApps.registerCallback(callback, main)
        reload()
    }

    fun stop() {
        launcherApps.unregisterCallback(callback)
        io.shutdown()
    }

    fun reload() {
        io.execute {
            val list = launcherApps.getActivityList(null, Process.myUserHandle())
                .filter { it.applicationInfo.packageName != context.packageName }
                .map {
                    val label = it.label.toString().trim()
                    AppEntry(
                        key = it.componentName.flattenToShortString(),
                        label = label,
                        pkg = it.componentName.packageName,
                        component = it.componentName,
                        norm = normalize(label),
                    )
                }
                .sortedBy { it.norm }
            val f = db.folders()
            val fo = db.appFolders()
            val h = db.hidden()
            val l = db.launchCounts()
            main.post {
                iconCache.clear() // um app pode ter mudado de ícone
                apps = list; folders = f; folderOf = fo; hidden = h; launches = l
                onChanged?.invoke()
            }
        }
    }

    /** Executa uma alteração no banco e recarrega só os dados do banco. */
    fun edit(change: (Db) -> Unit) {
        io.execute {
            change(db)
            val f = db.folders(); val fo = db.appFolders(); val h = db.hidden()
            main.post {
                folders = f; folderOf = fo; hidden = h
                onChanged?.invoke()
            }
        }
    }

    // ---------- ícones (carregados sob demanda e guardados em memória) ----------
    private val iconCache = HashMap<String, android.graphics.drawable.Drawable>()

    /** Ícone do app (como no launcher do sistema). Limpo quando a lista de apps recarrega. */
    fun icon(app: AppEntry): android.graphics.drawable.Drawable? = iconCache[app.key] ?: runCatching {
        context.packageManager.getActivityIcon(app.component)
    }.getOrNull()?.also { iconCache[app.key] = it }

    fun launch(app: AppEntry): Boolean {
        val ok = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(app.component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            )
        }.isSuccess
        if (ok) {
            launches = launches + (app.key to (launches[app.key] ?: 0) + 1)
            io.execute { db.recordLaunch(app.key) }
        }
        return ok
    }

    /**
     * Busca por nome: ignora acento e maiúscula.
     * Ordem: começa com o texto > alguma palavra começa com o texto > contém o texto;
     * empate: mais aberto primeiro, depois alfabético. Apps ocultos ficam de fora.
     */
    fun search(query: String): List<AppEntry> {
        val q = normalize(query).trim()
        if (q.isEmpty()) return emptyList()
        return apps.asSequence()
            .filter { it.key !in hidden }
            .mapNotNull { app ->
                val score = when {
                    app.norm.startsWith(q) -> 0
                    app.norm.split(' ', '-', '.', '_').any { it.startsWith(q) } -> 1
                    app.norm.contains(q) -> 2
                    else -> return@mapNotNull null
                }
                Triple(app, score, launches[app.key] ?: 0)
            }
            .sortedWith(compareBy<Triple<AppEntry, Int, Int>> { it.second }
                .thenByDescending { it.third }
                .thenBy { it.first.norm })
            .map { it.first }
            .toList()
    }

    companion object {
        private val marks = Regex("\\p{Mn}+")
        fun normalize(s: String): String =
            marks.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()
    }
}
