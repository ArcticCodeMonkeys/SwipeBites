# Version 0.2 Release

**Release date:** 23-Oct-2026  
**Version:** 0.2

This first release delivers the core SwipeBites experience:

- Compose Desktop application with login, session setup, lobby, swipe deck, and match-found screens.
- Google authentication through Supabase, including loading or creating a user profile.
- Session creation and joining by session ID, with an administrator who can start the session.
- Real-time WebSocket communication for joins, lobby membership, session start, restaurant decks, swipes, matches, and errors.
- Restaurant cards with names, photos, ratings, price levels, cuisine tags, dietary flags, and distance.
- Supabase-backed restaurant and profile data, plus a seed endpoint for loading restaurant records.
- Recommendation ranking that filters dietary restrictions and price limits, then scores restaurants by rating, distance, and price.
- Synchronized swipe tracking that announces a match when every participant likes the same restaurant.
- Desktop executable JAR packaging for distribution.

See the [GitLab issues list](https://git.uwaterloo.ca/cereid/SwipeBites/-/issues) for related work.

## Installers

- `SwipeBites-0.2.dmg` - macOS desktop client
- `SwipeBites-Server-0.2.dmg` - macOS server service

## Attribution

**Libraries**
- [Kotlin](https://kotlinlang.org/) and [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) (foundation, Material 3, desktop): language and UI
- [Amper](https://github.com/JetBrains/amper): build system
- [Ktor](https://ktor.io/) 3.5.2: server (CIO, WebSockets) and client (core, CIO, Darwin, WebSockets)
- [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) 1.11.0: JSON for the WebSocket protocol and database rows
- [supabase-kt](https://github.com/supabase-community/supabase-kt) 3.8.0: Auth and Postgrest
- [Coil](https://coil-kt.github.io/coil/) 3.4.0: image loading

**Data and services**
- [Supabase](https://supabase.com/): database and Google sign-in
- [Google Places API](https://developers.google.com/maps/documentation/places/web-service): restaurant data, collected by the scripts in `~Scripts/`

**GenAI**
- Claude Code (Anthropic) was set up in the repository on 2026-10-01 (`b1cd4c4`).
- **Restaurant data collection and seeding** (`a825eed`): Josh used Gemini (Gemini CLI / Antigravity in IntelliJ) to write the initial `collect_data.py` and `seed_supabase.py` scripts. See `~Documentation/genai/data-collection/`.
- *TODO (team): say what other GenAI was used in this release, or state that it wasn't.*
