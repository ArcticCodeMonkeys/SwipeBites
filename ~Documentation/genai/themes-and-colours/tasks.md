1. Define Light and Dark hex palettes in Color.kt.

2. Configure LightColorScheme, DarkColorScheme, and SwipeBitesTheme in Theme.kt.

3. Update MainActivity.kt root Surface to use MaterialTheme.colorScheme.background and wire ThemeMode persistence.

4. Refactor MatchFoundScreen.kt to replace hardcoded #4CAF50 and Color.White with secondary and onSecondary.

5. Update SessionLobbyScreen.kt/JoinScreen.kt button hierarchy (Button, FilledTonalButton, OutlinedButton).

6. Update FilterPanelScreen.kt, ProfileScreen.kt, and EditProfileScreen.kt chips and cards to use primaryContainer and secondaryContainer.