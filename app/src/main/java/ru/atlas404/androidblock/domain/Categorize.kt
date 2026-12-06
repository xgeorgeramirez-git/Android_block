package ru.atlas404.androidblock.domain

/** R12, R-12: группа для нового приложения по категории Android. */
object Categorize {
    private const val CATEGORY_GAME = 0
    private const val CATEGORY_VIDEO = 2
    private const val CATEGORY_SOCIAL = 4

    /** Мессенджеры — связь с родителями: сами в «Соцсети» не попадают (R-12). */
    val MESSENGERS: Set<String> = setOf(
        "org.telegram.messenger",
        "org.thunderdog.challegram",
        "com.whatsapp",
        "com.viber.voip",
        "ru.oneme.app",
        "com.vk.im",
        "com.discord",
        "com.skype.raider",
        "com.google.android.apps.messaging",
    )

    /** Соцсети и видео, у которых категория в магазине бывает не указана. */
    val KNOWN_SOCIAL: Set<String> = setOf(
        "com.google.android.youtube",
        "com.google.android.apps.youtube.kids",
        "video.like",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.vkontakte.android",
        "ru.rutube.app",
        "tv.twitch.android.app",
        "com.instagram.android",
        "com.pinterest",
        "com.snapchat.android",
    )

    /**
     * [category] — ApplicationInfo.category (GAME=0, VIDEO=2, SOCIAL=4, UNDEFINED=-1…); [isGame] — устаревший FLAG_IS_GAME.
     * null — оставить «Свободно».
     */
    fun suggest(pkg: String, category: Int, isGame: Boolean): GroupKind? = when {
        pkg in MESSENGERS -> null
        pkg in KNOWN_SOCIAL -> GroupKind.SOCIAL
        category == CATEGORY_GAME || isGame -> GroupKind.GAMES
        category == CATEGORY_SOCIAL || category == CATEGORY_VIDEO -> GroupKind.SOCIAL
        else -> null
    }
}
