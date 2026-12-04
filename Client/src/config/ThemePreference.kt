package config

/** The appearance saved on this device (a `ThemeMode` name), or null if none was saved. */
expect fun loadThemeModeName(): String?

expect fun saveThemeModeName(name: String)
