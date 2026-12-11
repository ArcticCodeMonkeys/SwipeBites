1. Manage top-level screen routing via a single ScreenState enum (Login, JoinSession, Profile, Settings, Logout, Lobby, SwipeDeck, MatchFound) in MainActivity.kt instead of overlapping boolean flags.

2. Keep SettingsScreen modular with HorizontalDivider section headers (General, Account) so future preferences can be added without restructuring navigation.

3. On logout confirmation, invoke leaveSession(client) and signOut(), clear all user/session state variables, and route back to ScreenState.Login.