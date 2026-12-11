# Version 1.0.4 Release

**Release date:** 04-Dec-2026  
**Version:** 1.0.4

This release adds a real social layer, learns from every swipe, and polishes the app for launch:

- Two-way friends: send, accept, and decline friend requests, search users by username, and invite friends straight into a live session.
- Unique usernames, emails, and profile IDs, enforced in the database.
- Reworked "Would Eat" list: right swipes add restaurants to it, and you can search for places to add or remove them yourself. Restaurants on members' lists get a small boost in the group deck.
- Restaurant menus: tap a card to see popular dishes with prices, scraped from restaurant menus and reviews.
- Opening hours on cards. Restaurants that are closed or about to close are left out of the deck.
- One location per chain, so the deck doesn't repeat the same restaurant.
- Card photos fall back to other photos when one doesn't load.
- "Get directions" from the match screen, with a redesigned match screen.
- Members who leave a session can rejoin and keep their swipes. Sessions that have already started can't be joined by new users.
- Light, dark, and match-system appearance settings, a new logo and app name, and theme colours to match.
- Every swipe and match decision is saved, and each member's cuisine taste is learned from their swipe history.
- Recommendation engine improvements: collaborative filtering, an exploration slot, rescoring for late joiners, leaving out places the group matched on recently or someone keeps rejecting, and choosing the cheapest set of filter relaxations when the filters are too strict.
- Decks centre on the University of Waterloo when members are outside Kitchener-Waterloo.
- Security: the server verifies each client's Supabase access token instead of trusting the account ID it sends.
- 138 unit tests across the server, recommendation engine, and client view models.

See the [GitLab issues list](https://git.uwaterloo.ca/cereid/SwipeBites/-/issues) for related work.

## Installers

- `SwipeBitesClient-1.0.4.dmg`: macOS desktop client (Apple silicon). It connects to the hosted server, so nothing else needs to run. Sign in with Google to start.
- `SwipeBitesServer-1.0.4.dmg`: macOS server, for running a local server. Not needed for normal use, since the server is hosted on Render.

## Attribution

**Libraries**
- [Kotlin](https://kotlinlang.org/) and [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) (foundation, Material 3, desktop): language and UI
- [Amper](https://github.com/JetBrains/amper): build system
- [Ktor](https://ktor.io/) 3.5.2: server (CIO, WebSockets) and client (core, CIO, Darwin, WebSockets)
- [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) 1.11.0: JSON for the WebSocket protocol and database rows
- [supabase-kt](https://github.com/supabase-community/supabase-kt) 3.8.0: Auth, Postgrest and Storage (profile photos)
- [Coil](https://coil-kt.github.io/coil/) 3.4.0: image loading
- [kotlin-test](https://kotlinlang.org/api/latest/kotlin.test/) 2.4.10 and Ktor's server test host: tests, with kotlinx-coroutines-test 1.11.0
- jpackage (JDK 25): macOS installers

**Data and services**
- [Supabase](https://supabase.com/): database, Google sign-in and photo storage
- [Google Places API](https://developers.google.com/maps/documentation/places/web-service): restaurant data, hours and photos
- [Apify](https://apify.com/): menu scraping
- [ip-api.com](https://ip-api.com/): approximate location from the IP address
- [Google Maps](https://www.google.com/maps): directions links from the match screen
- [Render](https://render.com/): server hosting

**GenAI**: [Claude Code](https://claude.com/claude-code) (Anthropic) with Claude Opus 5.5 (Savit), and Gemini via Gemini CLI / Antigravity in IntelliJ (Josh). See [`~Documentation/genai/`](../genai/README.md) for the requirements, plans and task lists.
- **Learning from stored swipes** (`8f20cce`, `fe456a4`, `8f0beb9`, `c2a654b`, `371194a`): swipe logging, learned taste, collaborative filtering, history rules and the exploration slot. Savit set the design and constraints; Claude Code wrote the code, including the taste rule at Savit's request. See `~Documentation/genai/rec-engine/`.
- **Verified sign-in tokens** (`7192042`): step 5 of the server refactor. See `~Documentation/genai/server-refactor/`.
- **Two-way friends and session invites** (`574e5d5`). See `~Documentation/genai/friends/`.
- **Open-now filtering and hours on cards** (`ada4db4`), **one location per chain** (`9e26c04`), the **appearance setting** (`4c4a452`, `64c3a58`), the **photo fallback** and `refresh_photos.py` (`103de83`), the **Would Eat bonus** sizing (`772d5af`), **client tests** (`e4599a4`) and **release packaging** (`47b8b99`).
- **Required opening hours in data collection and seeding** (`7ea313a`): Gemini updated `collect_data.py` and `seed_supabase.py` to filter out restaurants without valid opening hours. See `~Documentation/genai/data-collection/`.
- **Apify Uber Eats menus, gap-filling menu enrichment and menu photos** (`7ea313a`, `cc3a43e`, `001ea18`): Gemini wrote `collect_apify_menus.py`, `enrich_missing_menus.py` and `collect_menu_photos.py` to scrape Uber Eats, ordering portals, PDF menus, review-mentioned dishes and visual menu pages. See `~Documentation/genai/menu-collection/`.
- *TODO (team): add any other GenAI use in this release.*
