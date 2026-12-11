# SwipeBites

## [Meeting Minutes](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Meeting-Minutes)

## Project Vision
SwipeBites is a collaborative restaurant-discovery app for indecisive friend groups and foodies who struggle to agree on where to eat. Users join a shared session where our algorithm presents local restaurants tailored to the group's combined dietary restrictions and past preferences. Users simply swipe right to "Eat" or left to "Skip". As the group swipes, the app completely eliminates the social friction of arguing in a group chat by automatically declaring a "Match" the moment everyone agrees on a location.

![SwipeBites main screen](~Documentation/UX/main-screen.png)

## [Main Page](http://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Main-Page)
Main Page is found by clicking the Main Page heading.

## User Documentation

### Supported Platforms
* **Prebuilt App:** macOS on Apple silicon, via `.dmg` installers in `~Releases/`.
* **From Source (JVM):** macOS, Windows, and Linux via `./kotlin run -m AppRemote`. *(Mobile targets are not included in the final release.)*

### Main Features & How They Work
* **Sign-in:** Sign in with your Google account, or sign up with an email and password, through Supabase Auth.
* **Group Sessions & Lobby Sync:** Create a new session to generate a shareable lobby code, or join an existing lobby with a code or friend invite. Every member sets their dietary restrictions and preferences in the lobby before starting.
* **Smart Restaurant Swiping:** Swipe right (**Eat**) or left (**Skip**) on Kitchener-Waterloo restaurants (~441 cached spots). Closed restaurants and places closing within 30 minutes are automatically filtered out, and each card displays live closing hours, distance, price tier, and dietary tags.
* **Menu Preview & Featured Items:** Click a restaurant card to see a scrollable row of its menu and gallery photos, then its popular dishes and prices, before deciding.
* **Live Recommendation Engine:** The deck dynamically re-ranks after every swipe based on the group's combined dietary restrictions, quality/distance scoring, and learned taste preferences.
* **Instant Match Screen:** As soon as all active lobby members swipe right on the same restaurant, a real-time WebSocket event triggers the **Match Found** screen with options to accept, reject, or get directions.
* **When the Deck Runs Out:** If nothing gets everyone's yes, the admin sees the group's filters and can adjust them and keep searching, or let the app pick the best match (the restaurant with the most likes) as **Our Best Pick**.
* **Profiles & Friends:** Customize your avatar, saved dietary restrictions, and cuisine preferences, search for friends by username, and invite them directly to lobbies.
* **Would Eat List:** Every restaurant you swipe right on is saved to your Would Eat list, which you can edit from your profile. The recommendation engine moves these restaurants up in future decks.
* **Friend Profiles:** Click **View** next to a friend to see their photo, location, preferences, dietary restrictions and Would Eat list, and open any restaurant on it. Only accepted friends can see your Would Eat list.
* **Light & Dark Appearance:** Choose Light, Dark or Match system in Settings.

### Product Demo
Check out a [demo](https://youtu.be/SPUKw-rl83Y) of our project on Youtube!

### Installation

#### Prebuilt desktop app
macOS installers for each release are in [`~Releases/`](~Releases). They connect to the deployed server, so nothing else needs to run locally. Sign in with Google or an email and password to start.

#### From source
The project builds with [Amper](https://github.com/JetBrains/amper) through the `./kotlin` wrapper (no Gradle). The wrapper downloads Amper and the JDK on first run.

1. Copy `.env.example` to `.env` and fill in the Supabase URL and publishable key and the Google client ID. The build generates a `Secrets` object from this file and fails if a required key is missing.
2. To have the server save swipes and learn tastes, also set `supabase-service-role-key` (or the `SUPABASE_SERVICE_ROLE_KEY` environment variable). It's read only by the server at runtime and never compiled into client builds. Without it the server still runs but saves nothing.
3. Run the SQL files in `~Scripts/migrations/` in order, in the Supabase SQL editor.

#### Run
The client's server endpoint is chosen by the app module. For development, run a local server and the local client:

```bash
./kotlin run -m Server     # terminal 1: ws://localhost:8080
./kotlin run -m AppLocal   # terminal 2
```

To use the deployed server instead, run `./kotlin run -m AppRemote`. The same targets are in the IDE's run-configuration dropdown. For packaged builds, use `./kotlin package -m AppLocal` or `./kotlin package -m AppRemote`.

#### Test
```bash
./kotlin test -p jvm
```
A plain `./kotlin test` also tries the iOS targets and fails without Xcode.

#### Deploy the server
The server runs on Render from the `Dockerfile`. Build the jar first, on a machine with `.env` present:

```bash
./kotlin package -m Server -f executable-jar
```


## Design Documents
Design Documents are below by clicking either of the three headings below.

#### [Project Proposal](https://git.uwaterloo.ca/cereid/SwipeBites/-/blob/main/~Documentation/product/SwipeBites_Product_Proposal.pdf?ref_type=heads)

#### [ER Diagram](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/ER-Diagram)

#### [Class Diagram](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Class-Diagram)


## [Visuals/Screenshots](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Final-Visuals)

## Team Contract

### [Team Reflections](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Team-Reflections)
Our reflections on proposed versus final features, our use of GenAI, teamwork, and technical challenges.

- Josh (j696wu@uwaterloo.ca): Database, Data Collection
- Savit (s87agarw@uwaterloo.ca): Algorithm, Server
- Carter (cereid@uwaterloo.ca): Web Session + Profiles, Geolocation
- Bright (b63wang@uwaterloo.ca): UI/UX


## Releases

- [Version 1.0.2 Release](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Version-1.0.2-Release)
- [Version 1.0.3 Release](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Version-1.0.3-Release)
- [Version 1.0.4 Release](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Version-1.0.4-Release)
- [Version 1.0.5 Release](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Version-1.0.5-Release)

## Roadmap
### Sprint 1
  - Pitch Presentation 
    - As required  in the rubric
- Figma / Architecture Design Docs    
    - As required in the rubric
    - Sketches of product screens
- Timeline
  - Tasks assigned to each member of the team using a Gantt chart
### Sprint 2: MVP
- Basic Functionality (Solo Version at Least)
  - This mode will present you places based on your preferences. You would swipe left for "Dont Like" and swipe right for "Would Eat"
  - Users should be able to view a card with a restaurant photo, name, and basic info.
- Basic UI
  - Basic implementation of the mockups, should be able to traverse through most of the menus. Users can swipe right ("Would Eat") or left ("Don't Like").
- Profile Logins  
  - Users should be able to register and login. Account session persistence, (Google, Apple, Facebook login methods for session token)
- Data / Database (Just Locations)
  - We restrict our MVP to the Kitchener-Waterloo area. Pre-fetch restaurant data (names, photos, basic hours) using the Google Places API or Yelp Fusion API and store it in our database.
- Algorithm (Beginning)
### Sprint 3: Group Collaboration / Advanced Matching
- Group Mode Functionality:  
  - Users can generate a lobby code and join the session. Use a websocket library to sync the lobby state across the multiple clients
  - The queue of locations presented to the lobby is shaped by joint preferences (e.g., filtering out sushi if no one likes it, filtering out dietary restrictions)
  
  - The goal is to get everyone to agree to a location, knowing users can order different meals.  
- More UI Screens (profile viewer, etc)
  - Examples could be profile viewer (for setting dietary restrictions), Friends/Lobby list, and a "Match Found" celebration screen. Refine previous UI if needed
- Sessions
- Server  
  - The backend tracks active swiping in a session. Once an intersection is found (everyone swiped right), blast a WebSocket event to trigger the Match screen.
- Database (Include Meals + Maybe Tags for Meals and Locations)  
    - Expand the database to include restaurant-level tags (e.g., `Vegan`, `Halal`, `Expensive`). 
### Launch: Discover Mode & Polish

- Discover Mode (Social Profiles):
    - Users curate public profiles with their "Would Eat" locations.
    - Users can browse profiles of friends or strangers. The recommendation engine surfaces people with similar tastes or overlapping wishlist locations to facilitate social connections over food.
- Automated Data Maintenance (Cron Jobs):  
  - Implement backend cron jobs (scheduled scripts) to run periodically (e.g., weekly) to ping Google/Yelp APIs and update our cached database with fresh open/close times, pricing, and ratings. 
- Geolocation (Distance Sorting):  
    - Request Android location permissions via Google Play Services Location API. Use the user's coordinates to sort the pre-cached KW database by distance, rather than doing real-time external API searches. 
- Algorithm
- UI/UX polishing  
  - Finalize UI, add graceful error handling
- Database (Finished Tagging & Reviews)  
  -   Allow users to submit post-meal ratings that feed back into the algorithm to influence future profile suggestions.
### Stretch Goals:
- Meetups Mode  
    - Calendar integration for future sessions 
- Offline Mode
    - Local Room Database caching for offline swiping
- Global Geolocation
    - Move beyond the KW area by implementing real-time, radius-based fetching for users traveling outside pre-cached zones.
- Menu Integration 
    - Pull structured menu items using scraping APIs to display directly on the swipe cards
## Authors and acknowledgment
Josh, Savit, Carter and Bright (CS 346, Fall 2026). Restaurant data from the Google Places API; menus scraped through Apify.

### Dependencies
- [Kotlin](https://kotlinlang.org/) and [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) (foundation, Material 3, Material Icons core, desktop): language and UI
- [Amper](https://github.com/JetBrains/amper): build system
- [Ktor](https://ktor.io/) 3.5.2: server (CIO, WebSockets) and client (core, CIO, Darwin, WebSockets)
- [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) 1.11.0: JSON for the WebSocket protocol and database rows
- [supabase-kt](https://github.com/supabase-community/supabase-kt) 3.8.0: Auth, Postgrest and Storage
- [Coil](https://coil-kt.github.io/coil/) 3.4.0: image loading
- Tests: [kotlin-test](https://kotlinlang.org/api/latest/kotlin.test/) 2.4.10, kotlinx-coroutines-test 1.11.0 and Ktor's server test host
- Services: [Supabase](https://supabase.com/) (database, Google sign-in, photo storage), [Google Places API](https://developers.google.com/maps/documentation/places/web-service) (restaurants, hours, photos), [Apify](https://apify.com/) (menus), [ip-api.com](https://ip-api.com/) (approximate location), [Render](https://render.com/) (server hosting)

### GenAI
- **Tools:** [Claude Code](https://claude.com/claude-code) (Anthropic), run in the repository and connected to IntelliJ IDEA; Gemini (Gemini CLI / Antigravity in IntelliJ IDEA); GitHub Copilot. Project context for every session comes from [`CLAUDE.md`](CLAUDE.md) (referenced by `GEMINI.md` for Gemini sessions).
- **Models:** Claude Opus 5.5 (Savit and Carter's work), Gemini (Josh's work), ChatGPT Luna 6 (Carter's work), Gemini Hydrogen 4.0 (Bright's work)
- **How it was prompted:** for each piece of work we wrote the requirements, the agent read the code and proposed a plan, and we revised it until we agreed. It then worked through the resulting task list, running checks/tests after each step, and we reviewed every diff before committing. The requirements, plans and task lists are in [`~Documentation/genai/`](~Documentation/genai/README.md).
- **What it was used for (Savit):** the recommendation engine (pipeline, learned taste, collaborative filtering, history rules, open-now filtering), verifying sign-in tokens on the server, swipe logging, the friends system, the appearance setting, the photo fallback script and most of the client tests. In the server refactor (steps 1–3), Savit wrote the code and Claude Code reviewed it.
- **What it was used for (Josh):** the Kitchener-Waterloo restaurant data collection, enrichment, photo CDN resolution and Supabase seeding scripts, as well as the menu scraping, gap-filling enrichment and menu-photo collection scripts.
- **What it was used for (Carter):** bug fixes and merging code; certain additions to UI components including circular progress indicators and spacing. Coauthoring for the framework files in the back-end (Server.kt, Session.kt, SessionManager.kt, etc) and a few UI components (WouldEatModal, PasswordViewModel, SearchExhaustedPanel, etc); some comments, scripts, and doc changes
- **AI-generated code is marked in the files.** Files that are mostly generated start with an `AI-generated:` comment. Files with generated sections start with an `AI-generated sections:` comment listing them.
- **What it was used for (Bright):** the light and dark colour themes (the palette in `Color.kt` and `Theme.kt`, and moving screens off hardcoded colours), debugging and improving the join, lobby, match, profile, settings and login screens, and the invite notification banner. Gemini also suggested features, some of which Bright adapted.

## Project status
Launch phase (December 2026). Sprints 1–3 are complete. Compared with the roadmap above:

**Built**
- Sign-in through Supabase, with Google or an email and password. The server verifies every client's token, and there are no guests.
- Group sessions: create one or join by code, per-member filters in the lobby, a synced swipe deck, an instant Match Found screen with accept/reject, and directions to the match.
- Profiles with preferences, dietary restrictions and avatars. Two-way friends with requests, username search and session invites, and friend profiles that show each other's Would Eat lists.
- A Would Eat list per user, filled by right swipes and editable from the profile. The engine lifts these restaurants in that user's decks.
- ~441 Kitchener-Waterloo restaurants with photos, hours, cuisine and dietary tags, and menus (the "Menu Integration" stretch goal): tap a card to see popular dishes and prices.
- Recommendation engine: combined dietary filtering, costed relaxation of soft filters (distance, rating, price, opening hours, recent matches, repeated rejections), scoring on quality, distance, price, learned cuisine taste and collaborative filtering, diversity re-ranking with an exploration slot, and re-ranking after every swipe. See [`~Documentation/recommendation-engine.md`](~Documentation/recommendation-engine.md).
- Open-now filtering: closed places and places closing within 30 minutes are left out, and each card shows its hours ("Open until 10 PM").
- Every swipe and match decision is stored, and each member's taste is learned from them.

**Changed or not built**
- Desktop (Compose) only. The shared client library also targets Android and iOS, but there are no mobile app modules.
- Login is Google or email and password (no Apple or Facebook).
- Location is approximated from the IP address rather than from device GPS. Decks centre on UW when a member is outside Kitchener-Waterloo.
- Post-meal ratings aren't built. The engine learns from swipes and match decisions instead.
- Discover mode, manually adding to a wishlist, and scheduled data refresh (cron) aren't built. The restaurant data is refreshed by running the scripts in `~Scripts/` by hand.
- Other stretch goals (meetups, offline mode, global geolocation) weren't started.

## Grading Instructions
Setup instructions are provided below.

### Quickest Setup
1. **macOS:** Download the latest `.dmg` installer from [`~Releases/`](~Releases) and launch **SwipeBites**.
2. **Windows / Linux:** Clone the repository and run `./kotlin run -m AppRemote`.
3. Sign in with any Google account, or create an account by clicking Sign Up and entering an email and a password *(Note: Because Render's free tier spins down after inactivity, the first login or session creation may take ~30–50 seconds while the server wakes up.)*

### Testing Group Matching Alone
To test multi-user group matching on one computer:
1. Open **two (or more) instances** of the app (e.g., run `./kotlin run -m AppRemote` in two separate terminals, or open the installed app alongside a source run).
2. Log in with **two (or more) different accounts** (Google or email).
3. Create a lobby in Window 1, copy the lobby code, and join from Window 2. For extra windows, do the same action as Window 2.
4. Swipe right on the same restaurant in both windows to trigger the **Match Found** screen.
