package com.focolauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StreakTest {
    private val today = LocalDate.of(2026, 11, 23).toEpochDay()
    private fun days(vararg offsets: Long) = offsets.map { today - it }.toSet()

    @Test fun semMarcacoes() = assertEquals(0, Streak.current(emptySet(), today))

    @Test fun marcouHojeEOntem() = assertEquals(2, Streak.current(days(0, 1), today))

    @Test fun hojeAindaNaoMarcadoMantemSequenciaAteOntem() =
        assertEquals(3, Streak.current(days(1, 2, 3), today))

    @Test fun pulouOntemZera() = assertEquals(0, Streak.current(days(2, 3, 4), today))

    @Test fun pulouOntemMasMarcouHoje() = assertEquals(1, Streak.current(days(0, 2, 3), today))

    @Test fun viradaDeMesEAno() {
        val dec31 = LocalDate.of(2026, 12, 31).toEpochDay()
        val jan1 = LocalDate.of(2027, 1, 1).toEpochDay()
        assertEquals(2, Streak.current(setOf(dec31, jan1), jan1))
    }

    @Test fun recorde() {
        assertEquals(4, Streak.best(days(0, 1, 10, 11, 12, 13, 20)))
        assertEquals(0, Streak.best(emptySet()))
        assertEquals(1, Streak.best(days(5)))
    }
}
