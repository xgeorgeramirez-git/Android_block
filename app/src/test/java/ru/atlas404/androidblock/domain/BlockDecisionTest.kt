package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R7 + R8. Ловит: блокировку защищённых, ложную блокировку на null/пустом, пропуск запрещённого. */
class BlockDecisionTest {
    private val protected = setOf("com.miui.home", "com.android.systemui", "ru.atlas404.androidblock")

    @Test fun blockedAppIsBlocked() =
        assertEquals(Decision.Block("com.tiktok"), BlockDecision.decide("com.tiktok", setOf("com.tiktok"), protected))

    @Test fun freeAppIsAllowed() =
        assertEquals(Decision.Allow, BlockDecision.decide("com.school", setOf("com.tiktok"), protected))

    @Test fun protectedAppIsAllowedEvenIfMarkedBlocked() =
        assertEquals(Decision.Allow, BlockDecision.decide("com.miui.home", setOf("com.miui.home"), protected))

    @Test fun nullForegroundIsAllowed() = assertEquals(Decision.Allow, BlockDecision.decide(null, setOf("x"), protected))
    @Test fun emptyForegroundIsAllowed() = assertEquals(Decision.Allow, BlockDecision.decide("", setOf(""), protected))

    @Test fun computeIncludesEverything() {
        val set = ProtectedApps.compute(
            ownPackage = "ru.atlas404.androidblock",
            defaultDialer = "com.google.android.dialer",
            defaultSms = "com.google.android.apps.messaging",
            launchers = listOf("com.miui.home", "com.mi.android.globallauncher"),
            inputMethods = listOf("com.google.android.inputmethod.latin"),
        )
        listOf(
            "ru.atlas404.androidblock", "com.google.android.dialer", "com.google.android.apps.messaging",
            "com.miui.home", "com.mi.android.globallauncher", "com.google.android.inputmethod.latin",
            "com.android.systemui", "com.android.settings", "com.android.phone", "com.android.incallui",
        ).forEach { assertTrue(it, it in set) }
    }

    @Test fun computeToleratesMissingDefaults() {
        val set = ProtectedApps.compute("own", null, null, emptyList(), emptyList())
        assertTrue("own" in set)
        assertTrue(ProtectedApps.ALWAYS.all { it in set })
    }

    @Test fun nothingInProtectedSetIsEverBlocked() {
        val set = ProtectedApps.compute("own", "dialer", "sms", listOf("home"), listOf("ime"))
        set.forEach { pkg -> assertEquals(pkg, Decision.Allow, BlockDecision.decide(pkg, set, set)) }
    }

    /** FB4-1: ночью закрыто всё — будильник телефона защищён, иначе утром не выключить звонок. */
    @Test fun alarmClockIsProtected() {
        val set = ProtectedApps.compute("own", null, null, emptyList(), emptyList(), clocks = listOf("com.android.deskclock"))
        assertTrue("com.android.deskclock" in set)
    }
}
