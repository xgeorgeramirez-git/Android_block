package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** R10: PIN — 4–8 цифр. Ловит: неверные границы длины, приём букв/пробелов/юникод-цифр. */
class PinPolicyTest {
    @Test fun fourDigitsIsOk() = assertNull(PinPolicy.validate("1234"))
    @Test fun eightDigitsIsOk() = assertNull(PinPolicy.validate("12345678"))
    @Test fun threeDigitsTooShort() = assertEquals(PinProblem.TOO_SHORT, PinPolicy.validate("123"))
    @Test fun emptyTooShort() = assertEquals(PinProblem.TOO_SHORT, PinPolicy.validate(""))
    @Test fun nineDigitsTooLong() = assertEquals(PinProblem.TOO_LONG, PinPolicy.validate("123456789"))
    @Test fun lettersRejected() = assertEquals(PinProblem.NOT_DIGITS, PinPolicy.validate("12a4"))
    @Test fun spaceRejected() = assertEquals(PinProblem.NOT_DIGITS, PinPolicy.validate("12 34"))
    // Арабско-индийские цифры проходят Char.isDigit() — их ввести с цифровой клавиатуры нельзя, отказ
    @Test fun nonAsciiDigitsRejected() = assertEquals(PinProblem.NOT_DIGITS, PinPolicy.validate("١٢٣٤"))
}
