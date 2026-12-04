package ru.atlas404.androidblock

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** S0: программа ставится и запускается на эмуляторе — каркас приёмки работает. */
@RunWith(AndroidJUnit4::class)
class S0SmokeTest {
    @get:Rule val diag = DiagnosticRule()

    @Test
    fun appStarts() {
        Device.launchOwnApp()
        val ok = Device.waitUntil(15_000) { Device.ui.currentPackageName == Device.context.packageName }
        Device.screenshot("s00-smoke")
        assertTrue("программа не на экране: ${Device.describeScreen()}", ok)
    }
}
