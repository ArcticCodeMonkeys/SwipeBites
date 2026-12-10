Colours were initially too basic (lots of monochrome-based colours like white and gray) and hardcoded, which meant we needed a massive upgrade. Gemini was prompted to create a colour template to increase the amount of colours that could be used to transform the UI's designs, then a theme template so that each design utilized a distinct colour, based on several modifications and commands until satisfied (examples of commands were to provide ideas on colour contrast and providing an opinion on which design would fit best).

1. Centralize all color definitions in Color.kt and map them to Material 3 semantic roles (primary, primaryContainer, secondary, secondaryContainer, tertiary, background, surface, outline, error) in Theme.kt.

2. Disable dynamicColor by default in the theme composable and bind ThemeMode persistence (loadThemeModeName / saveThemeModeName) in App.kt.

3. Audit every screen composable to replace hardcoded colors with semantic tokens (e.g., secondary for MatchFoundScreen backgrounds and dietary chips; primaryContainer for secondary lobby buttons and preference chips).