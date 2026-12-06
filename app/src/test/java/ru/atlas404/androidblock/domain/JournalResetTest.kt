package ru.atlas404.androidblock.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Журнал очищается после установки новой версии (06.12.2026). */
class JournalResetTest {
    @Test fun firstStartAfterUpdateFromOldVersionClears() = assertTrue(JournalReset.needsClear(null, 17))

    @Test fun newVersionClears() = assertTrue(JournalReset.needsClear("16", 17))

    @Test fun sameVersionKeeps() = assertFalse(JournalReset.needsClear("17", 17))

    @Test fun brokenValueClears() = assertTrue(JournalReset.needsClear("abc", 17))
}
