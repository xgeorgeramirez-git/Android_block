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

    fun wakeAndUnlock() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("input keyevent 82")
        dismissSystemDialogs()
    }

    /** Эмулятор в CI иногда показывает «… isn't responding» — это окружение, не программа (урок AB-7). */
    fun dismissSystemDialogs() {
        repeat(3) {
            val wait = ui.findObject(By.text("Wait")) ?: ui.findObject(By.text("Close app"))
            if (wait == null || ui.findObject(By.textContains("isn't responding")) == null) return
            wait.click()
            Thread.sleep(500)
        }
    }

    /** Замер в файл — CI печатает его в лог (скриншоты из CI недоступны). */
    fun metric(line: String) {
        android.util.Log.i("ABMETRIC", line)
    }

    fun launchOwnApp() {
        wakeAndUnlock()
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        ui.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 10_000)
    }

    /** Текст ниже края экрана (Compose не отдаёт невидимые узлы): листаем вниз, пока не появится. */
    fun scrollToText(text: String, maxSwipes: Int = 6): Boolean {
        repeat(maxSwipes) {
            if (ui.findObject(By.textContains(text)) != null) return true
            ui.swipe(ui.displayWidth / 2, ui.displayHeight * 3 / 4, ui.displayWidth / 2, ui.displayHeight / 4, 20)
            ui.waitForIdle()
            Thread.sleep(300)
        }
        return ui.findObject(By.textContains(text)) != null
    }

    /** Как scrollToText, но ищет точную надпись (кнопку), а не упоминание в тексте выше неё. */
    fun scrollToExact(text: String, maxSwipes: Int = 8): Boolean {
        repeat(maxSwipes) {
            if (ui.findObject(By.text(text)) != null) return true
            ui.swipe(ui.displayWidth / 2, ui.displayHeight * 3 / 4, ui.displayWidth / 2, ui.displayHeight / 4, 20)
            ui.waitForIdle()
            Thread.sleep(300)
        }
        return ui.findObject(By.text(text)) != null
    }

    fun waitText(text: String, timeoutMs: Long = 10_000): Boolean =
        ui.wait(Until.hasObject(By.textContains(text)), timeoutMs) == true

    /** Что сейчас на экране — для текста ошибки, т.к. скриншоты из CI недоступны. */
    fun describeScreen(): String = runCatching {
        val texts = ui.findObjects(By.textContains("")).mapNotNull { o -> runCatching { o.text }.getOrNull()?.takeIf(String::isNotBlank) }.take(25)
        val focus = shell("dumpsys window").lineSequence().firstOrNull { "mCurrentFocus" in it }?.trim()
        "пакет=${ui.currentPackageName}; фокус=$focus; тексты=$texts"
    }.getOrElse { "экран не прочитан: $it" }

    fun waitUntil(timeoutMs: Long, cond: () -> Boolean): Boolean {
        val end = android.os.SystemClock.uptimeMillis() + timeoutMs
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (cond()) return true
            Thread.sleep(50)
        }
        return cond()
    }

    /** Compose перерисовывает узлы — при StaleObjectException ищем элемент заново. */
    private fun <T> retryStale(what: String, block: () -> T): T {
        var last: Throwable? = null
        repeat(5) {
            try {
                return block()
            } catch (e: androidx.test.uiautomator.StaleObjectException) {
                last = e
                Thread.sleep(300)
            }
        }
        throw IllegalStateException("$what: элемент всё время перерисовывается; ${describeScreen()}", last)
    }

    fun typeInto(index: Int, text: String) = retryStale("поле $index") {
        ui.wait(Until.hasObject(By.clazz("android.widget.EditText")), 5_000)
        val fields = ui.findObjects(By.clazz("android.widget.EditText"))
        if (fields.size <= index) error("нет поля ввода $index: ${describeScreen()}")
        fields[index].text = text
        ui.waitForIdle()
    }

    fun click(text: String) = retryStale("кнопка «$text»") {
        dismissSystemDialogs()
        val o = ui.wait(Until.findObject(By.text(text)), 10_000)
            ?: ui.findObject(By.clickable(true).hasDescendant(By.text(text)))
            ?: error("нет кнопки «$text»: ${describeScreen()}")
        o.click()
        ui.waitForIdle()
    }

    /** M2: программа открывается на «Моё время» (FR-13) — к вводу PIN через «Настройки (родитель)». */
    fun toParentPin() {
        if (waitText("Введите PIN", 1_500)) return
        // AB-18: касание в момент запуска экрана иногда теряется — повторяем, пока не откроется ввод PIN
        repeat(3) {
            if (waitText("Настройки (родитель)", 10_000)) runCatching { click("Настройки (родитель)") }
            if (waitText("Введите PIN", 5_000)) return
        }
        // Диагностика: где ссылка и какие окна поверх (касание не дошло — что его перехватило)
        val link = runCatching { ui.findObject(By.text("Настройки (родитель)"))?.visibleBounds?.toShortString() }.getOrNull()
        val wins = shell("dumpsys window windows").lineSequence()
            .filter { "Window #" in it || "mFrame=" in it || "isVisible=" in it }.take(60).joinToString(" | ") { it.trim().take(140) }
        metric("toParentPin: не открылся ввод PIN; ссылка=$link; окна: $wins")
    }

    /** Нажать и дождаться текста следующего экрана; касание повторяется до трёх раз (AB-18). */
    fun clickUntil(button: String, expected: String): Boolean {
        repeat(3) {
            if (waitText(expected, 500)) return true
            runCatching { click(button) }
            if (waitText(expected, 5_000)) return true
        }
        return false
    }

    /** Запустить приложение и дождаться его на экране: после «Остановить» система до ~20 с не даёт его открыть. */
    fun launchAppAndWait(pkg: String, timeoutMs: Long = 40_000): Boolean {
        val until = android.os.SystemClock.uptimeMillis() + timeoutMs
        while (android.os.SystemClock.uptimeMillis() < until) {
            launchApp(pkg)
            if (waitUntil(8_000) { ui.currentPackageName == pkg }) return true
        }
        return false
    }

    /** Ввод верного PIN с повтором нажатия (AB-18): ждём, что экран «Введите PIN» сменился. */
    fun enterPinUntilInside(pin: String) {
        typeInto(0, pin)
        repeat(4) {
            click("Войти")
            // «Войти» сменяется на «Проверяю…» сразу — ждём, когда уйдёт весь экран ввода PIN (первая проверка
            // после установки на медленном эмуляторе бывает долгой: CI 07.12, S5 застал «Проверяю…»)
            if (waitUntil(8_000) { ui.findObject(By.text("Войти")) == null }) {
                if (waitUntil(20_000) { ui.findObject(By.text("Проверяю…")) == null && ui.findObject(By.text("Введите PIN")) == null }) return
                if (ui.findObject(By.text("Войти")) == null) error("PIN проверяется дольше 20 с: ${describeScreen()}")
            }
        }
        error("PIN не принят: ${describeScreen()}")
    }

    fun enableA11y(enable: Boolean) {
        val comp = "${context.packageName}/${ru.atlas404.androidblock.control.BlockAccessibilityService::class.java.name}"
        if (enable) {
            shell("settings put secure enabled_accessibility_services $comp")
            shell("settings put secure accessibility_enabled 1")
        } else {
            shell("settings delete secure enabled_accessibility_services")
        }
    }

    /**
     * Запуск приложения как с рабочего стола (через am start): Android 14 не даёт процессу теста,
     * который сейчас в фоне, открывать другие приложения (запрет запуска из фона) — урок AB-24.
     */
    fun launchApp(pkg: String) {
        val comp = context.packageManager.getLaunchIntentForPackage(pkg)?.component ?: error("нет запуска для $pkg")
        val out = shell("am start -n ${comp.flattenToShortString()} -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
        metric("am start $pkg: ${out.trim().replace('\n', ' ').take(200)}")
    }

    /** Состояние пакета: включён/отключён, остановлен (для диагностики автоматического «Остановить»). */
    fun packageState(pkg: String): String {
        val disabled = shell("pm list packages -d").lines().any { it.trim() == "package:$pkg" }
        val dump = shell("dumpsys package $pkg").lines().map { it.trim() }
        val stopped = dump.firstOrNull { it.startsWith("User 0:") }?.take(160)
        val enabledState = dump.firstOrNull { it.contains("enabled=") }?.take(120)
        return "отключён=$disabled; $stopped; $enabledState"
    }

    fun resolvePackage(intent: Intent): String? =
        context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName

    fun screenshot(name: String) {
        val dir = java.io.File(context.getExternalFilesDir(null), "screens").apply { mkdirs() }
        val file = java.io.File(dir, "$name.png")
        ui.takeScreenshot(file)
        // AB-8: файлы с устройства из CI не забрать — уменьшенный снимок идёт в logcat (тег ABSHOT) кусками
        runCatching {
            val bmp = android.graphics.BitmapFactory.decodeFile(file.path) ?: return
            val w = 360
            val small = android.graphics.Bitmap.createScaledBitmap(bmp, w, bmp.height * w / bmp.width, true)
            val out = java.io.ByteArrayOutputStream()
            small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, out)
            val b64 = android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
            val parts = b64.chunked(3000)
            parts.forEachIndexed { i, c -> android.util.Log.i("ABSHOT", "$name|$i|${parts.size}|$c") }
        }
    }
}
