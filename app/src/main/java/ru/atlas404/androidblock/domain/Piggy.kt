package ru.atlas404.androidblock.domain

/** Группа за прошедший день для копилки: лимит, бонусы родителя (без взятого из копилки — R-8), использовано. */
data class PiggyDay(val group: GroupDef, val limitMin: Int, val parentBonusMin: Int, val usedSec: Long)

/** R16, R-7, R-8: копилка неистраченного времени. */
object Piggy {
    /**
     * Начисление за прошедший день: N × (неистраченное div 10 мин), неистраченное — сумма по группам «не Учёба»
     * с лимитом > 0: max(0, лимит + бонусы родителя − использовано). 0 — нет таких групп или учёт был выключен.
     */
    fun accrual(days: List<PiggyDay>, perTen: Int, accountingOk: Boolean = true): Int {
        if (!accountingOk) return 0
        val counted = days.filter { it.group.restricted && it.limitMin > 0 }
        if (counted.isEmpty()) return 0
        val unspentSec = counted.sumOf { maxOf(0L, (it.limitMin + it.parentBonusMin) * 60L - it.usedSec) }
        return perTen * (unspentSec / 600L).toInt()
    }

    /** Можно ли взять из копилки. */
    sealed interface Take {
        data object Ok : Take
        data class NotEnough(val balance: Int) : Take
        data class Night(val untilMs: Long) : Take
        data object Break : Take
        data object WrongGroup : Take
    }

    /** Порядок причин: не та группа («Учёба») > запретные часы > перерыв > не хватает. */
    fun canTake(amount: Int, balance: Int, group: GroupDef, nightUntilMs: Long?, breakUntilMs: Long?): Take = when {
        !group.restricted -> Take.WrongGroup
        nightUntilMs != null -> Take.Night(nightUntilMs)
        breakUntilMs != null -> Take.Break
        amount <= 0 || amount > balance -> Take.NotEnough(balance)
        else -> Take.Ok
    }

    /** Варианты 15 / 30 / 60 (минуты, доступно) и «Всё» = баланс, если он больше 0. */
    fun options(balance: Int): List<Pair<Int, Boolean>> =
        listOf(15, 30, 60).map { it to (it <= balance) } + (if (balance > 0) listOf(balance to true) else emptyList())
}
