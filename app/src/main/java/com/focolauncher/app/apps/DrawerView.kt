package com.focolauncher.app.apps

import com.focolauncher.app.R
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import com.focolauncher.app.data.Folder
import com.focolauncher.app.ui.Fonts
import com.focolauncher.app.ui.MATCH
import com.focolauncher.app.ui.Palette
import com.focolauncher.app.ui.WRAP
import com.focolauncher.app.ui.cardBackground
import com.focolauncher.app.ui.cardGradient
import com.focolauncher.app.ui.dp
import com.focolauncher.app.ui.label
import com.focolauncher.app.ui.lp

/**
 * Gaveta de apps: busca no topo, lista alfabética com índice de letras na lateral,
 * pastas criadas pelo usuário no topo e apps ocultos no fim.
 * Toque longo num app: mover para pasta, nova pasta, tirar da pasta, ocultar, info, desinstalar.
 * Toque longo numa pasta: renomear ou apagar.
 */
class DrawerView(
    context: Context,
    private val repo: AppRepository,
    private val onClose: () -> Unit,
    private val onCommand: (com.focolauncher.app.commands.Command) -> Unit,
) : LinearLayout(context) {

    private sealed class Row {
        data class Section(val title: String) : Row()
        data class FolderRow(val folder: Folder, val count: Int, val open: Boolean) : Row()
        data class AppRow(val app: AppEntry, val indent: Boolean, val hint: String?, val dim: Boolean) : Row()
        data class Letter(val c: Char) : Row()
        data class CommandRow(val cmd: com.focolauncher.app.commands.Command) : Row()
        data class HelpRow(val syntax: String, val what: String) : Row()
    }

    private var rows: List<Row> = emptyList()
    private var showIcons = com.focolauncher.app.ui.Prefs.drawerIcons(context)
    private val openFolders = mutableSetOf<Long>()
    /** Lista de ocultos à mostra (só depois de segurar Vol↑ e, se houver, digitar a senha). */
    private var revealHidden = false
    private var letterPos: Map<Char, Int> = emptyMap()
    /** Linha destacada pelo volume (-1 = nenhuma). */
    private var cursor = -1

    val search: EditText
    private val list: ListView
    private val index: LinearLayout
    private val adapter = Adapter()

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.BG)

        // ---- Campo de busca ----
        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = context.cardGradient(radiusDp = 16)
            setPadding(context.dp(14), context.dp(4), context.dp(14), context.dp(4))
        }
        bar.addView(context.label(">", 18f, Palette.ACCENT, Fonts.mono))
        search = EditText(context).apply {
            hint = context.getString(R.string.drawer_hint)
            setHintTextColor(Palette.DIM)
            setTextColor(Palette.TEXT)
            textSize = 17f
            typeface = Fonts.mono
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(context.dp(10), context.dp(10), 0, context.dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) = refresh()
            })
            setOnEditorActionListener { _, _, ev ->
                // Enter físico chega duas vezes (apertar e soltar): só age no "apertar"
                if (ev != null && ev.action != android.view.KeyEvent.ACTION_DOWN) return@setOnEditorActionListener true
                // Enter abre a primeira sugestão
                val first = rows.firstOrNull { it is Row.CommandRow || it is Row.AppRow }
                if (first != null) onRowClick(first)
                true
            }
        }
        bar.addView(search, lp(0, WRAP, 1f))
        addView(bar, lp(MATCH, WRAP).apply { bottomMargin = context.dp(8) })

        // ---- Lista + índice ----
        val body = FrameLayout(context)
        list = ListView(context).apply {
            adapter = this@DrawerView.adapter
            divider = null
            selector = context.getDrawable(android.R.color.transparent)
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(0, 0, context.dp(28), context.dp(8))
            clipToPadding = false
            setOnItemClickListener { _, _, pos, _ -> onRowClick(rows[pos]) }
            setOnItemLongClickListener { _, view, pos, _ -> onRowLongClick(rows[pos], view); true }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(v: AbsListView, state: Int) {
                    if (state == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) hideKeyboard()
                }
                override fun onScroll(v: AbsListView, first: Int, visible: Int, total: Int) = Unit
            })
        }
        body.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))

        index = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setOnTouchListener { v, e -> onIndexTouch(v, e) }
        }
        body.addView(index, FrameLayout.LayoutParams(context.dp(26), MATCH, Gravity.END))
        addView(body, lp(MATCH, 0, 1f))

        refresh()
    }

    /** Lista pode voltar para cima? (usado para fechar a gaveta com gesto para baixo) */
    fun isAtTop(): Boolean =
        list.firstVisiblePosition == 0 && (list.getChildAt(0)?.top ?: 0) >= list.paddingTop

    fun reset() {
        search.setText("")
        openFolders.clear()
        revealHidden = false
        cursor = -1
        list.setSelection(0)
    }

    fun showKeyboard() {
        search.requestFocus()
        context.getSystemService(InputMethodManager::class.java)
            .showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
    }

    fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
    }

    // =====================================================================
    // Navegação pelo volume / botão de seleção
    // =====================================================================

    private fun selectable(r: Row) = r is Row.AppRow || r is Row.FolderRow || r is Row.CommandRow

    /** Move o destaque para a próxima/anterior linha selecionável (dá a volta). */
    fun navMove(dir: Int) {
        hideKeyboard()
        if (rows.none(::selectable)) return
        var i = if (cursor < 0) (if (dir > 0) -1 else rows.size) else cursor
        do { i = (i + dir + rows.size) % rows.size } while (!selectable(rows[i]))
        cursor = i
        adapter.notifyDataSetChanged()
        if (i < list.firstVisiblePosition || i > list.lastVisiblePosition - 1) list.setSelectionFromTop(i, list.height / 3)
    }

    /** Abre o app / abre-fecha a pasta destacada. */
    fun navSelect() {
        if (cursor < 0) { navMove(1); return }
        onRowClick(rows[cursor])
    }

    // =====================================================================
    // Montagem das linhas
    // =====================================================================

    fun refresh() {
        showIcons = com.focolauncher.app.ui.Prefs.drawerIcons(context)
        val q = search.text?.toString().orEmpty()
        val out = mutableListOf<Row>()
        val folderName = repo.folders.associate { it.id to it.name }

        if (q.isNotBlank()) {
            when (val cmd = com.focolauncher.app.commands.CommandParser.parse(q)) {
                null -> Unit
                com.focolauncher.app.commands.Command.Help -> {
                    out += Row.Section(context.getString(R.string.drawer_commands))
                    com.focolauncher.app.commands.CommandParser.help(context).forEach { (a, b) -> out += Row.HelpRow(a, b) }
                }
                else -> { out += Row.Section(context.getString(R.string.drawer_command)); out += Row.CommandRow(cmd) }
            }
            repo.search(q).forEach { out += Row.AppRow(it, false, repo.folderOf[it.key]?.let(folderName::get), false) }
            if (out.isEmpty()) out += Row.Section(context.getString(R.string.drawer_none))
        } else {
            val visible = repo.apps.filter { it.key !in repo.hidden }
            if (repo.folders.isNotEmpty()) {
                out += Row.Section(context.getString(R.string.drawer_folders))
                for (f in repo.folders) {
                    val inside = visible.filter { repo.folderOf[it.key] == f.id }
                    val open = f.id in openFolders
                    out += Row.FolderRow(f, inside.size, open)
                    if (open) inside.forEach { out += Row.AppRow(it, true, null, false) }
                }
            }
            var last: Char? = null
            for (app in visible.filter { repo.folderOf[it.key] == null || folderName[repo.folderOf[it.key]] == null }) {
                val c = letterOf(app)
                if (c != last) { out += Row.Letter(c); last = c }
                out += Row.AppRow(app, false, null, false)
            }
            // ocultos nunca aparecem na lista normal: só depois de segurar Vol↑ (ver toggleHidden)
            if (revealHidden) {
                out += Row.Section(context.getString(R.string.drawer_hidden_section))
                repo.apps.filter { it.key in repo.hidden }.forEach { out += Row.AppRow(it, false, null, true) }
            }
        }
        rows = out
        letterPos = buildMap { out.forEachIndexed { i, r -> if (r is Row.Letter) put(r.c, i) } }
        if (cursor >= rows.size || (cursor >= 0 && !selectable(rows[cursor]))) cursor = -1
        adapter.notifyDataSetChanged()
        buildIndex(q.isBlank())
    }

    private fun letterOf(app: AppEntry): Char =
        app.norm.firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'

    private fun buildIndex(visible: Boolean) {
        index.removeAllViews()
        index.visibility = if (visible && letterPos.isNotEmpty()) VISIBLE else GONE
        for (c in letterPos.keys) {
            index.addView(context.label(c.toString(), 11f, Palette.MUTED, Fonts.mono).apply {
                gravity = Gravity.CENTER
                tag = c
            }, lp(MATCH, WRAP))
        }
    }

    private fun onIndexTouch(v: View, e: MotionEvent): Boolean {
        if (index.childCount == 0) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                hideKeyboard()
                // procura a letra mais próxima do dedo
                var best: View? = null
                var bestDist = Int.MAX_VALUE
                for (i in 0 until index.childCount) {
                    val child = index.getChildAt(i)
                    val center = child.top + child.height / 2
                    val d = kotlin.math.abs(center - e.y.toInt())
                    if (d < bestDist) { bestDist = d; best = child }
                }
                val c = best?.tag as? Char ?: return true
                letterPos[c]?.let { list.setSelectionFromTop(it, 0) }
                for (i in 0 until index.childCount) {
                    (index.getChildAt(i) as TextView).setTextColor(
                        if (index.getChildAt(i) === best) Palette.ACCENT else Palette.MUTED
                    )
                }
                v.parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                for (i in 0 until index.childCount) (index.getChildAt(i) as TextView).setTextColor(Palette.MUTED)
            }
        }
        return true
    }

    // =====================================================================
    // Ações
    // =====================================================================

    private fun launch(app: AppEntry) {
        hideKeyboard()
        if (repo.launch(app)) onClose()
    }

    private fun onRowClick(row: Row) {
        when (row) {
            is Row.AppRow -> launch(row.app)
            is Row.FolderRow -> {
                if (!openFolders.add(row.folder.id)) openFolders.remove(row.folder.id)
                refresh()
            }
            is Row.CommandRow -> { hideKeyboard(); onCommand(row.cmd) }
            else -> Unit
        }
    }

    private fun onRowLongClick(row: Row, anchor: View) {
        when (row) {
            is Row.AppRow -> appMenu(row.app, anchor)
            is Row.FolderRow -> folderMenu(row.folder, anchor)
            else -> Unit
        }
    }

    private fun appMenu(app: AppEntry, anchor: View) {
        hideKeyboard()
        val inFolder = repo.folderOf[app.key]
        val isHidden = app.key in repo.hidden
        val extras = buildList {
            add(AppMenu.Item(context.getString(R.string.app_move)) { chooseFolder(app) })
            add(AppMenu.Item(context.getString(R.string.app_new_folder)) {
                askName(context.getString(R.string.folder_new), "") { name ->
                    repo.edit { db -> db.setAppFolder(app.key, db.createFolder(name)) }
                }
            })
            if (inFolder != null) add(AppMenu.Item(context.getString(R.string.app_out_folder)) {
                repo.edit { it.setAppFolder(app.key, null) }
            })
            add(AppMenu.Item(context.getString(if (isHidden) R.string.app_show else R.string.app_hide)) {
                repo.edit { it.setHidden(app.key, !isHidden) }
                if (!isHidden) android.widget.Toast.makeText(context, R.string.hidden_hint, android.widget.Toast.LENGTH_LONG).show()
            })
        }
        AppMenu.show(context, anchor, app, extras)
    }

    /** Segurar Vol↑ na lista: mostra/esconde os apps ocultos (pede a senha, se houver). */
    fun toggleHidden() {
        if (revealHidden) { revealHidden = false; refresh(); return }
        if (repo.apps.none { it.key in repo.hidden }) {
            android.widget.Toast.makeText(context, R.string.hidden_none, android.widget.Toast.LENGTH_SHORT).show(); return
        }
        HiddenLock.unlock(context) {
            revealHidden = true
            search.setText("")
            refresh()
            list.post { list.setSelection(rows.lastIndex) }
        }
    }

    private fun folderMenu(folder: Folder, anchor: View) {
        PopupMenu(context, anchor, Gravity.END).apply {
            menu.add(0, 1, 0, context.getString(R.string.folder_rename))
            menu.add(0, 2, 1, context.getString(R.string.folder_delete))
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> askName(context.getString(R.string.folder_rename_title), folder.name) { name -> repo.edit { it.renameFolder(folder.id, name) } }
                    2 -> AlertDialog.Builder(context)
                        .setMessage(context.getString(R.string.folder_delete_confirm, folder.name))
                        .setPositiveButton(context.getString(R.string.delete)) { _, _ -> repo.edit { it.deleteFolder(folder.id) } }
                        .setNegativeButton(context.getString(R.string.cancel), null)
                        .show()
                }
                true
            }
        }.show()
    }

    private fun chooseFolder(app: AppEntry) {
        val folders = repo.folders
        val names = folders.map { it.name } + context.getString(R.string.folder_new_item)
        AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.folder_move_title, app.label))
            .setItems(names.toTypedArray()) { _, which ->
                if (which == folders.size) {
                    askName(context.getString(R.string.folder_new), "") { name ->
                        repo.edit { db -> db.setAppFolder(app.key, db.createFolder(name)) }
                    }
                } else {
                    val f = folders[which]
                    openFolders += f.id
                    repo.edit { it.setAppFolder(app.key, f.id) }
                }
            }
            .show()
    }

    private fun askName(title: String, initial: String, onOk: (String) -> Unit) {
        val input = EditText(context).apply {
            setText(initial)
            setSelection(initial.length)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val box = FrameLayout(context).apply {
            setPadding(context.dp(20), context.dp(8), context.dp(20), 0)
            addView(input)
        }
        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(context.getString(R.string.ok)) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) onOk(name)
            }
            .setNegativeButton(context.getString(R.string.cancel), null)
            .show()
        input.requestFocus()
    }

    // =====================================================================
    // Adapter (cada linha é um TextView; reaproveitado por tipo)
    // =====================================================================

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 6
        override fun getItemViewType(position: Int) = when (rows[position]) {
            is Row.Section -> 0
            is Row.FolderRow -> 1
            is Row.AppRow -> 2
            is Row.Letter -> 3
            is Row.CommandRow -> 4
            is Row.HelpRow -> 5
        }
        override fun isEnabled(position: Int) = rows[position].let { it !is Row.Section && it !is Row.Letter && it !is Row.HelpRow }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val tv = (convertView as? TextView) ?: TextView(context).apply {
                includeFontPadding = false
                isSingleLine = true
            }
            when (val r = rows[position]) {
                is Row.Section -> tv.style(r.title, 11f, Palette.MUTED, Fonts.mono, top = 16, bottom = 6).also {
                    tv.letterSpacing = 0.12f
                }
                is Row.Letter -> tv.style(r.c.toString(), 12f, Palette.ACCENT, Fonts.mono, top = 14, bottom = 4)
                is Row.FolderRow -> {
                    tv.style("", 18f, Palette.TEXT, Fonts.medium, top = 10, bottom = 10)
                    tv.text = arrowText(if (r.open) "▾ " else "▸ ", "${r.folder.name}  ", "${r.count}")
                }
                is Row.AppRow -> {
                    val txt = if (r.hint != null) "${r.app.label}   · ${r.hint}" else r.app.label
                    tv.style(
                        txt, 18f, if (r.dim) Palette.DIM else Palette.TEXT, Fonts.regular,
                        top = 10, bottom = 10, start = if (r.indent) 22 else 0
                    )
                }
                is Row.CommandRow -> {
                    tv.style("", 17f, Palette.TEXT, Fonts.medium, top = 12, bottom = 12)
                    tv.text = arrowText("↵ ", r.cmd.describe(context), "")
                }
                is Row.HelpRow -> {
                    tv.style("", 14f, Palette.TEXT, Fonts.mono, top = 6, bottom = 6)
                    tv.text = arrowText("› ", r.syntax.padEnd(12), r.what)
                }
            }
            tv.letterSpacing = if (rows[position] is Row.Section) 0.12f else 0f
            tv.layoutParams = AbsListView.LayoutParams(MATCH, WRAP)
            // ícone do app à esquerda (opção em Configurações)
            val icon = (rows[position] as? Row.AppRow)?.takeIf { showIcons }?.let { repo.icon(it.app) }
            icon?.setBounds(0, 0, context.dp(28), context.dp(28))
            tv.setCompoundDrawablesRelative(icon, null, null, null)
            tv.compoundDrawablePadding = context.dp(14)
            tv.background = if (position == cursor)
                context.cardBackground(stroke = Palette.ACCENT, fill = Palette.ACCENT_SOFT, radiusDp = 10) else null
            return tv
        }

        /** Seta roxa + nome + contador discreto. */
        private fun arrowText(arrow: String, name: String, count: String): CharSequence =
            android.text.SpannableStringBuilder().apply {
                append(arrow, android.text.style.ForegroundColorSpan(Palette.ACCENT), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                append(name)
                append(count, android.text.style.ForegroundColorSpan(Palette.MUTED), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }

        private fun TextView.style(
            t: String, sp: Float, color: Int, face: android.graphics.Typeface,
            top: Int, bottom: Int, start: Int = 0,
        ) {
            text = t
            textSize = sp
            setTextColor(color)
            typeface = face
            setPadding(context.dp(start + 4), context.dp(top), context.dp(4), context.dp(bottom))
        }
    }
}
