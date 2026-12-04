package ru.atlas404.androidblock

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** S0: программа ставится и запускается на эмуляторе — каркас приёмки работает. */
@RunWith(AndroidJUnit4::class)
class S0SmokeTest {
    @Test
    fun appStartsAndShowsTitle() {
        Device.launchOwnApp()
        val ok = Device.waitText("Android_block")
        Device.screenshot("s00-smoke")
        assertTrue("заголовок программы не появился", ok)
    }
}
