package ru.atlas404.androidblock

import kotlinx.coroutines.runBlocking
import ru.atlas404.androidblock.domain.RecoveryCode

/** Подготовка состояния программы для S-сценариев (тесты работают в процессе программы). */
object TestState {
    const val PIN = "1234"
    const val CODE = "ABCD-EFGH-JKLM"

    fun clean() = runBlocking {
        Graph.init(Device.context)
        Graph.db.clearAllTables()
    }

    fun configured() = runBlocking {
        clean()
        Graph.security.saveSecrets(PIN, RecoveryCode.normalize(CODE)!!)
        Graph.security.markSetUpDone()
        Graph.groups.ensureDefaults()
        Unit
    }

    fun block(pkg: String) = runBlocking {
        Graph.rules.setStatus(pkg, pkg, ru.atlas404.androidblock.data.AppStatus.BLOCKED)
    }
}
