package ru.atlas404.androidblock

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 06.12.2026: журнал выгружается файлом целиком; после новой версии старый журнал очищается. */
@RunWith(AndroidJUnit4::class)
class S12JournalFileTest {
    @get:Rule val diag = DiagnosticRule()

    @Test
    fun wholeJournalGoesToFile() = runBlocking {
        TestState.clean()
        repeat(400) { Graph.events.add("TEST", "запись $it") } // больше, чем показывает экран (300)
        val file = JournalFile.write(Device.context)
        val text = file.readText()
        Device.metric("журнал-файл: ${file.name}, ${file.length()} байт")
        assertTrue("нет шапки с версией", text.startsWith("Родительский контроль " + BuildConfigInfo.versionName(Device.context)))
        assertTrue("в файле не все записи", text.contains("TEST запись 0\n") && text.contains("TEST запись 399\n"))
        assertTrue("старые записи не сверху", text.indexOf("запись 0\n") < text.indexOf("запись 399\n"))
        val send = JournalFile.shareIntent(Device.context, file)
        assertEquals(Intent.ACTION_SEND, send.action)
        val uri = send.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        assertTrue("файл не передаётся ссылкой content://", uri?.scheme == "content")
        val read = Device.context.contentResolver.openInputStream(uri!!)!!.bufferedReader().use { it.readText() }
        assertEquals("через «Поделиться» уходит не тот файл", text, read)
    }

    @Test
    fun newVersionClearsJournal() = runBlocking {
        TestState.clean()
        Graph.events.add("TEST", "старая запись")
        // Как будто до этого стояла предыдущая версия
        Graph.db.settings().put(ru.atlas404.androidblock.data.Setting("journal_version_code", (JournalFile.versionCode(Device.context) - 1).toString()))
        JournalFile.resetOnNewVersion(Device.context)
        val after = Graph.events.recent(10)
        Device.metric("после новой версии: ${after.map { it.details }}")
        assertTrue("старый журнал не очищен", after.none { it.details == "старая запись" })
        assertTrue("нет записи о новой версии", after.any { it.details.startsWith("журнал очищен: установлена версия") })
        // Повторный запуск той же версии журнал не трогает
        Graph.events.add("TEST", "запись этой версии")
        JournalFile.resetOnNewVersion(Device.context)
        assertTrue("журнал очищен без новой версии", Graph.events.recent(10).any { it.details == "запись этой версии" })
    }
}
