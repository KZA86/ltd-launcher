package com.focolauncher.app.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

enum class Kind(val code: String) {
    ONCE("once"),        // tarefa do dia: some no dia seguinte depois de feita
    DAILY("daily"),      // meta diária: 1 marcação por dia (o dia vira às 3h), conta streak
    MONTHLY("monthly");  // meta do mês: N marcações no mês; cada marcação some 6 h depois

    companion object {
        fun of(code: String) = entries.firstOrNull { it.code == code } ?: ONCE
    }
}

data class Task(
    val id: Long,
    val title: String,
    val kind: Kind,
    val target: Int,       // só para MONTHLY
    val doneDay: Long?,    // só para ONCE (epochDay em que foi feita)
    val pinned: Boolean = false, // prioridade do dia (máx. 3, aparecem no topo)
    val study: Boolean = false,  // tarefa de estudo: permite sessões de foco (Pomodoro)
    val review: Set<ReviewStep> = emptySet(), // lembretes de revisão ao concluir (só tarefas de hoje)
)

/** Tarefa + estado calculado para agora. */
data class TaskState(
    val task: Task,
    val checkedToday: Boolean,
    val streak: Int = 0,
    val best: Int = 0,
    val monthCount: Int = 0,
    val checkedUntil: Long? = null, // MONTHLY: quando a marcação atual deixa de aparecer (ms)
    val focusMinutesToday: Int = 0, // minutos de foco (Pomodoro) concluídos hoje
    val reviewInfo: ReviewInfo? = null, // != null: este item é uma revisão agendada, não uma tarefa
)

/** Mapa de calor: quais dias (epochDay) foram marcados, para a meta diária. */
object Heatmap {
    /** Semanas completas (domingo a sábado) terminando na semana de [today]; cada célula = dia ou null (futuro). */
    fun grid(today: LocalDate, weeks: Int): List<List<LocalDate?>> {
        val lastSunday = today.minusDays((today.dayOfWeek.value % 7).toLong())
        val start = lastSunday.minusWeeks((weeks - 1).toLong())
        return (0 until weeks).map { w ->
            (0 until 7).map { d -> start.plusDays((w * 7 + d).toLong()).takeIf { !it.isAfter(today) } }
        }
    }
}

/**
 * "Dia" do app: vira às 3h da manhã, não à meia-noite.
 * Marcar à 1h conta para o dia anterior (você ainda não dormiu).
 */
object DayClock {
    const val BOUNDARY_HOUR = 3L

    fun logicalDay(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(nowMs).atZone(zone).minusHours(BOUNDARY_HOUR).toLocalDate()
}

/** Meta mensal: cada marcação fica visível por 6 h; depois o quadrado volta a ficar vazio (o total do mês fica). */
object MonthlyRule {
    const val VISIBLE_MS = 6L * 60 * 60 * 1000

    fun checkedUntil(marks: Collection<Long>, nowMs: Long): Long? =
        marks.maxOrNull()?.plus(VISIBLE_MS)?.takeIf { it > nowMs }

    /** Marcações no mês corrente (mês do dia lógico). */
    fun countInMonth(marks: Collection<Long>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Int {
        val ym = YearMonth.from(DayClock.logicalDay(nowMs, zone))
        return marks.count { YearMonth.from(DayClock.logicalDay(it, zone)) == ym }
    }
}

/** Cálculo de streak (sem Android: testável com JUnit). Dias em epochDay. */
object Streak {
    /** Dias seguidos até hoje. Se hoje ainda não foi marcado, a sequência até ontem continua valendo. */
    fun current(days: Set<Long>, today: Long): Int {
        var d = if (today in days) today else today - 1
        var n = 0
        while (d in days) { n++; d-- }
        return n
    }

    /** Maior sequência de dias seguidos de todo o histórico. */
    fun best(days: Collection<Long>): Int {
        var best = 0
        var run = 0
        var prev: Long? = null
        for (d in days.toSortedSet()) {
            run = if (prev != null && d == prev + 1) run + 1 else 1
            if (run > best) best = run
            prev = d
        }
        return best
    }
}

/** Tabelas de tarefas no mesmo banco (foco.db, versão 2). */
object TaskTables {
    fun create(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE task(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, " +
                "kind TEXT NOT NULL, target INTEGER NOT NULL DEFAULT 0, created INTEGER NOT NULL, " +
                "done_day INTEGER, archived INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE TABLE checkin(task_id INTEGER NOT NULL, day INTEGER NOT NULL, PRIMARY KEY(task_id, day))")
        createMarks(db)
        migrateV4(db)
        ReviewTables.migrateV5(db)
    }

    /** v4: prioridade e estudo nas tarefas; sessões de foco. */
    fun migrateV4(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE task ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE task ADD COLUMN study INTEGER NOT NULL DEFAULT 0")
        createFocus(db)
    }

    fun createFocus(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE focus(task_id INTEGER, day INTEGER NOT NULL, minutes INTEGER NOT NULL, ended INTEGER NOT NULL)")
    }

    /** v3: marcações com horário (meta mensal). */
    fun createMarks(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE mark(task_id INTEGER NOT NULL, ts INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX mark_task ON mark(task_id, ts)")
    }

    /** Migração v2 -> v3: check-ins antigos de metas mensais viram marcações ao meio-dia daquele dia. */
    fun migrateMonthlyToMarks(db: SQLiteDatabase) {
        createMarks(db)
        val zone = ZoneId.systemDefault()
        db.rawQuery(
            "SELECT c.task_id, c.day FROM checkin c JOIN task t ON t.id = c.task_id WHERE t.kind = 'monthly'", null
        ).use { c ->
            while (c.moveToNext()) {
                val ts = LocalDate.ofEpochDay(c.getLong(1)).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                db.execSQL("INSERT INTO mark(task_id, ts) VALUES(?, ?)", arrayOf<Any>(c.getLong(0), ts))
            }
        }
        db.execSQL("DELETE FROM checkin WHERE task_id IN (SELECT id FROM task WHERE kind = 'monthly')")
    }
}

class TaskStore(private val db: Db) {

    fun load(nowMs: Long): List<TaskState> {
        val t = DayClock.logicalDay(nowMs).toEpochDay()
        val r = db.readableDatabase
        val tasks = r.rawQuery(
            "SELECT id, title, kind, target, done_day, pinned, study, review FROM task WHERE archived = 0 " +
                "AND (kind != 'once' OR done_day IS NULL OR done_day >= ?) ORDER BY id",
            arrayOf("$t")
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Task(
                        id = c.getLong(0), title = c.getString(1), kind = Kind.of(c.getString(2)),
                        target = c.getInt(3), doneDay = if (c.isNull(4)) null else c.getLong(4),
                        pinned = c.getInt(5) == 1, study = c.getInt(6) == 1,
                        review = ReviewStep.parse(c.getString(7)),
                    )
                )
            }
        }
        val focus = focusToday(r, t)
        return reviewsDue(r, t) + tasks.map { task ->
            val s = when (task.kind) {
                Kind.ONCE -> TaskState(task, checkedToday = task.doneDay != null)
                Kind.DAILY -> {
                    val days = checkins(r, task.id)
                    TaskState(task, t in days, Streak.current(days, t), Streak.best(days))
                }
                Kind.MONTHLY -> {
                    val marks = marks(r, task.id)
                    val until = MonthlyRule.checkedUntil(marks, nowMs)
                    TaskState(
                        task, checkedToday = until != null,
                        monthCount = MonthlyRule.countInMonth(marks, nowMs), checkedUntil = until,
                    )
                }
            }
            s.copy(focusMinutesToday = focus[task.id] ?: 0)
        }
    }

    /** Revisões vencidas ou de hoje (e as feitas hoje, para aparecerem riscadas até o dia virar). */
    private fun reviewsDue(r: SQLiteDatabase, today: Long): List<TaskState> =
        r.rawQuery(
            "SELECT id, task_id, title, step, due, done_day FROM review " +
                "WHERE due <= ? AND (done_day IS NULL OR done_day >= ?) ORDER BY due, id",
            arrayOf("$today", "$today")
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val step = ReviewStep.parse(c.getString(3)).firstOrNull() ?: continue
                    val info = ReviewInfo(c.getLong(0), step, (today - c.getLong(4)).toInt())
                    add(TaskState(
                        Task(id = -c.getLong(0), title = c.getString(2), kind = Kind.ONCE, target = 0, doneDay = null),
                        checkedToday = !c.isNull(5), reviewInfo = info,
                    ))
                }
            }
        }

    /** Marca/desmarca uma revisão como feita hoje. */
    fun toggleReview(reviewId: Long, nowMs: Long) {
        val t = DayClock.logicalDay(nowMs).toEpochDay()
        db.writableDatabase.execSQL(
            "UPDATE review SET done_day = CASE WHEN done_day IS NULL THEN ? ELSE NULL END WHERE id = ?",
            arrayOf<Any>(t, reviewId)
        )
    }

    fun deleteReview(reviewId: Long) {
        db.writableDatabase.delete("review", "id = ?", arrayOf("$reviewId"))
    }

    /** Próxima data (epochDay) com revisão pendente, a partir de hoje; null se não há. */
    fun nextReviewDay(fromDay: Long): Long? =
        db.readableDatabase.rawQuery("SELECT MIN(due) FROM review WHERE done_day IS NULL AND due >= ?", arrayOf("$fromDay"))
            .use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }

    /** Quantas revisões pendentes vencem até [day] (inclui atrasadas). */
    fun pendingReviewsUntil(day: Long): Int =
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM review WHERE done_day IS NULL AND due <= ?", arrayOf("$day"))
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private fun focusToday(r: SQLiteDatabase, day: Long): Map<Long, Int> =
        r.rawQuery("SELECT task_id, SUM(minutes) FROM focus WHERE day = ? AND task_id IS NOT NULL GROUP BY task_id", arrayOf("$day")).use { c ->
            buildMap { while (c.moveToNext()) put(c.getLong(0), c.getInt(1)) }
        }

    /** Total de minutos de foco hoje (todas as tarefas, inclusive sessões sem tarefa). */
    fun focusTotalToday(nowMs: Long): Int =
        db.readableDatabase.rawQuery("SELECT COALESCE(SUM(minutes), 0) FROM focus WHERE day = ?",
            arrayOf("${DayClock.logicalDay(nowMs).toEpochDay()}")).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    fun addFocus(taskId: Long?, minutes: Int, endedMs: Long) {
        db.writableDatabase.insert("focus", null, ContentValues().apply {
            if (taskId != null) put("task_id", taskId) else putNull("task_id")
            put("day", DayClock.logicalDay(endedMs).toEpochDay()); put("minutes", minutes); put("ended", endedMs)
        })
    }

    /** Dias marcados de uma meta diária (para o mapa de calor). */
    fun checkinDays(taskId: Long): Set<Long> = checkins(db.readableDatabase, taskId)

    fun pinnedCount(): Int =
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM task WHERE pinned = 1 AND archived = 0", null)
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    /** Fixa/desafixa como prioridade. Retorna false se já há 3 prioridades. */
    fun setPinned(id: Long, pinned: Boolean): Boolean {
        if (pinned && pinnedCount() >= 3) return false
        db.writableDatabase.update("task", ContentValues().apply { put("pinned", if (pinned) 1 else 0) }, "id = ?", arrayOf("$id"))
        return true
    }

    private fun marks(r: SQLiteDatabase, id: Long): List<Long> =
        r.rawQuery("SELECT ts FROM mark WHERE task_id = ?", arrayOf("$id")).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }

    private fun checkins(r: SQLiteDatabase, id: Long): Set<Long> =
        r.rawQuery("SELECT day FROM checkin WHERE task_id = ?", arrayOf("$id")).use { c ->
            buildSet { while (c.moveToNext()) add(c.getLong(0)) }
        }

    fun add(title: String, kind: Kind, target: Int, nowMs: Long, study: Boolean = false, review: Set<ReviewStep> = emptySet()): Long =
        db.writableDatabase.insert("task", null, ContentValues().apply {
            put("title", title); put("kind", kind.code); put("target", target); put("study", if (study) 1 else 0)
            put("review", ReviewStep.encode(if (kind == Kind.ONCE) review else emptySet()))
            put("created", DayClock.logicalDay(nowMs).toEpochDay())
        })

    fun update(id: Long, title: String, kind: Kind, target: Int, study: Boolean, review: Set<ReviewStep>) {
        db.writableDatabase.update("task", ContentValues().apply {
            put("title", title); put("kind", kind.code); put("target", target); put("study", if (study) 1 else 0)
            put("review", ReviewStep.encode(if (kind == Kind.ONCE) review else emptySet()))
        }, "id = ?", arrayOf("$id"))
    }

    fun delete(id: Long) {
        db.writableDatabase.apply {
            delete("checkin", "task_id = ?", arrayOf("$id"))
            delete("mark", "task_id = ?", arrayOf("$id"))
            delete("focus", "task_id = ?", arrayOf("$id"))
            delete("review", "task_id = ? AND done_day IS NULL", arrayOf("$id"))
            delete("task", "id = ?", arrayOf("$id"))
        }
    }

    /**
     * Marca/desmarca.
     * ONCE/DAILY: pelo dia lógico (vira às 3h).
     * MONTHLY: marcar grava o horário; enquanto a marcação está visível (< 6 h), tocar de novo desfaz a última.
     */
    fun toggle(task: Task, nowMs: Long) {
        val t = DayClock.logicalDay(nowMs).toEpochDay()
        val w = db.writableDatabase
        when (task.kind) {
            Kind.ONCE -> {
                val nowDone = task.doneDay == null
                w.update("task", ContentValues().apply {
                    if (nowDone) put("done_day", t) else putNull("done_day")
                }, "id = ?", arrayOf("${task.id}"))
                if (nowDone) {
                    // concluiu: agenda as revisões escolhidas a partir de hoje
                    val studied = LocalDate.ofEpochDay(t)
                    for (step in task.review) w.insert("review", null, ContentValues().apply {
                        put("task_id", task.id); put("title", task.title); put("step", step.code)
                        put("studied", t); put("due", step.dueFrom(studied).toEpochDay())
                    })
                } else {
                    // desmarcou: desfaz as revisões criadas nesta conclusão
                    w.delete("review", "task_id = ? AND studied = ? AND done_day IS NULL", arrayOf("${task.id}", "${task.doneDay}"))
                }
            }
            Kind.DAILY -> {
                val removed = w.delete("checkin", "task_id = ? AND day = ?", arrayOf("${task.id}", "$t"))
                if (removed == 0) w.insert("checkin", null, ContentValues().apply {
                    put("task_id", task.id); put("day", t)
                })
            }
            Kind.MONTHLY -> {
                val last = marks(w, task.id).maxOrNull()
                if (last != null && MonthlyRule.checkedUntil(listOf(last), nowMs) != null) {
                    w.delete("mark", "task_id = ? AND ts = ?", arrayOf("${task.id}", "$last"))
                } else {
                    w.insert("mark", null, ContentValues().apply { put("task_id", task.id); put("ts", nowMs) })
                }
            }
        }
    }
}
