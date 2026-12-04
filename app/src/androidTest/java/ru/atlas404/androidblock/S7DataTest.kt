package ru.atlas404.androidblock

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.data.AppStatus
import ru.atlas404.androidblock.data.PinResult

/** T3: база — правила, секреты, журнал. Ловит: «Запрещено» не попадает в кэш, PIN хранится открыто, снятие запрета не работает. */
@RunWith(AndroidJUnit4::class)
class S7DataTest {
    @get:Rule val diag = DiagnosticRule()

    @Before fun setUp() = TestState.clean()

    @Test
    fun blockAndUnblock() = runBlocking {
        Graph.rules.setStatus("com.example.game", "Игра", AppStatus.BLOCKED)
        assertEquals(setOf("com.example.game"), Graph.rules.observeBlocked().first())
        Graph.rules.setStatus("com.example.game", "Игра", AppStatus.FREE)
        assertTrue(Graph.rules.observeBlocked().first().isEmpty())
    }

    @Test
    fun pinStoredOnlyAsHash() = runBlocking {
        TestState.configured()
        val raw = Graph.security.getRaw("pin_hash")!!
        assertFalse("PIN открытым текстом", raw.contains(TestState.PIN))
        assertEquals(PinResult.Ok, Graph.security.checkPin(TestState.PIN))
        assertTrue(Graph.security.checkPin("9999") is PinResult.Wrong)
    }

    @Test
    fun recoveryCodeWorksAndFailuresAreLogged() = runBlocking {
        TestState.configured()
        assertEquals(PinResult.Ok, Graph.security.checkRecovery("ABCDEFGHJKLM"))
        assertTrue(Graph.security.checkRecovery("ABCDEFGHJKLN") is PinResult.Wrong)
        assertTrue(Graph.events.recent(10).any { it.type == "RECOVERY_FAIL" })
    }
}
