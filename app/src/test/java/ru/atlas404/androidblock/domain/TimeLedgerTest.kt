package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** R6: перевод часов назад (свёртка уменьшилась) не уменьшает «использовано». */
class TimeLedgerTest {
    private val roblox = "com.roblox.client"
    private val uchi = "ru.uchi.app"

    @Test
    fun firstFoldBecomesUsed() {
        val l = TimeLedger.apply(Ledger(), mapOf(roblox to 600L, uchi to 120L))
        assertEquals(mapOf(roblox to 600L, uchi to 120L), l.usedSec)
        assertEquals(mapOf(roblox to 600L, uchi to 120L), l.lastFoldSec)
    }

    @Test
    fun growthAddsIncrement() {
        val l1 = TimeLedger.apply(Ledger(), mapOf(roblox to 600L))
        val l2 = TimeLedger.apply(l1, mapOf(roblox to 900L))
        assertEquals(mapOf(roblox to 900L), l2.usedSec)
    }

    @Test
    fun foldDecreaseDoesNotReduceUsedAndLaterGrowthAdds() {
        val l1 = TimeLedger.apply(Ledger(), mapOf(roblox to 3_000L))
        val back = TimeLedger.apply(l1, mapOf(roblox to 1_000L))
        assertEquals(mapOf(roblox to 3_000L), back.usedSec)
        assertEquals(mapOf(roblox to 1_000L), back.lastFoldSec)
        val again = TimeLedger.apply(back, mapOf(roblox to 1_300L))
        assertEquals(mapOf(roblox to 3_300L), again.usedSec)
    }

    @Test
    fun packageMissingFromFoldKeepsUsed() {
        val l1 = TimeLedger.apply(Ledger(), mapOf(roblox to 600L, uchi to 60L))
        val l2 = TimeLedger.apply(l1, mapOf(uchi to 90L))
        assertEquals(mapOf(roblox to 600L, uchi to 90L), l2.usedSec)
    }
}
