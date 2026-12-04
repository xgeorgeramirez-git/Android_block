package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

/** R11. Ловит: похожие символы в коде, неверный формат, отказ на вводе с пробелами/строчными/русской раскладкой. */
class RecoveryCodeTest {
    private val format = Regex("^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$")

    @Test fun generatedHasDisplayFormat() {
        val code = RecoveryCode.generate(SecureRandom())
        assertTrue(code, format.matches(code))
    }

    @Test fun generatedUsesOnlyAlphabet() {
        repeat(200) {
            val raw = RecoveryCode.generate(SecureRandom()).replace("-", "")
            assertEquals(12, raw.length)
            raw.forEach { c -> assertTrue("символ $c", c in RecoveryCode.ALPHABET) }
        }
    }

    @Test fun twoCodesDiffer() = assertNotEquals(RecoveryCode.generate(SecureRandom()), RecoveryCode.generate(SecureRandom()))

    @Test fun normalizeRoundTrip() {
        repeat(100) {
            val code = RecoveryCode.generate(SecureRandom())
            assertEquals(code.replace("-", ""), RecoveryCode.normalize(code))
        }
    }

    @Test fun normalizeLowercaseAndSpaces() = assertEquals("ABCDEFGHJKLM", RecoveryCode.normalize(" abcd efgh-jklm "))

    @Test fun normalizeCyrillicLookalikes() {
        // А В Е К М Н Р С Т Х У (русские) → A B E K M H P C T X Y
        assertEquals("ABEKMHPCTXY2", RecoveryCode.normalize("АВЕКМНРСТХУ2"))
    }

    @Test fun wrongLengthIsNull() = assertNull(RecoveryCode.normalize("ABCD-EFGH-JKL"))
    @Test fun forbiddenCharIsNull() = assertNull(RecoveryCode.normalize("ABCD-EFGH-JKL0"))
    @Test fun emptyIsNull() = assertNull(RecoveryCode.normalize(""))
}
