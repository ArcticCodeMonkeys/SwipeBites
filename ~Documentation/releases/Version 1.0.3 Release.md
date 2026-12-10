# Version 1.0.3 Release

**Release date:** 13-Nov-2026  
**Version:** 1.0.3

This release expands SwipeBites from a shared swiping prototype into a more personalized and social restaurant-discovery experience:

- Compose Desktop application with Google login, profile, friends, session setup, lobby, swipe deck, and match-found screens.
- Google authentication through Supabase, with automatic loading or creation of a user profile.
- Editable profiles with display name, location, food preferences, dietary restrictions, and a profile photo.
- Cross-platform avatar picking and Supabase Storage uploads, with profile photos displayed throughout the client.
- Persistent Supabase profile data for preferences, dietary restrictions, saved “Would Eat” restaurants, friend lists, and swipe history.
- Friends management by username, including duplicate protection, self-add protection, clear errors, and a friend list modal.
- Session participant viewing from the lobby, alongside session creation and joining by session ID.
- Configurable session filters for distance, minimum rating, maximum price, and vegetarian, vegan, halal, and gluten-free requirements.
- Real-time WebSocket communication for lobby membership, session start, restaurant decks, swipes, deck reordering, matches, and errors.
- Restaurant cards with photos, names, ratings, price levels, cuisine and dietary tags, distance, swipe gestures, and recommendation explanations.
- A multi-stage recommendation engine that generates candidates, applies hard dietary and price constraints, relaxes soft distance and rating limits when necessary, scores restaurants for each member, and combines those scores for the group.
- Profile-aware recommendation scoring using cuisine taste, dietary fit, quality, distance, price, and disagreement penalties so restaurants that work for the whole group rank higher.
- Cuisine taxonomy mapping from profile preferences to restaurant categories, plus diversity re-ranking to avoid repetitive restaurant types.
- In-session recommendation adaptation: partial matches and group cuisine affinities rise after each swipe, while rejected restaurants move down.
- Synchronized swipe tracking that announces a match when every participant likes the same restaurant.
- Desktop executable JAR packaging for distribution.

See the [GitLab issues list](https://git.uwaterloo.ca/cereid/SwipeBites/-/issues) for related work.

## Attribution

**Libraries**
- [Kotlin](https://kotlinlang.org/) and [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) (foundation, Material 3, desktop): language and UI
- [Amper](https://github.com/JetBrains/amper): build system
- [Ktor](https://ktor.io/) 3.5.2: server (CIO, WebSockets) and client (core, CIO, Darwin, WebSockets)
- [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) 1.11.0: JSON for the WebSocket protocol and database rows
- [supabase-kt](https://github.com/supabase-community/supabase-kt) 3.8.0: Auth, Postgrest and Storage (profile photos)
- [Coil](https://coil-kt.github.io/coil/) 3.4.0: image loading
- [kotlin-test](https://kotlinlang.org/api/latest/kotlin.test/) 2.4.10 and Ktor's server test host: tests

**Data and services**
- [Supabase](https://supabase.com/): database, Google sign-in and photo storage
- [Google Places API](https://developers.google.com/maps/documentation/places/web-service): restaurant data
- [ip-api.com](https://ip-api.com/): approximate location from the IP address
- [Render](https://render.com/): server hosting

**GenAI**: [Claude Code](https://claude.com/claude-code) (Anthropic) with Claude Opus 5.5 (Savit), and Gemini via Gemini CLI / Antigravity in IntelliJ (Josh). See [`~Documentation/genai/`](../genai/README.md) for the requirements, plans and task lists.
- **Recommendation engine rebuild** (`ee3202d`, `c07704c`, `6c5de15`): Claude Code wrote it from an agreed plan, under demo deadline pressure. See `~Documentation/genai/rec-engine/`.
- **Server refactor, steps 1–3** (`f3a858a`, `36768e2`): Savit wrote the code; Claude Code explained each step and reviewed the diffs. See `~Documentation/genai/server-refactor/`.
- **Restaurant enrichment, photo resolution and catalog expansion** (`1f61f0a`, `d3aff97`, `0572a4c`): Gemini wrote `enrich_restaurants.py` and updated `collect_data.py`, `resolve_photos.py` and `seed_supabase.py` to expand the KW catalog to 400+ locations and drop places without photos. See `~Documentation/genai/data-collection/`.
- **Initial website menu and multi-photo collector** (`6095531`): Gemini wrote `collect_menus.py` to fetch multi-photo food galleries and scrape verified website menus. See `~Documentation/genai/menu-collection/`.
- *TODO (team): add any other GenAI use in this release.*
