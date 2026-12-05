package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** FB-12: шаг «Автозапуск» по прошивке. */
class AutostartStepTest {
    @Test
    fun xiaomiOpensAutostartScreen() =
        assertEquals(AutostartMode.XIAOMI_SCREEN, AutostartStep.mode(xiaomi = true, meizu = false, meizuSecurityCenter = false))

    @Test
    fun meizuWithSecurityCenterTriesFlymeScreens() =
        assertEquals(AutostartMode.FLYME_SCREENS, AutostartStep.mode(xiaomi = false, meizu = true, meizuSecurityCenter = true))

    @Test
    fun meizuWithoutSecurityCenterHasNoAutostart() =
        // Meizu Lucky 08: центра безопасности нет, «Автозапуск» в «О приложении» — это ссылки по умолчанию
        assertEquals(AutostartMode.NONE_BACKGROUND_ONLY, AutostartStep.mode(xiaomi = false, meizu = true, meizuSecurityCenter = false))

    @Test
    fun otherPhonesHaveNoStep() =
        assertEquals(AutostartMode.NO_STEP, AutostartStep.mode(xiaomi = false, meizu = false, meizuSecurityCenter = false))

    @Test
    fun doneOnlyWhenBackgroundIsUnrestricted() {
        assertEquals(true, AutostartStep.done(AutostartMode.NONE_BACKGROUND_ONLY, batteryUnrestricted = true, acked = false))
        assertEquals(false, AutostartStep.done(AutostartMode.NONE_BACKGROUND_ONLY, batteryUnrestricted = false, acked = true))
        // Там, где автозапуск есть, программа его не видит — нужна отметка «Я сделала»
        assertEquals(true, AutostartStep.done(AutostartMode.XIAOMI_SCREEN, batteryUnrestricted = false, acked = true))
        assertEquals(false, AutostartStep.done(AutostartMode.FLYME_SCREENS, batteryUnrestricted = true, acked = false))
    }
}
