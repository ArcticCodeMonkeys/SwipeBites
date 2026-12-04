package config

// There's no Android app module (and so no Context for SharedPreferences) yet, so the choice
// lasts until the app closes.
private var themeModeName: String? = null

actual fun loadThemeModeName(): String? = themeModeName

actual fun saveThemeModeName(name: String) {
    themeModeName = name
}
