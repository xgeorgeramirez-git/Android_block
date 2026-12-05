package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R15. Ловит: затирание чужих служб спецвозможностей, дубли своей, непонимание короткой записи «пакет/.Класс». */
class A11yListTest {
    private val own = "ru.atlas404.androidblock/ru.atlas404.androidblock.control.BlockAccessibilityService"
    private val short = "ru.atlas404.androidblock/.control.BlockAccessibilityService"
    private val other = "com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService"

    @Test fun emptyGetsOwn() = assertEquals(own, A11yList.withOwn(null, own, short))
    @Test fun othersKept() = assertEquals("$other:$own", A11yList.withOwn(other, own, short))
    @Test fun noDuplicate() = assertEquals("$other:$own", A11yList.withOwn("$other:$own", own, short))
    @Test fun shortFormRecognised() {
        assertTrue(A11yList.contains("$other:$short", own, short))
        assertEquals("$other:$short", A11yList.withOwn("$other:$short", own, short))
    }
    @Test fun removeOnlyOwn() = assertEquals(other, A11yList.withoutOwn("$own:$other", own, short))
    @Test fun garbageTolerated() {
        assertFalse(A11yList.contains("::", own, short))
        assertEquals(own, A11yList.withOwn(" : ", own, short))
    }
}
