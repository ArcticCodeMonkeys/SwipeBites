# Version 1.0.5 Release

**Release date:** 11-Dec-2026  
**Version:** 1.0.5

This is the final release. It lets friends see each other's profiles, gives the group a way forward when the deck runs out, and adds invite notifications and password changes:

- Friend profiles: tap **View** next to a friend to see their photo, location, preferences, dietary restrictions and Would Eat list, and open any restaurant on it. Only accepted friends can see your Would Eat list.
- Collapsible profile sections: Preferences, Dietary Restrictions and the Would Eat list open and close with an arrow.
- When the deck runs out, the admin sees the group's filters and can relax them and keep searching, or take **Our Best Pick**: the restaurant with the most likes, ties going to the highest score.
- Invite notifications: a banner appears in the top-right corner when a friend invites you to a session. Tap it to join or dismiss the invite, or let it close by itself after a few seconds.
- Change your password from Settings if you sign in with an email and password. The current password is checked first. Accounts that sign in with Google are told their password is managed by Google.
- Featured items: a restaurant's menu view opens with a scrollable row of its menu and gallery photos, above the popular dishes. Photos that don't load are skipped.
- Signing in to a second copy of the app no longer risks ending a session you were alone in. The older copy is closed only after the new one has joined.
- A wrong email or password at sign-in no longer prints a stack trace.
- 234 unit and integration tests across the server, recommendation engine, shared protocol and client view models.

## Issues addressed

- #45 View friend profiles
- The features above. See the [GitLab issues list](https://git.uwaterloo.ca/cereid/SwipeBites/-/issues) for related work.

## Installers

- `SwipeBitesClient-1.0.5.dmg`: macOS desktop client (Apple silicon). It connects to the hosted server, so nothing else needs to run. Sign in with Google or an email and password to start.
- `SwipeBitesServer-1.0.5.dmg`: macOS server, for running a local server. Not needed for normal use, since the server is hosted on Render.

## Attribution

**Libraries**
- [Kotlin](https://kotlinlang.org/) and [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) (foundation, Material 3, Material Icons core, desktop): language and UI
- [Amper](https://github.com/JetBrains/amper): build system
- [Ktor](https://ktor.io/) 3.5.2: server (CIO, WebSockets) and client (core, CIO, Darwin, WebSockets)
- [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) 1.11.0: JSON for the WebSocket protocol and database rows
- [supabase-kt](https://github.com/supabase-community/supabase-kt) 3.8.0: Auth, Postgrest and Storage (profile photos)
- [Coil](https://coil-kt.github.io/coil/) 3.4.0: image loading
- [kotlin-test](https://kotlinlang.org/api/latest/kotlin.test/) 2.4.10 and Ktor's server test host: tests, with kotlinx-coroutines-test 1.11.0
- jpackage (JDK 25): macOS installers

**Data and services**
- [Supabase](https://supabase.com/): database, sign-in (Google and email) and photo storage
- [Google Places API](https://developers.google.com/maps/documentation/places/web-service): restaurant data, hours and photos
- [Apify](https://apify.com/): menu scraping
- [ip-api.com](https://ip-api.com/): approximate location from the IP address
- [Google Maps](https://www.google.com/maps): directions links from the match screen
- [Render](https://render.com/): server hosting

**GenAI**: [Claude Code](https://claude.com/claude-code) (Anthropic) with Claude Opus 5.5, GitHub Copilot (ChatGPT Luna 6) and Gemini Hydrogen 4.0. See [`~Documentation/genai/`](../genai/README.md) for the requirements, plans and task lists, and the comment at the top of each AI-assisted file.
- **Friend profiles and collapsible sections** (`c98b9fd`, `927b0ab`, `d9dcaef`): Claude Code wrote them from an agreed plan. See `~Documentation/genai/friend-profiles/`.
- **Rejoin race fix** (`3aabd05`): Claude Code made the change after Savit worked out the fix (close the old connection only after the new one has joined).
- **Deck-exhausted panel and Our Best Pick** (`b3ad2b7`): co-authored with Claude Code and reviewed by Carter. See `~Documentation/genai/exhausted-search/`.
- **Change password** (`5ed5ff5`): co-authored with Claude Code and reviewed by Carter. See `~Documentation/genai/change-password/`.
- **Invite notifications** (`10e6b67`, `22f10bc`, `9014d27`): Bright used Gemini Hydrogen 4.0. See `~Documentation/genai/in-app-notification/`.
- **Bug fixes, UI refinements and comments** (`1d50e31`, `509344f`): Carter used GitHub Copilot (ChatGPT Luna 6) and Claude Code.
