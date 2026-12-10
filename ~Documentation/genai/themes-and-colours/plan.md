1. Centralize all color definitions in Color.kt and map them to Material 3 semantic roles (primary, primaryContainer, secondary, secondaryContainer, tertiary, background, surface, outline, error) in Theme.kt.

2. Disable dynamicColor by default in the theme composable and bind ThemeMode persistence (loadThemeModeName / saveThemeModeName) in MainActivity.kt.

3. Audit every screen composable to replace hardcoded colors with semantic tokens (e.g., secondary for MatchFoundScreen backgrounds and dietary chips; primaryContainer for secondary lobby buttons and preference chips).