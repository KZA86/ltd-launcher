package com.focolauncher.app.data

import com.focolauncher.app.R
import android.database.sqlite.SQLiteDatabase
import java.time.LocalDate

/**
 * Revisão espaçada: ao concluir uma tarefa com lembrete de revisão, o Foco agenda revisões
 * nos intervalos escolhidos, contados a partir do dia em que a tarefa foi feita.
 */
enum class ReviewStep(val code: String, val label: Int) { // label = id do texto (R.string.step_*)
    D1("1d", R.string.step_1d),
    D3("3d", R.string.step_3d),
    D7("7d", R.string.step_7d),
    D15("15d", R.string.step_15d),
    M1("1m", R.string.step_1m),
    M1H("45d", R.string.step_45d),
    M2("2m", R.string.step_2m);

    /** Data da revisão a partir do dia em que a tarefa foi feita. */
    fun dueFrom(studied: LocalDate): LocalDate = when (this) {
        D1 -> studied.plusDays(1)
        D3 -> studied.plusDays(3)
        D7 -> studied.plusDays(7)
        D15 -> studied.plusDays(15)
        M1 -> studied.plusMonths(1)
        M1H -> studied.plusMonths(1).plusDays(15)
        M2 -> studied.plusMonths(2)
    }

    companion object {
        fun parse(csv: String?): Set<ReviewStep> =
            csv.orEmpty().split(',').mapNotNull { c -> entries.firstOrNull { it.code == c.trim() } }.toSortedSet()

        fun encode(steps: Set<ReviewStep>): String = steps.sorted().joinToString(",") { it.code }
    }
}

/** Revisão que aparece na home (vencida ou de hoje). */
data class ReviewInfo(val id: Long, val step: ReviewStep, val overdueDays: Int)

object ReviewTables {
    /** v5: plano de revisão na tarefa + tabela de revisões agendadas. */
    fun migrateV5(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE task ADD COLUMN review TEXT")
        db.execSQL(
            "CREATE TABLE review(id INTEGER PRIMARY KEY AUTOINCREMENT, task_id INTEGER, title TEXT NOT NULL, " +
                "step TEXT NOT NULL, studied INTEGER NOT NULL, due INTEGER NOT NULL, done_day INTEGER)"
        )
        db.execSQL("CREATE INDEX review_due ON review(due)")
    }
}
