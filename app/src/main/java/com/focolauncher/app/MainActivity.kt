package com.focolauncher.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.PopupMenu
import android.window.OnBackInvokedDispatcher
import com.focolauncher.app.apps.AppRepository
import com.focolauncher.app.apps.DrawerView
import com.focolauncher.app.calendar.CalendarView
import com.focolauncher.app.data.Db
import com.focolauncher.app.commands.Command
import com.focolauncher.app.data.DayClock
import com.focolauncher.app.data.Kind
import com.focolauncher.app.focus.FocusTimer
import com.focolauncher.app.home.FocusCard
import com.focolauncher.app.home.HeatmapDialog
import com.focolauncher.app.home.ProgressRow
import com.focolauncher.app.review.ReviewAlarm
import com.focolauncher.app.data.TaskState
import com.focolauncher.app.data.TaskStore
import com.focolauncher.app.home.HeaderView
import com.focolauncher.app.home.ShortcutBar
import com.focolauncher.app.home.StatusIndicators
import com.focolauncher.app.home.TaskDialog
import com.focolauncher.app.home.TodayView
import java.time.LocalDate
import java.util.concurrent.Executors
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.Prefs
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.cardBackground
import com.focolauncher.app.ui.cardGradient
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.lift
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp
import kotlin.math.abs

/**
 * Home: cabeçalho (relógio/RAM/bateria), tarefas/metas navegáveis pelo volume (fase 2), barra de busca.
 * Gaveta: busca por nome, lista alfabética com índice, pastas, ocultos.
 * Deslizar para cima (ou tocar na barra) abre a gaveta; voltar/Home fecha.
 */
class MainActivity : Activity() {

    // ---------- Tarefas ----------
    private lateinit var tasks: TaskStore
    private val io = Executors.newSingleThreadExecutor()
    private var today: LocalDate = DayClock.logicalDay(System.currentTimeMillis())
    private var nextExpiry: Long? = null // próxima marcação mensal que some (6 h)
    private var navMode = false
    private var longPressHandled = false
    private val handler = Handler(Looper.getMainLooper())
    private val exitNavRunnable = Runnable { setNavMode(false) }

    // ---------- Views / dados ----------
    private lateinit var repo: AppRepository
    private lateinit var header: HeaderView
    private var headerClassic = false
    private lateinit var home: LinearLayout
    private lateinit var homeScroll: ScrollView
    private lateinit var undoBar: LinearLayout
    private lateinit var undoAction: android.widget.TextView
    private lateinit var todayView: TodayView
    private lateinit var focusCard: FocusCard
    private lateinit var progress: ProgressRow
    private lateinit var drawer: DrawerView
    private lateinit var shortcuts: ShortcutBar
    private lateinit var status: StatusIndicators
    private lateinit var gestures: GestureDetector

    // estado lógico (não a visibilidade): durante a animação de saída a lista já conta como fechada,
    // senão um comando como "agenda" não consegue abrir o calendário logo em seguida
    private var drawerOpen = false
    private lateinit var calendar: CalendarView
    private val calendarOpen get() = calendar.visibility == View.VISIBLE
    /** Algo cobrindo a home (gaveta ou calendário): volume volta ao normal. */
    private val overlayOpen get() = drawerOpen || calendarOpen

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Palette.apply(this) // claro/escuro conforme o sistema + cores escolhidas pelo usuário
        colorRevision = Palette.revision(this)
        val db = Db(applicationContext)
        repo = AppRepository(applicationContext, db)
        tasks = TaskStore(db)
        setupEdgeToEdge()
        buildUi()
        setupBackHandling()
        repo.onChanged = { drawer.refresh(); shortcuts.refresh() }
        repo.start()
        gestures = GestureDetector(this, FlingListener())
        applyBarAppearance()
    }

    /** Ícones da barra de status/navegação escuros no modo claro, claros no escuro. */
    @Suppress("DEPRECATION")
    private fun applyBarAppearance() {
        val light = !Palette.night
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (light) mask else 0, mask)
        } else {
            var f = window.decorView.systemUiVisibility
            val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            f = if (light) f or flags else f and flags.inv()
            window.decorView.systemUiVisibility = f
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (Palette.isNight(this) != Palette.night) recreate() // sistema trocou entre claro e escuro
    }

    override fun onDestroy() {
        FocusTimer.listener = null
        repo.stop()
        io.shutdown()
        super.onDestroy()
    }

    private var colorRevision = 0

    override fun onResume() {
        super.onResume()
        if (Palette.revision(this) != colorRevision) { recreate(); return } // cores mudaram nas Configurações
        if (Prefs.classicHeader(this) != headerClassic) { recreate(); return } // estilo do cabeçalho mudou
        drawer.refresh() // ex.: ícones na lista ligados/desligados
        shortcuts.refresh()
        progress.visibility = if (Prefs.showProgress(this)) View.VISIBLE else View.GONE
        header.start()
        reloadTasks()
        status.start()
        askToBeDefaultLauncher()
    }

    // =====================================================================
    // Pedir para ser o launcher padrão (uma vez a cada vez que o app é aberto)
    // =====================================================================

    private var askedDefaultThisRun = false

    private fun isDefaultLauncher(): Boolean =
        if (Build.VERSION.SDK_INT >= 29) {
            getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
        } else {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName == packageName
        }

    /**
     * Android 10+: diálogo do próprio sistema ("Definir To!Do como app de tela inicial?").
     * Android 8–9: abre a tela de escolha da tela inicial nas Configurações.
     * Pergunta no máximo uma vez por abertura do app, para não incomodar.
     */
    private fun askToBeDefaultLauncher() {
        if (askedDefaultThisRun || isDefaultLauncher()) return
        askedDefaultThisRun = true
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = getSystemService(android.app.role.RoleManager::class.java)
                if (rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME))
                    startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), REQ_HOME)
            } else {
                startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS))
            }
        }
    }

    override fun onPause() {
        header.stop()
        status.stop()
        setNavMode(false)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home apertado estando na home: fecha gaveta/calendário, volta ao topo.
        closeDrawer()
        closeCalendar()
        setNavMode(false)
        homeScroll.smoothScrollTo(0, 0)
        // Configurações → "Mostrar apps ocultos": abre a lista já com os ocultos (pede a senha, se houver)
        if (intent.getBooleanExtra(EXTRA_SHOW_HIDDEN, false)) { openDrawer(false); drawer.toggleHidden() }
    }

    // =====================================================================
    // Gaveta
    // =====================================================================

    private fun openDrawer(withKeyboard: Boolean) {
        if (overlayOpen) return
        setNavMode(false)
        drawer.reset()
        drawer.alpha = 0f
        drawer.translationY = dp(40).toFloat()
        drawer.visibility = View.VISIBLE
        drawerOpen = true
        drawer.animate().alpha(1f).translationY(0f).setDuration(160).start()
        home.animate().alpha(0f).setDuration(120).withEndAction { home.visibility = View.INVISIBLE }.start()
        if (withKeyboard) drawer.post { drawer.showKeyboard() }
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        drawer.hideKeyboard()
        home.visibility = View.VISIBLE
        home.animate().alpha(1f).setDuration(120).start()
        drawer.animate().alpha(0f).translationY(dp(40).toFloat()).setDuration(140)
            .withEndAction { if (!drawerOpen) drawer.visibility = View.GONE }.start()
    }

    // =====================================================================
    // Calendário (deslizar para a esquerda ou tocar na data)
    // =====================================================================

    private fun openCalendar() {
        if (overlayOpen) return
        setNavMode(false)
        calendar.open()
        calendar.alpha = 0f
        calendar.translationX = dp(60).toFloat()
        calendar.visibility = View.VISIBLE
        calendar.animate().alpha(1f).translationX(0f).setDuration(160).start()
        home.animate().alpha(0f).setDuration(120).withEndAction { home.visibility = View.INVISIBLE }.start()
    }

    private fun closeCalendar() {
        if (!calendarOpen) return
        home.visibility = View.VISIBLE
        home.animate().alpha(1f).setDuration(120).start()
        calendar.animate().alpha(0f).translationX(dp(60).toFloat()).setDuration(140)
            .withEndAction { calendar.visibility = View.GONE }.start()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == REQ_CALENDAR && calendarOpen) calendar.reload()
    }

    private inner class FlingListener : GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            val start = e1 ?: return false
            val dy = e2.y - start.y
            val dx = e2.x - start.x
            // horizontal: só dentro do calendário (troca mês/semana). O calendário abre pela folhinha da data.
            if (abs(dx) > dp(80) && abs(dx) > abs(dy) * 1.5f && abs(vx) > 800) {
                if (calendarOpen) { calendar.shift(if (dx < 0) 1 else -1); return true }
                return false
            }
            if (abs(dy) < dp(80) || abs(dy) < abs(dx) * 1.5f || abs(vy) < 800) return false
            if (!overlayOpen && dy < 0) {
                // no meio da lista o deslize é rolagem; a gaveta abre da barra de baixo ou com a lista no fim
                val loc = IntArray(2).also { homeScroll.getLocationInWindow(it) }
                val fromBelowList = start.y > loc[1] + homeScroll.height
                if (!fromBelowList && listCouldScrollAtDown) return false
                openDrawer(false); return true
            }
            if (drawerOpen && dy > 0 && drawer.isAtTop()) { closeDrawer(); return true }
            if (calendarOpen && dy > 0 && calendar.isAtTop()) { closeCalendar(); return true }
            return false
        }
    }

    // medido no toque inicial: no fim do gesto a própria rolagem já pode ter levado a lista ao fim
    private var listCouldScrollAtDown = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) listCouldScrollAtDown = homeScroll.canScrollVertically(1)
        gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    // =====================================================================
    // Teclas físicas — valem na home, na gaveta de apps e no calendário
    //   Vol↓ próximo · Vol↑ anterior
    //   Selecionar: botão do Google Assistente (se o sistema entregar) ou segurar Vol↓
    //     home: marca a tarefa · gaveta: abre o app/pasta · calendário: alterna mês/semana
    //   Segurar Vol↑: sai (home: desliga o cursor · gaveta/calendário: fecha)
    // =====================================================================

    private fun isVolume(code: Int) =
        code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP

    /** Teclas de busca/assistente, se o aparelho as entregar ao app (no Moto o sistema não entrega). */
    private fun isSelectKey(code: Int) =
        code == KeyEvent.KEYCODE_ASSIST || code == KeyEvent.KEYCODE_VOICE_ASSIST || code == KeyEvent.KEYCODE_SEARCH

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) android.util.Log.d("FocoKeys", "${KeyEvent.keyCodeToString(event.keyCode)} action=${event.action} repeat=${event.repeatCount}")
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isSelectKey(keyCode)) { if (event.repeatCount == 0) navSelect(); return true }
        if (!isVolume(keyCode)) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) {
            longPressHandled = false
            event.startTracking()
        }
        return true
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (!isVolume(keyCode)) return super.onKeyLongPress(keyCode, event)
        longPressHandled = true
        home.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) navSelect() else navExit()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isSelectKey(keyCode)) return true
        if (!isVolume(keyCode)) return super.onKeyUp(keyCode, event)
        if (longPressHandled || event.isCanceled) {
            longPressHandled = false
            return true
        }
        navMove(if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) 1 else -1)
        return true
    }

    private fun navMove(dir: Int) {
        when {
            drawerOpen -> drawer.navMove(dir)
            calendarOpen -> calendar.navMove(dir)
            else -> {
                if (!navMode) setNavMode(true) else todayView.move(dir)
                bumpNavTimeout()
            }
        }
    }

    private fun navSelect() {
        when {
            drawerOpen -> drawer.navSelect()
            calendarOpen -> calendar.toggleMode()
            else -> {
                if (!navMode) setNavMode(true)
                todayView.current()?.let { todayView.animateNext = it.task.id; toggleTask(it) }
                bumpNavTimeout()
            }
        }
    }

    private fun navExit() {
        when {
            drawerOpen -> drawer.toggleHidden() // segurar Vol↑ na lista: mostra/esconde os ocultos
            calendarOpen -> closeCalendar()
            else -> setNavMode(false)
        }
    }

    private fun setNavMode(on: Boolean) {
        navMode = on
        handler.removeCallbacks(exitNavRunnable)
        if (on) bumpNavTimeout()
        if (::todayView.isInitialized) todayView.navMode = on
    }

    private fun bumpNavTimeout() {
        handler.removeCallbacks(exitNavRunnable)
        handler.postDelayed(exitNavRunnable, 5_000)
    }

    // =====================================================================
    // Tarefas (banco em thread de fundo; tela atualizada na principal)
    // =====================================================================

    private fun reloadTasks() {
        today = DayClock.logicalDay(System.currentTimeMillis())
        withTasks { }
    }

    private fun show(list: List<TaskState>) {
        nextExpiry = list.mapNotNull { it.checkedUntil }.minOrNull()
        todayView.setData(list)
    }

    /** A cada minuto (só com a home visível): virou o dia às 3h ou alguma marcação mensal passou das 6 h? */
    private fun onMinuteTick() {
        status.tick()
        if (::progress.isInitialized) progress.update()
        val now = System.currentTimeMillis()
        val expired = nextExpiry?.let { now >= it } ?: false
        if (DayClock.logicalDay(now) != today || expired) reloadTasks()
    }

    /** Executa uma alteração no banco (thread de fundo) e redesenha a lista. */
    private fun withTasks(after: ((List<TaskState>) -> Unit)? = null, change: (TaskStore) -> Unit) {
        io.execute {
            change(tasks)
            val now = System.currentTimeMillis()
            val l = tasks.load(now)
            val total = tasks.focusTotalToday(now)
            runCatching { ReviewAlarm.schedule(applicationContext, tasks) } // próximo aviso de revisão
            runOnUiThread { show(l); focusMinutesToday = total; refreshFocus(); after?.invoke(l) }
        }
    }

    private fun toggleTask(s: TaskState, undoable: Boolean = true) {
        home.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        val r = s.reviewInfo
        val after = { list: List<TaskState> ->
            val now = list.firstOrNull { if (r != null) it.reviewInfo?.id == r.id else it.reviewInfo == null && it.task.id == s.task.id }
            val checked = now != null && ((now.checkedToday && !s.checkedToday) || now.monthCount > s.monthCount)
            if (undoable && checked) showUndo(now!!) else hideUndo()
        }
        withTasks(after) { if (r != null) it.toggleReview(r.id, System.currentTimeMillis()) else it.toggle(s.task, System.currentTimeMillis()) }
    }

    // "✓ Marcada · Desfazer" por alguns segundos depois de marcar (toque sem querer não fica preso)
    private val hideUndoRunnable = Runnable { hideUndo() }
    private fun showUndo(s: TaskState) {
        undoBar.removeCallbacks(hideUndoRunnable)
        undoAction.setOnClickListener { hideUndo(); toggleTask(s, undoable = false) }
        undoBar.visibility = View.VISIBLE
        undoBar.postDelayed(hideUndoRunnable, 4000)
    }
    private fun hideUndo() {
        undoBar.removeCallbacks(hideUndoRunnable)
        undoBar.visibility = View.GONE
    }

    private fun addTask() {
        setNavMode(false)
        TaskDialog.show(this, null) { title, kind, target, study, review ->
            withTasks { it.add(title, kind, target, System.currentTimeMillis(), study, review) }
        }
    }

    private fun taskMenu(s: TaskState, anchor: View) {
        setNavMode(false)
        s.reviewInfo?.let { r ->
            PopupMenu(this, anchor, Gravity.END).apply {
                menu.add(0, 1, 0, getString(R.string.menu_delete_review))
                setOnMenuItemClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage(getString(R.string.confirm_delete_review, s.task.title))
                        .setPositiveButton(getString(R.string.delete)) { _, _ -> withTasks { st -> st.deleteReview(r.id) } }
                        .setNegativeButton(getString(R.string.cancel), null).show()
                    true
                }
            }.show()
            return
        }
        PopupMenu(this, anchor, Gravity.END).apply {
            menu.add(0, 1, 0, getString(if (s.task.pinned) R.string.menu_unpin else R.string.menu_pin))
            if (s.task.study) menu.add(0, 3, 1, getString(R.string.menu_focus, FocusTimer.FOCUS_MIN))
            if (s.task.kind == Kind.DAILY) menu.add(0, 4, 2, getString(R.string.menu_history))
            menu.add(0, 5, 3, getString(R.string.edit))
            menu.add(0, 6, 4, getString(R.string.delete))
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> io.execute {
                        val ok = tasks.setPinned(s.task.id, !s.task.pinned)
                        runOnUiThread { if (!ok) toast(getString(R.string.toast_max_priorities)) }
                        withTasks { }
                    }
                    3 -> startFocus(s.task.id, s.task.title, FocusTimer.FOCUS_MIN, FocusTimer.Phase.FOCUS)
                    4 -> io.execute {
                        val days = tasks.checkinDays(s.task.id)
                        runOnUiThread { HeatmapDialog.show(this@MainActivity, s.task.title, days, today) }
                    }
                    5 -> TaskDialog.show(this@MainActivity, s.task) { title, kind, target, study, review ->
                        withTasks { it.update(s.task.id, title, kind, target, study, review) }
                    }
                    6 -> AlertDialog.Builder(this@MainActivity)
                        .setMessage(getString(R.string.confirm_delete_task, s.task.title))
                        .setPositiveButton(getString(R.string.delete)) { _, _ -> withTasks { it.delete(s.task.id) } }
                        .setNegativeButton(getString(R.string.cancel), null)
                        .show()
                }
                true
            }
        }.show()
    }

    private fun toast(msg: String) = android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()

    // =====================================================================
    // Timer de foco (Pomodoro) — opcional, sessão por sessão
    // =====================================================================

    private var focusMinutesToday = 0

    private fun startFocus(taskId: Long?, title: String, minutes: Int, phase: FocusTimer.Phase) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        FocusTimer.start(this, taskId, title, minutes, phase)
        homeScroll.smoothScrollTo(0, 0)
    }

    private fun refreshFocus() {
        if (!::focusCard.isInitialized) return
        focusCard.bind(FocusTimer.current(this), FocusTimer.lastFinished(this), focusMinutesToday)
    }

    // =====================================================================
    // Comandos digitados na barra de busca
    // =====================================================================

    private fun runCommand(cmd: Command) {
        closeDrawer()
        when (cmd) {
            is Command.AddTask -> withTasks {
                val id = it.add(cmd.title, cmd.kind, cmd.target, System.currentTimeMillis(), cmd.study, cmd.review)
                if (cmd.pinned && !it.setPinned(id, true)) runOnUiThread { toast(getString(R.string.toast_priority_as_task)) }
            }
            is Command.Focus -> startFocus(null, getString(R.string.focus_free), cmd.minutes, FocusTimer.Phase.FOCUS)
            Command.Calendar -> openCalendar()
            Command.Help -> Unit
        }
    }

    // =====================================================================
    // Launcher: voltar nunca fecha a home; tela de ponta a ponta
    // =====================================================================

    private fun onBack() {
        when {
            drawerOpen -> closeDrawer()
            calendarOpen -> closeCalendar()
            else -> setNavMode(false)
        }
    }

    private fun setupBackHandling() {
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { onBack() }
        }
    }

    // Android 13+ usa o OnBackInvokedCallback de setupBackHandling(); este método só roda do 8 ao 12.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Deprecated("Usado só abaixo do Android 13")
    override fun onBackPressed() = onBack()

    @Suppress("DEPRECATION")
    private fun setupEdgeToEdge() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        } else {
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }

    @Suppress("DEPRECATION")
    private fun applyInsets(v: View, insets: WindowInsets): WindowInsets {
        val pad = dp(20)
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            v.setPadding(bars.left + pad, bars.top + dp(12), bars.right + pad, maxOf(bars.bottom, ime.bottom) + dp(12))
        } else {
            v.setPadding(
                insets.systemWindowInsetLeft + pad, insets.systemWindowInsetTop + dp(12),
                insets.systemWindowInsetRight + pad, insets.systemWindowInsetBottom + dp(12)
            )
        }
        return insets
    }

    // =====================================================================
    // Montagem da UI (Views puras, sem XML de layout)
    // =====================================================================

    private fun buildUi() {
        // ---- Home ----
        headerClassic = Prefs.classicHeader(this)
        header = HeaderView(this, headerClassic)
        header.onDateClick = { openCalendar() }
        header.onSettingsClick = { startActivity(Intent(this, SettingsActivity::class.java)) }
        calendar = CalendarView(
            this, io,
            onRequestPermission = { requestPermissions(arrayOf(android.Manifest.permission.READ_CALENDAR), REQ_CALENDAR) },
            onClose = { closeCalendar() },
        ).apply { visibility = View.GONE }

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(header, lp(MATCH, WRAP))

        progress = ProgressRow(this)
        content.addView(progress, lp(MATCH, WRAP).apply { topMargin = dp(14) })
        focusCard = FocusCard(
            this,
            onStart = { id, title, min, phase -> startFocus(id, title, min, phase) },
            onStop = { FocusTimer.stop(this) },
            onDismiss = { FocusTimer.dismissFinished(this) },
            onTimeUp = { FocusTimer.finish(this) },
        )
        content.addView(focusCard, lp(MATCH, WRAP).apply { topMargin = dp(26) })
        todayView = TodayView(
            this, onToggle = ::toggleTask, onAdd = ::addTask, onLongPress = ::taskMenu,
            onFocus = { s -> startFocus(s.task.id, s.task.title, FocusTimer.FOCUS_MIN, FocusTimer.Phase.FOCUS) },
        )
        content.addView(todayView, lp(MATCH, WRAP).apply { topMargin = dp(26); bottomMargin = dp(16) })
        FocusTimer.listener = { runOnUiThread { withTasks { } } }
        header.onTick = ::onMinuteTick

        homeScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(content)
        }

        // Barra de busca: tocar = buscar (abre com teclado). Lista de apps: deslizar para cima.
        val searchBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardGradient(radiusDp = 16)
            lift()
            setPadding(dp(14), 0, dp(10), 0)
            setOnClickListener { openDrawer(true) }
        }
        searchBar.addView(label(">", 17f, Palette.ACCENT, Fonts.mono))
        searchBar.addView(label(getString(R.string.search_hint), 15f, Palette.DIM, Fonts.mono).apply { maxLines = 1 },
            lp(0, WRAP, 1f).apply { marginStart = dp(8) })

        // ROM · RAM · BAT: detalhes de borda, cada um num dos 4 cantos (escolha do usuário)
        fun group() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun edgeRow(start: LinearLayout, end: LinearLayout) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(start, lp(WRAP, WRAP))
            addView(View(this@MainActivity), lp(0, 1, 1f))
            addView(end, lp(WRAP, WRAP))
        }
        val tS = group(); val tE = group(); val bS = group(); val bE = group()
        val edgeTop = edgeRow(tS, tE)
        val edgeBottom = edgeRow(bS, bE)

        home = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        home.addView(edgeTop, lp(MATCH, WRAP).apply { bottomMargin = dp(6) })
        home.addView(homeScroll, lp(MATCH, 0, 1f))
        // Linha de baixo: [ busca ........ ] [♫][🐉][📖][＋]  — compacta, para a lista de tarefas ter mais espaço
        shortcuts = ShortcutBar(this, repo)
        home.addView(shortcuts.media, lp(MATCH, WRAP).apply { topMargin = dp(8) }) // ⏮ ⏯ ⏭ (toque longo no Spotify)
        undoBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBackground(stroke = Palette.BORDER, fill = Palette.CARD_2, radiusDp = 12)
            setPadding(dp(14), dp(4), dp(4), dp(4))
            visibility = View.GONE
            addView(label(getString(R.string.undo_marked), 14f, Palette.TEXT), lp(0, WRAP, 1f))
        }
        undoAction = label(getString(R.string.undo), 14f, Palette.ACCENT, Fonts.medium).apply {
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        undoBar.addView(undoAction)
        home.addView(undoBar, lp(MATCH, WRAP).apply { topMargin = dp(8) })
        val bottomRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bottomRow.addView(searchBar, lp(0, dp(48), 1f))
        bottomRow.addView(shortcuts, lp(WRAP, WRAP).apply { marginStart = dp(8) })
        home.addView(bottomRow, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        home.addView(edgeBottom, lp(MATCH, WRAP).apply { topMargin = dp(8) })
        status = StatusIndicators(this, io, tS, tE, bS, bE, edgeTop, edgeBottom)

        // ---- Gaveta ----
        drawer = DrawerView(this, repo, onClose = { closeDrawer() }, onCommand = ::runCommand).apply { visibility = View.GONE }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Palette.BG)
            addView(home, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(drawer, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(calendar, FrameLayout.LayoutParams(MATCH, MATCH))
            setOnApplyWindowInsetsListener(::applyInsets)
        }
        setContentView(root)
        setNavMode(false)
    }

    companion object {
        private const val REQ_CALENDAR = 10
        private const val REQ_NOTIF = 11
        private const val REQ_HOME = 12
        const val EXTRA_SHOW_HIDDEN = "show_hidden"
    }
}
