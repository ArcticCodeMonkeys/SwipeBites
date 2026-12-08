# SwipeBites

## [Meeting Minutes](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Meeting-Minutes)

## Project Vision
SwipeBites is a collaborative restaurant-discovery app for indecisive friend groups and foodies who struggle to agree on where to eat.

Unlike standard map and review apps that just provide overwhelming lists, SwipeBites gamifies the group decision process. Users join a shared session where our algorithm presents local restaurants tailored to the group's combined dietary restrictions and past preferences. Users simply swipe right to "Eat" or left to "Skip". As the group swipes, the app completely eliminates the social friction of arguing in a group chat by automatically declaring a "Match" the moment everyone agrees on a location.


## Project Requirements:
- Present nearby, preferable dining options to streamline the process of looking for restaurants.
- Display food options in an enticing manner and make the decision making process simple (swipe left or right).
- Allow friends to join a session and automatically confirm any shared matches that occur.
- Include key information such as a location's distance, dietary options, and price range.
- Filter presented options by allergies and dietary restrictions of members of the group.
- Allow user's to customize their profiles and share options about their favorite food places
- Include rating system, allowing users to rate certain dishes and locations to refine their algorithm and display to friends.
- For each user, present a curated list of food options (1-3 meals) based on previously enjoyed meals and/or locations.
- Make the login / sign up process simple and quick to set up (Google, Apple, Facebook login methods)

## [Visuals](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Visuals)
- Visuals have been added, which are simple sketches of the features of the application
- These will be better implemented later on

## Team Contract

- Josh (j696wu@uwaterloo.ca): Database, Data Collection
- Savit (s87agarw@uwaterloo.ca): Algorithm, Server
- Carter (cereid@uwaterloo.ca): Web Session + Profiles, Geolocation
- Bright (b63wang@uwaterloo.ca): UI/UX

## Installation

### Prebuilt desktop app
macOS installers for each release are in [`~Releases/`](~Releases). They connect to the deployed server, so nothing else needs to run locally. Sign in with Google to start.

### From source
The project builds with [Amper](https://github.com/JetBrains/amper) through the `./kotlin` wrapper (no Gradle). The wrapper downloads Amper and the JDK on first run.

1. Copy `.env.example` to `.env` and fill in the Supabase URL and publishable key and the Google client ID. The build generates a `Secrets` object from this file and fails if a required key is missing.
2. To have the server save swipes and learn tastes, also set `supabase-service-role-key` (or the `SUPABASE_SERVICE_ROLE_KEY` environment variable). It's read only by the server at runtime and never compiled into client builds. Without it the server still runs but saves nothing.
3. Run the SQL files in `~Scripts/migrations/` in order, in the Supabase SQL editor.

### Run
The client's server endpoint is chosen by the app module. For development, run a local server and the local client:

```bash
./kotlin run -m Server     # terminal 1: ws://localhost:8080
./kotlin run -m AppLocal   # terminal 2
```

To use the deployed server instead, run `./kotlin run -m AppRemote`. The same targets are in the IDE's run-configuration dropdown. For packaged builds, use `./kotlin package -m AppLocal` or `./kotlin package -m AppRemote`.

### Test
```bash
./kotlin test -p jvm
```
A plain `./kotlin test` also tries the iOS targets and fails without Xcode.

### Deploy the server
The server runs on Render from the `Dockerfile`. Build the jar first, on a machine with `.env` present:

```bash
./kotlin package -m Server -f executable-jar
```

## Releases

- [Version 0.2 Release](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Version-0.2-Release)
- [Version 1.0.3 Release](~Documentation/releases/Version%201.0.3%20Release.md)
- [Version 1.0.4 Release](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Version-1.0.4-Release)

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

## License
TODO

## Project status
Launch phase (December 2026). Sprints 1–3 are complete. Compared with the roadmap above:

**Built**
- Google sign-in through Supabase. The server verifies every client's token, and there are no guests.
- Group sessions: create one or join by code, per-member filters in the lobby, a synced swipe deck, an instant Match Found screen with accept/reject, and directions to the match.
- Profiles with preferences, dietary restrictions and avatars. Two-way friends with requests, username search and session invites.
- ~441 Kitchener-Waterloo restaurants with photos, hours, cuisine and dietary tags, and menus (the "Menu Integration" stretch goal): tap a card to see popular dishes and prices.
- Recommendation engine: combined dietary filtering, costed relaxation of soft filters (distance, rating, price, opening hours, recent matches, repeated rejections), scoring on quality, distance, price, learned cuisine taste and collaborative filtering, diversity re-ranking with an exploration slot, and re-ranking after every swipe. See [`~Documentation/recommendation-engine.md`](~Documentation/recommendation-engine.md).
- Open-now filtering: closed places and places closing within 30 minutes are left out, and each card shows its hours ("Open until 10 PM").
- Every swipe and match decision is stored, and each member's taste is learned from them.

**Changed or not built**
- Desktop (Compose) only. The shared client library also targets Android and iOS, but there are no mobile app modules.
- Google is the only login method (no Apple or Facebook).
- Location is approximated from the IP address rather than from device GPS. Decks centre on UW when a member is outside Kitchener-Waterloo.
- Post-meal ratings aren't built. The engine learns from swipes and match decisions instead.
- Discover mode, manually adding to a wishlist, and scheduled data refresh (cron) aren't built. The restaurant data is refreshed by running the scripts in `~Scripts/` by hand.
- Other stretch goals (meetups, offline mode, global geolocation) weren't started.
