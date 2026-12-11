# SwipeBites

## Project Overview
Collaborative restaurant-discovery app where friend groups join a shared swiping session to find a restaurant everyone agrees on. Built as a Kotlin Multiplatform (KMP) project targeting Android, iOS, and Desktop.

## Architecture

### Modules
- **Client/** — KMP Compose UI library (`App()` composable, screens, view models) and the WebSocket `NetworkClient`.
- **AppLocal/** — Desktop app pointed at a local server (`ws://localhost:8080`). Use this for development.
- **AppRemote/** — Desktop app pointed at the deployed server on Render.
- **~DesktopApp/** — Desktop app used to package releases (`~Releases/*.dmg`).
- **Server/** — Ktor server (CIO, port 8080, or `PORT`). REST `POST /session`, WebSocket `/session/{id}`, in-memory sessions, and the recommendation engine.
- **Shared/** — KMP library shared by client and server: the `Message` protocol, `FilterCriteria`, `User`, and the client's Supabase helpers (`SupabaseClient.kt`).
- **build-config/** — Amper plugin that generates `Secrets` from `.env` (Supabase URL and publishable key, Google client ID, server URL).

### Build System
Uses **Amper** (JetBrains build system) — NOT Gradle. Config files are `module.yaml` (per module) and `project.yaml` (root).
- Build one module: `./kotlin build -m <Module>`
- Run: `./kotlin run -m Server` / `./kotlin run -m AppLocal`
- Test: `./kotlin test -p jvm` (a plain `./kotlin test` also tries iOS and fails without Xcode)
- Server jar for the Docker image: `./kotlin package -m Server -f executable-jar`

### Key Dependencies
- **Ktor 3.5.2** — HTTP/WebSocket server (CIO) and client
- **Compose Multiplatform** — UI
- **kotlinx.serialization** — JSON for `Message` and Supabase rows
- **supabase-kt 3.8.0** — Postgrest, Auth (Google OAuth and email/password), Storage

### Data (Supabase)
- `locations` — the restaurant catalog (~441 in Kitchener-Waterloo), seeded by `~Scripts/`.
- `profiles` — user profiles (preferences, dietary restrictions). The old `friend_list` column is superseded by `friendships`; the old `swipes` column (restaurant names) was dropped for `would_eat`.
- `would_eat` — each user's saved "Would Eat" restaurants by location ID. The client edits its own rows under RLS (`~Scripts/migrations/005_would_eat.sql`), and accepted friends can read them for the friend profile view (`006_friend_would_eat.sql`); helpers in `Shared/src/WouldEat.kt`, state in `WouldEatViewModel`. Right swipes add to it; only the user removes from it. The server reads it on join and lifts these restaurants in the deck.
- `friendships`, `session_invites` — two-way friends (pending → accepted) and invites to a live session. The client reads and writes these directly, so RLS policies guard them (`~Scripts/migrations/004_friends.sql`); helpers in `Shared/src/Friends.kt`, state in `FriendsViewModel`.
- `swipes`, `session_outcomes`, `user_taste` — written only by the server with the service-role key (RLS on, no policies). Schema in `~Scripts/migrations/`, run by hand in the Supabase SQL editor.
- The server reads the service-role key at runtime from `SUPABASE_SERVICE_ROLE_KEY` or `.env` (`supabase-service-role-key`). It's never put in the generated `Secrets`, because client builds share that file.

## Team Roles
- **Savit** — Algorithm (recommendation engine), Server
- **Carter** — WebSocket sessions, Profiles, OAuth login, Geolocation
- **Josh** — Database, Restaurant data collection (Google Places / Yelp API)
- **Bright** — UI/UX (Compose)

## Current State (November 2026)
- Sign-in through Supabase, with Google or an email and password. The server verifies each client's access token on join and on `POST /session`; there are no guests.
- Lobby with per-member filters, swipe deck, match accept/reject, profiles with friends and avatars.
- Recommendation engine (`Server/src/domain/`): candidate generation with costed relaxations, scoring (quality, distance, price, learned taste, collaborative filtering, dietary), diversity re-rank with an exploration slot, and in-session adaptation after every swipe. See `~Documentation/recommendation-engine.md`.
- Every swipe and match decision is saved; each member's taste is loaded on join and updated when they leave.
- Next steps are tracked in `~Documentation/rec-engine-next-steps.md`.

## Code Conventions
- Kotlin with Compose Multiplatform
- Amper `module.yaml` for module config (not `build.gradle`)
- Shared models go in `Shared/src/`
- Server entry point: `main()` in `Server/src/app/Server.kt` → `ServerKt`
- Desktop entry points: `<Module>/src/main.kt` → `MainKt`
- Database row classes use the column names as property names (`account_id`, `location_id`)

## Important Patterns
- `Message` (sealed interface in `Shared/src/Message.kt`) is the whole WebSocket protocol, as JSON.
- `SessionManager` and `Session` guard shared state with `synchronized`; `SessionSocket` handles one connection's messages.
- Database writes from a socket run on the application scope (`inBackground`), so a swipe never waits on Supabase and a write outlives a disconnect.
- `RecommendationEngine` is pure: everything it needs arrives in a `DeckRequest`, so it's tested without a server.
- Tests use fakes (`FakeRestaurantRepository`, `FakeAccountVerifier`, `RecordingSwipeRepository`) passed into `Application.module(...)`.
- Client view models that call Supabase take a backend interface (`FriendsBackend`, `WouldEatBackend`) that defaults to the real calls; `Client/test/` passes fakes. Run them with `./kotlin test -p jvm -m Client`.

## Running the App
```bash
# Terminal 1: start the server
./kotlin run -m Server

# Terminal 2: start a desktop client pointed at it
./kotlin run -m AppLocal
# Sign in (Google or email), then create a session or join one by ID
```

An offline simulation of the engine lives in `Server/test/sim/` (gitignored); see the comment at the top of `SimTest.kt`.

## Documentation
- `~Documentation/genai/` — GenAI requirements, plans and task lists for the course, one folder per piece of work
- `~Documentation/recommendation-engine.md` — how the engine works, with simulation results
- `~Documentation/rec-engine-next-steps.md` — engine roadmap and status
- `~Documentation/architecture/` — backend and WebSocket sequence diagrams
- `~Documentation/planning/gantt.mmd` — project timeline (CS 346 F26)
- `~Documentation/product/SwipeBites_Product_Proposal.pdf` — product proposal
- `~Documentation/User_Requirements.md` — personas, scenarios, user stories
- `README.md` — project vision, requirements, roadmap
