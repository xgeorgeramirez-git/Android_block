package ru.atlas404.androidblock

import android.app.UiAutomation
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

/**
 * Общий доступ к устройству для S-сценариев.
 * ВАЖНО: флаг FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES ставится до первого UiDevice/getUiAutomation,
 * иначе UiAutomation отключит нашу спецвозможность на время теста (урок AB-6).
 */
object Device {
    val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context get() = instrumentation.targetContext

    val ui: UiDevice by lazy {
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        UiDevice.getInstance(instrumentation)
    }

    fun shell(cmd: String): String {
        ui // флаги до первого getUiAutomation
        return ui.executeShellCommand(cmd)
    }

    fun launchOwnApp() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        ui.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 10_000)
    }

    fun waitText(text: String, timeoutMs: Long = 5_000): Boolean =
        ui.wait(Until.hasObject(By.textContains(text)), timeoutMs) == true

    fun screenshot(name: String) {
        val dir = java.io.File(context.getExternalFilesDir(null), "screens").apply { mkdirs() }
        ui.takeScreenshot(java.io.File(dir, "$name.png"))
    }
}
