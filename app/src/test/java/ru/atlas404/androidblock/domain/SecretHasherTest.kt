package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

/** Ловит: хранение PIN открытым текстом, одинаковый хеш без соли, падение на мусоре в базе. */
class SecretHasherTest {
    private val fast = 1_000 // итерации для скорости тестов; формат тот же

    @Test fun correctSecretVerifies() {
        val stored = SecretHasher.create("1234", SecureRandom(), fast)
        assertTrue(SecretHasher.verify("1234", stored))
    }

    @Test fun wrongSecretFails() {
        val stored = SecretHasher.create("1234", SecureRandom(), fast)
        assertFalse(SecretHasher.verify("1235", stored))
    }

    @Test fun storedValueDoesNotContainSecret() {
        val stored = SecretHasher.create("987654", SecureRandom(), fast)
        assertFalse(stored.contains("987654"))
    }

    @Test fun formatHasFourParts() {
        val parts = SecretHasher.create("1234", SecureRandom(), fast).split("$")
        assertEquals(4, parts.size)
        assertEquals("pbkdf2", parts[0])
        assertEquals("1000", parts[1])
    }

    @Test fun sameSecretGivesDifferentStoredValues() {
        val a = SecretHasher.create("1234", SecureRandom(), fast)
        val b = SecretHasher.create("1234", SecureRandom(), fast)
        assertNotEquals(a, b)
    }

    @Test fun defaultIterationsAreStrong() {
        val parts = SecretHasher.create("1234").split("$")
        assertEquals("120000", parts[1])
    }

    @Test fun garbageStoredValueIsFalseNotCrash() {
        for (bad in listOf("", "pbkdf2", "pbkdf2\$x\$y\$z", "md5\$1000\$AAAA\$AAAA", "pbkdf2\$0\$AAAA\$AAAA", "pbkdf2\$1000\$!!!\$AAAA")) {
            assertFalse("должно быть false для «$bad»", SecretHasher.verify("1234", bad))
        }
    }
}
