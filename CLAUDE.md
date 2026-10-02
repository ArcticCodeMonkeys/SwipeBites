switc# SwipeBites

## Project Overview
Collaborative restaurant-discovery app where friend groups join a shared swiping session to find a restaurant everyone agrees on. Built as a Kotlin Multiplatform (KMP) project targeting Android, iOS, and Desktop (for dev testing).

## Architecture

### Modules
- **App/** — KMP Compose UI (Android/iOS/JVM). Contains the main composable UI and WebSocket client.
- **DesktopApp/** — Compose Desktop wrapper that reuses App's composables. Dev/testing client.
- **Server/** — Ktor server (Netty, port 8080). WebSocket endpoint at `/session/{id}`. In-memory session management.
- **Shared/** — KMP library with common data models (`User`, `Message`, `SessionInfo`) shared across client and server.

### Build System
Uses **Amper** (JetBrains build system, v0.12.2) — NOT Gradle. Config files are `module.yaml` (per module) and `project.yaml` (root).
- Build: `./kotlin build <Module>`
- Run: `./kotlin run Server` / `./kotlin run DesktopApp`

### Key Dependencies
- **Ktor 3.5.2** — HTTP server (Netty) + WebSocket client/server
- **Jetpack Compose / Compose Desktop** — UI framework
- **kotlinx.serialization** — will be needed for structured JSON messaging (not yet integrated)

## Team Roles
- **Savit** — Algorithm (recommendation engine), Server
- **Carter** — WebSocket sessions, Profiles, OAuth login, Geolocation
- **Josh** — Database, Restaurant data collection (Google Places / Yelp API)
- **Bright** — UI/UX (Compose)

## Current State (as of Sprint 1)
- WebSocket server with in-memory session creation, user join/leave tracking
- Desktop client with connect/disconnect and yes/no button placeholders
- Shared `Message` sealed interface defined but not yet used (server still uses raw text strings)
- No database, no restaurant data, no auth, no swipe UI, no algorithm

## Technical Decisions (Pending/In Progress)
- **REST vs WebSocket:** Undecided whether session creation/validation uses REST endpoints alongside WebSocket, or is purely WebSocket-based. Design doc (`websocket-design.mmd`) shows a hybrid approach.
- **Database:** Not yet chosen. Likely SQLite/Exposed or PostgreSQL.
- **Algorithm:** Hybrid collaborative filtering + content-based approach planned. Will use past swipe history, user similarity, and restaurant metadata (distance, rating, dietary tags) for ranking.

## Code Conventions
- Kotlin with Compose Multiplatform
- Amper `module.yaml` for module config (not `build.gradle`)
- Shared models go in `Shared/src/`
- Server entry point: `Server/src/main.kt` → `ServerKt`
- Desktop entry point: `DesktopApp/src/main.kt` → `MainKt`

## Important Patterns
- `SessionManager` handles session lifecycle and user management with `synchronized` blocks for thread safety
- `NetworkClient` wraps Ktor's WebSocket client with connect/send/receive/disconnect
- `Message` sealed interface in Shared defines the protocol (JoinSession, LeaveSession, Send) — intended to replace raw string messaging

## Running the App
```bash
# Terminal 1: Start server
./kotlin run Server
# Note the printed session ID

# Terminal 2: Start desktop client
./kotlin run DesktopApp
# Enter the session ID + a username, click Connect
```

## Documentation
- `Documentation/backend-architecture.mmd` — Server-side session flow sequence diagram
- `Documentation/websocket-design.mmd` — Full user join flow with deep linking
- `Documentation/gantt.mmd` — Project timeline (CS 346 F26)
- `Documentation/SwipeBites_Product_Proposal.pdf` — Full product proposal
- `User_Requirements.md` — Personas, scenarios, user stories
- `README.md` — Project vision, requirements, roadmap
