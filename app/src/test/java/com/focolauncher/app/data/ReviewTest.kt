package com.focolauncher.app.data

import com.focolauncher.app.commands.Command
import com.focolauncher.app.commands.CommandParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReviewTest {
    private val studied = LocalDate.of(2026, 11, 23)

    @Test fun datasDasRevisoes() {
        assertEquals(LocalDate.of(2026, 11, 24), ReviewStep.D1.dueFrom(studied))
        assertEquals(LocalDate.of(2026, 11, 26), ReviewStep.D3.dueFrom(studied))
        assertEquals(LocalDate.of(2026, 11, 30), ReviewStep.D7.dueFrom(studied))
        assertEquals(LocalDate.of(2026, 12, 8), ReviewStep.D15.dueFrom(studied))
        assertEquals(LocalDate.of(2026, 12, 23), ReviewStep.M1.dueFrom(studied))
        assertEquals(LocalDate.of(2027, 1, 7), ReviewStep.M1H.dueFrom(studied))
        assertEquals(LocalDate.of(2027, 1, 23), ReviewStep.M2.dueFrom(studied))
    }

    @Test fun fimDeMesNaoQuebra() {
        // 31/12 + 2 meses = 28/02 (fevereiro não tem 31)
        assertEquals(LocalDate.of(2027, 2, 28), ReviewStep.M2.dueFrom(LocalDate.of(2026, 12, 31)))
    }

    @Test fun codificaEDecodifica() {
        val all = ReviewStep.entries.toSet()
        assertEquals(all, ReviewStep.parse(ReviewStep.encode(all)))
        assertEquals(emptySet<ReviewStep>(), ReviewStep.parse(null))
        assertEquals(setOf(ReviewStep.D7, ReviewStep.M1), ReviewStep.parse("7d,1m"))
    }

    @Test fun comandoR() {
        val c = CommandParser.parse("r Cálculo cap. 3") as Command.AddTask
        assertEquals(7, c.review.size)
        assertEquals(true, c.study)
    }
}
