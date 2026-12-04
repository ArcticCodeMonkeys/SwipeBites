package config

import java.util.prefs.Preferences

// Stored per OS user (on macOS, in ~/Library/Preferences)
private val preferences = Preferences.userRoot().node("swipebites")

actual fun loadThemeModeName(): String? = preferences.get("themeMode", null)

actual fun saveThemeModeName(name: String) {
    preferences.put("themeMode", name)
}
