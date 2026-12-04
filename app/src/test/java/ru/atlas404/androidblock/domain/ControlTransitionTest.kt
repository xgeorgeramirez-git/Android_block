package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** FR-6. Ловит: уведомление на каждой проверке (спам), пропуск первого выключения, ложное «выключен» при первом запуске. */
class ControlTransitionTest {
    @Test fun onToOffIsTurnedOff() = assertEquals(Transition.TURNED_OFF, ControlTransition.of(true, false))
    @Test fun offToOnIsTurnedOn() = assertEquals(Transition.TURNED_ON, ControlTransition.of(false, true))
    @Test fun offStaysOffIsNone() = assertEquals(Transition.NONE, ControlTransition.of(false, false))
    @Test fun onStaysOnIsNone() = assertEquals(Transition.NONE, ControlTransition.of(true, true))
    // Первая проверка после мастера (сторож до завершения мастера не работает): выключен — сразу тревога
    @Test fun unknownToOffIsTurnedOff() = assertEquals(Transition.TURNED_OFF, ControlTransition.of(null, false))
    @Test fun unknownToOnIsTurnedOn() = assertEquals(Transition.TURNED_ON, ControlTransition.of(null, true))
}
