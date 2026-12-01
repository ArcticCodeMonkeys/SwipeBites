package config

import platform.Foundation.NSUserDefaults

actual fun loadThemeModeName(): String? =
    NSUserDefaults.standardUserDefaults.stringForKey("themeMode")

actual fun saveThemeModeName(name: String) {
    NSUserDefaults.standardUserDefaults.setObject(name, forKey = "themeMode")
}
