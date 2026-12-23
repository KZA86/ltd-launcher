package com.focolauncher.app.commands

import com.focolauncher.app.data.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandParserTest {
    private fun p(s: String) = CommandParser.parse(s)

    @Test fun semPrefixoEhBusca() {
        assertNull(p("spotify"))
        assertNull(p("cal"))          // continua achando a Calculadora
        assertNull(p("mihon"))
        assertNull(p(""))
        assertNull(p("t "))           // prefixo sem texto
    }

    @Test fun tarefas() {
        assertEquals(Command.AddTask("Comprar pão", Kind.ONCE), p("t Comprar pão"))
        assertEquals(Command.AddTask("Relatório", Kind.ONCE, pinned = true), p("p Relatório"))
        assertEquals(Command.AddTask("Cálculo cap. 3", Kind.ONCE, study = true), p("e Cálculo cap. 3"))
        assertEquals(Command.AddTask("Ler 30 min", Kind.DAILY), p("d Ler 30 min"))
    }

    @Test fun metaMensal() {
        assertEquals(Command.AddTask("Treinos", Kind.MONTHLY, 12), p("m Treinos 12"))
        assertEquals(Command.AddTask("Treinos", Kind.MONTHLY, 10), p("m Treinos"))
        assertEquals(Command.AddTask("Correr", Kind.MONTHLY, 31), p("m Correr 99"))
    }

    @Test fun outros() {
        assertEquals(Command.Focus(25), p("foco"))
        assertEquals(Command.Focus(50), p("foco 50"))
        assertNull(p("foco abc"))
        assertEquals(Command.Calendar, p("agenda"))
        assertEquals(Command.Help, p("?"))
    }

    @Test fun palavrasEmIngles() {
        assertEquals(Command.Focus(25), p("focus"))
        assertEquals(Command.Focus(40), p("focus 40"))
        assertEquals(Command.Calendar, p("calendar"))
        assertEquals(Command.Help, p("help"))
        assertEquals(Command.AddTask("Calculus ch. 3", Kind.ONCE, study = true), p("s Calculus ch. 3"))
    }
}
