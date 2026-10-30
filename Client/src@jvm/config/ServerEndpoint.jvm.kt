package config

actual fun configuredServerEndpoint(defaultEndpoint: String): String =
    System.getProperty("swipebites.serverUrl") ?: defaultEndpoint
