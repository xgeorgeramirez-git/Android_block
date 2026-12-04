package ru.atlas404.androidblock.domain

sealed interface Decision {
    data object Allow : Decision
    data class Block(val packageName: String) : Decision
}

/** R7 + R8: блокировать ли приложение на экране. Защищённые — никогда. */
object BlockDecision {
    fun decide(foreground: String?, blocked: Set<String>, protected: Set<String>): Decision {
        if (foreground.isNullOrEmpty()) return Decision.Allow
        if (foreground in protected || foreground in ProtectedApps.ALWAYS) return Decision.Allow
        return if (foreground in blocked) Decision.Block(foreground) else Decision.Allow
    }
}

/** R8: что нельзя блокировать никогда. */
object ProtectedApps {
    /** Системные пакеты, защищённые всегда, независимо от телефона. */
    val ALWAYS: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.incallui",
        "com.android.server.telecom",
        "com.android.emergency",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.miui.securitycenter",
        "com.meizu.safe",
    )

    /**
     * Полный защищённый набор этого телефона: [ALWAYS] + сама программа +
     * звонилка и SMS по умолчанию + все рабочие столы + все клавиатуры.
     */
    fun compute(
        ownPackage: String,
        defaultDialer: String?,
        defaultSms: String?,
        launchers: Collection<String>,
        inputMethods: Collection<String>,
    ): Set<String> = buildSet {
        addAll(ALWAYS)
        add(ownPackage)
        defaultDialer?.let(::add)
        defaultSms?.let(::add)
        addAll(launchers)
        addAll(inputMethods)
    }
}
