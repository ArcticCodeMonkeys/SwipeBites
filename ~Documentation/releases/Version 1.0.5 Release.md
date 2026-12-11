# Version 1.0.5 Release

> **DRAFT.** Not released yet: more features are expected to land before the release. Fill in every TODO, set the date, and remove this note when the installers are built.

**Release date:** TODO  
**Version:** 1.0.5

This release lets friends see each other's profiles, and gives the group a way forward when the deck runs out:

- Friend profiles: tap **View** next to a friend to see their photo, location, preferences, dietary restrictions and Would Eat list, and open any restaurant on it. Only accepted friends can see your Would Eat list.
- Collapsible profile sections: Preferences, Dietary Restrictions and the Would Eat list open and close with an arrow.
- When the deck runs out, the admin can relax the group's filters, or take **Our Best Pick**: the restaurant with the most likes, ties going to the highest score.
- Signing in to a second copy of the app no longer risks ending a session you were alone in. The older copy is closed only after the new one has joined.
- TODO (Bright): notifications.
- TODO (Carter): filter adjustment, and password change if it ships.
- Featured items: a restaurant's menu view opens with a scrollable row of its menu and gallery photos, above the popular dishes. Photos that don't load are skipped.

## Issues addressed

- #45 View friend profiles
- TODO: issue numbers for the deck-exhausted panel (#28?) and the features above.

## Before releasing

- Run `~Scripts/migrations/006_friend_would_eat.sql` in Supabase.
- Redeploy the server on Render (the rejoin fix changes server behaviour).

## Installers

- TODO `SwipeBitesClient-1.0.5.dmg`: macOS desktop client (Apple silicon). It connects to the hosted server, so nothing else needs to run. Sign in with Google or an email and password to start.
- TODO `SwipeBitesServer-1.0.5.dmg`: macOS server, for running a local server. Not needed for normal use, since the server is hosted on Render.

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
- TODO: any libraries added by the features above.

**Data and services**
- [Supabase](https://supabase.com/): database, Google sign-in and photo storage
- [Google Places API](https://developers.google.com/maps/documentation/places/web-service): restaurant data, hours and photos
- [Apify](https://apify.com/): menu scraping
- [ip-api.com](https://ip-api.com/): approximate location from the IP address
- [Google Maps](https://www.google.com/maps): directions links from the match screen
- [Render](https://render.com/): server hosting

**GenAI**: [Claude Code](https://claude.com/claude-code) (Anthropic) with Claude Opus 5.5. See [`~Documentation/genai/`](../genai/README.md) for the requirements, plans and task lists.
- **Friend profiles and collapsible sections** (`c98b9fd`, `927b0ab`, `d9dcaef`): Claude Code wrote them from an agreed plan. See `~Documentation/genai/friend-profiles/`.
- **Rejoin race fix** (`3aabd05`): Claude Code made the change after Savit worked out the fix (close the old connection only after the new one has joined).
- TODO (Josh): GenAI used for featured items (`4618bb0`), if any.
- TODO (team): GenAI used for the other features in this release, or a statement that none was used.
