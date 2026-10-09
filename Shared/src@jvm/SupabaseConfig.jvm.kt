import java.io.File

actual fun supabaseUrl(): String = readConfigValue("supabase-url")

actual fun supabasePublishableKey(): String = readConfigValue("supabase-publishable-key")

private fun readConfigValue(key: String): String {
        val environmentValue = System.getenv(key)
        if (!environmentValue.isNullOrBlank()) {
            return environmentValue
        }

        val envFile = sequenceOf(
            File(".env"),
            File(System.getProperty("user.dir"), ".env")
        ).firstOrNull { it.isFile }
            ?: error("Missing .env file. Add $key to .env or export it as an environment variable.")

        return envFile.useLines { lines ->
            lines
                .map(String::trim)
                .filter { it.startsWith("$key=") }
                .map { it.substringAfter('=').trim().trim('"', '\'') }
                .firstOrNull { it.isNotBlank() }
        } ?: error("Missing $key in ${envFile.path}.")
}
