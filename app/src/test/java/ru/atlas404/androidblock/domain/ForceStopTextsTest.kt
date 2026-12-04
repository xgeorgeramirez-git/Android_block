package ru.atlas404.androidblock.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FB-7. Ловит: не найдена кнопка на HyperOS/AOSP, нажатие «Удалить»/«Очистить» вместо «Остановить». */
class ForceStopTextsTest {
    @Test fun stopVariants() = listOf("Остановить", "ЗАКРЫТЬ", "Force stop", "Принудительно\u00A0остановить").forEach { assertTrue(it, ForceStopTexts.isStop(it)) }
    @Test fun dangerousButtonsAreNotStop() = listOf("Удалить", "Очистить", "Uninstall", "Clear data", "Отключить", null).forEach { assertFalse("$it", ForceStopTexts.isStop(it)) }
    @Test fun confirmVariants() = listOf("ОК", "OK", "Да", "Force stop").forEach { assertTrue(it, ForceStopTexts.isConfirm(it)) }
    @Test fun cancelIsNotConfirm() = listOf("Отмена", "Cancel", "Нет").forEach { assertFalse(it, ForceStopTexts.isConfirm(it)) }
}
