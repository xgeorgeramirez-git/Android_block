package ru.atlas404.androidblock.ui

/** Для S-сценариев (только отладочная сборка, B-14): прошивка «как у Meizu» на эмуляторе (FB-12). */
object VendorOverride {
    @Volatile var forced: Vendor? = null
}
