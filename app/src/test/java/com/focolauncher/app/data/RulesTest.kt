package com.focolauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RulesTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    // ---------- Dia vira às 3h ----------
    @Test fun umaDaManhaAindaEhOntem() =
        assertEquals(LocalDate.of(2026, 11, 23), DayClock.logicalDay(ms(2026, 11, 24, 1, 0), zone))

    @Test fun duasECinquentaENoveAindaEhOntem() =
        assertEquals(LocalDate.of(2026, 11, 23), DayClock.logicalDay(ms(2026, 11, 24, 2, 59), zone))

    @Test fun tresDaManhaJaEhHoje() =
        assertEquals(LocalDate.of(2026, 11, 24), DayClock.logicalDay(ms(2026, 11, 24, 3, 0), zone))

    @Test fun meioDiaEhHoje() =
        assertEquals(LocalDate.of(2026, 11, 24), DayClock.logicalDay(ms(2026, 11, 24, 12, 0), zone))

    // ---------- Meta mensal: marcação some após 6 h ----------
    @Test fun marcacaoVisivelAntesDe6h() {
        val mark = ms(2026, 11, 23, 8, 0)
        assertEquals(ms(2026, 11, 23, 14, 0), MonthlyRule.checkedUntil(listOf(mark), ms(2026, 11, 23, 13, 59)))
    }

    @Test fun marcacaoSomeCom6h() {
        val mark = ms(2026, 11, 23, 8, 0)
        assertNull(MonthlyRule.checkedUntil(listOf(mark), ms(2026, 11, 23, 14, 0)))
    }

    @Test fun semMarcacao() = assertNull(MonthlyRule.checkedUntil(emptyList(), ms(2026, 11, 23, 8)))

    @Test fun contaSoOMesAtualEDuasNoMesmoDia() {
        val marks = listOf(
            ms(2026, 10, 31, 20), // outubro
            ms(2026, 11, 1, 2),   // 1º/11 às 2h = ainda 31/10 (dia vira às 3h)
            ms(2026, 11, 5, 8), ms(2026, 11, 5, 18), // duas no mesmo dia (6 h depois) contam as duas
        )
        assertEquals(2, MonthlyRule.countInMonth(marks, ms(2026, 11, 23, 12), zone))
    }
}
