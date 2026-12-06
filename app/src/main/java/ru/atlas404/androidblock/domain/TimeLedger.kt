package ru.atlas404.androidblock.domain

/** Накопитель дня: последняя свёртка по пакетам и накопленное «использовано» (секунды). */
data class Ledger(val lastFoldSec: Map<String, Long> = emptyMap(), val usedSec: Map<String, Long> = emptyMap())

/** R6: «использовано» растёт только на положительные приращения свёртки — перевод часов назад его не уменьшает. */
object TimeLedger {
    fun apply(prev: Ledger, foldSec: Map<String, Long>): Ledger {
        val used = prev.usedSec.toMutableMap()
        for ((pkg, sec) in foldSec) {
            val delta = sec - (prev.lastFoldSec[pkg] ?: 0L)
            if (delta > 0) used[pkg] = (used[pkg] ?: 0L) + delta
        }
        return Ledger(foldSec, used)
    }
}
