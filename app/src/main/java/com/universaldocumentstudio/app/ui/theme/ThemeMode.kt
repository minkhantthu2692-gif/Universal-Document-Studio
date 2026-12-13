package com.universaldocumentstudio.app.ui.theme

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

fun resolveDarkTheme(mode: ThemeMode, systemInDarkTheme: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemInDarkTheme
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}
