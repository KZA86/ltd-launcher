package com.focolauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class HeatmapTest {
    @Test fun gradeComecaNoDomingoETerminaHoje() {
        val today = LocalDate.of(2026, 11, 23) // segunda-feira
        val g = Heatmap.grid(today, 16)
        assertEquals(16, g.size)
        assertEquals(DayOfWeek.SUNDAY, g.first().first()!!.dayOfWeek)
        assertEquals(today, g.last()[1])      // segunda da última semana = hoje
        assertNull(g.last()[2])               // terça em diante: futuro, vazio
        assertEquals(LocalDate.of(2026, 8, 9), g.first().first()) // 15 semanas antes do domingo 22/11
    }
}
