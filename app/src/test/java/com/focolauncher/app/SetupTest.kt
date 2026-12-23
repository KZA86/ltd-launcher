package com.focolauncher.app

import com.focolauncher.app.apps.HiddenLock
import com.focolauncher.app.data.Backup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SetupTest {

    /** Sem estes registros o app compila, mas timer, revisões, configurações e desinstalar param em silêncio. */
    @Test fun manifestoTemOsComponentesEssenciais() {
        val m = File("src/main/AndroidManifest.xml").readText()
        listOf(
            ".MainActivity", ".SettingsActivity", ".focus.FocusReceiver", ".review.ReviewReceiver",
            "android.intent.category.HOME", "android.intent.action.BOOT_COMPLETED",
            "android.permission.REQUEST_DELETE_PACKAGES", "android.permission.POST_NOTIFICATIONS",
        ).forEach { assertTrue("faltou no manifesto: $it", it in m) }
    }

    @Test fun codigoHex() {
        assertEquals(0xFF6340DA.toInt(), SettingsActivity.parseHex("#6340DA"))
        assertEquals(0xFF6340DA.toInt(), SettingsActivity.parseHex("6340da"))
        assertNull(SettingsActivity.parseHex("#634"))
        assertNull(SettingsActivity.parseHex("roxo"))
        assertNull(SettingsActivity.parseHex("#6340DAFF"))
    }

    @Test fun resumoDaSenha() {
        val a = HiddenLock.hash("sal1", "1234")
        assertEquals(a, HiddenLock.hash("sal1", "1234"))     // mesma senha + mesmo sal = mesmo resumo
        assertNotEquals(a, HiddenLock.hash("sal2", "1234"))  // sal diferente muda tudo
        assertNotEquals(a, HiddenLock.hash("sal1", "1235"))
        assertEquals(64, a.length)                            // SHA-256 em hexadecimal; nunca a senha
    }

    @Test fun backupSoAceitaArquivosDoToDo() {
        assertTrue(Backup.allowed("foco.db"))
        assertTrue(Backup.allowed("prefs/colors.xml"))
        assertFalse(Backup.allowed("prefs/../../lib/x.xml"))  // não escreve fora da pasta
        assertFalse(Backup.allowed("prefs/a/b.xml"))
        assertFalse(Backup.allowed("outro.db"))
        assertTrue(Backup.isSqlite("SQLite format 3\u0000resto".toByteArray()))
        assertFalse(Backup.isSqlite("PK\u0003\u0004".toByteArray()))
    }
}
