package com.focolauncher.app.commands

import com.focolauncher.app.data.Kind

/** Comandos digitados na barra de busca. Sem prefixo, a barra é só busca de apps. */
sealed class Command {
    data class AddTask(
        val title: String, val kind: Kind, val target: Int = 0,
        val pinned: Boolean = false, val study: Boolean = false,
        val review: Set<com.focolauncher.app.data.ReviewStep> = emptySet(),
    ) : Command()
    data class Focus(val minutes: Int) : Command()
    object Calendar : Command()
    object Help : Command()

    /** Texto mostrado na linha de sugestão ("↵ ..."), no idioma do aparelho. */
    fun describe(c: android.content.Context): String = when (this) {
        is AddTask -> when {
            pinned -> c.getString(com.focolauncher.app.R.string.cmd_new_priority, title)
            review.isNotEmpty() -> c.getString(com.focolauncher.app.R.string.cmd_new_review, title)
            study -> c.getString(com.focolauncher.app.R.string.cmd_new_study, title)
            kind == Kind.DAILY -> c.getString(com.focolauncher.app.R.string.cmd_new_daily, title)
            kind == Kind.MONTHLY -> c.getString(com.focolauncher.app.R.string.cmd_new_monthly, title, target)
            else -> c.getString(com.focolauncher.app.R.string.cmd_new_task, title)
        }
        is Focus -> c.getString(com.focolauncher.app.R.string.cmd_focus, minutes)
        Calendar -> c.getString(com.focolauncher.app.R.string.cmd_calendar)
        Help -> c.getString(com.focolauncher.app.R.string.cmd_help)
    }
}

object CommandParser {

    /** Linhas da ajuda (comando → o que faz), no idioma do aparelho. */
    fun help(c: android.content.Context): List<Pair<String, String>> =
        c.resources.getStringArray(com.focolauncher.app.R.array.cmd_help_rows).map {
            it.substringBefore('|') to it.substringAfter('|')
        }

    /** Palavras aceitas nos dois idiomas. */
    private val HELP_WORDS = setOf("?", "help", "ajuda")
    private val CALENDAR_WORDS = setOf("calendar", "agenda")
    private val FOCUS_WORDS = listOf("focus", "foco")

    fun parse(raw: String): Command? {
        val input = raw.trim()
        if (input.isEmpty()) return null
        val lower = input.lowercase()
        if (lower in HELP_WORDS) return Command.Help
        if (lower in CALENDAR_WORDS) return Command.Calendar
        val focusWord = FOCUS_WORDS.firstOrNull { lower == it || lower.startsWith("$it ") }
        if (focusWord != null) {
            val n = lower.removePrefix(focusWord).trim()
            if (n.isEmpty()) return Command.Focus(25)
            return n.toIntOrNull()?.takeIf { it in 1..180 }?.let { Command.Focus(it) }
        }
        // prefixo de uma letra + espaço + texto
        if (input.length < 3 || input[1] != ' ') return null
        val text = input.substring(2).trim()
        if (text.isEmpty()) return null
        return when (input[0].lowercaseChar()) {
            't' -> Command.AddTask(text, Kind.ONCE)
            'p' -> Command.AddTask(text, Kind.ONCE, pinned = true)
            'e', 's' -> Command.AddTask(text, Kind.ONCE, study = true) // e = estudo, s = study
            'r' -> Command.AddTask(text, Kind.ONCE, study = true, review = com.focolauncher.app.data.ReviewStep.entries.toSet())
            'd' -> Command.AddTask(text, Kind.DAILY)
            'm' -> {
                val parts = text.split(' ')
                val n = parts.last().toIntOrNull()
                if (n != null && parts.size > 1) Command.AddTask(parts.dropLast(1).joinToString(" "), Kind.MONTHLY, n.coerceIn(1, 31))
                else Command.AddTask(text, Kind.MONTHLY, 10)
            }
            else -> null
        }
    }
}
