package ru.atlas404.androidblock

import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Gradle показывает только первую строку стека упавшего теста на эмуляторе.
 * Правило добавляет в текст ошибки строки стека из кода программы и снимок экрана текстом.
 */
class DiagnosticRule : TestRule {
    override fun apply(base: Statement, description: Description) = object : Statement() {
        override fun evaluate() {
            try {
                base.evaluate()
            } catch (t: Throwable) {
                val own = t.stackTrace.filter { "atlas404" in it.className }.take(6).joinToString(" <- ") { "${it.fileName}:${it.lineNumber}" }
                val cause = t.cause?.let { " | причина: $it" } ?: ""
                throw AssertionError("${t.javaClass.simpleName}: ${t.message}$cause | где: $own | экран: ${Device.describeScreen()}", t)
            }
        }
    }
}
