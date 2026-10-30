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

- Josh: Database, Data Collection
- Savit: Algorithm, Server
- Carter: Web Session + Profiles, Geolocation
- Bright: UI/UX

## Installation
TODO

### Build for a server

The client endpoint is selected when building the `Client` module. Use the local server for development:

```bash
SWIPEBITES_SERVER_URL=http://localhost:8080 ./kotlin build -m Client -p jvm
```

Use the deployed server endpoint for a release build:

```bash
SWIPEBITES_SERVER_URL=https://swipebites-server-latest.onrender.com ./kotlin build -m Client -p jvm
```

If `SWIPEBITES_SERVER_URL` is omitted, the deployed endpoint above is used by default. The value is compiled into the client, so rebuild after changing it.

## Releases

- [Version 0.2 Release](https://git.uwaterloo.ca/cereid/SwipeBites/-/wikis/Version-0.2-Release)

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
TODO

## License
TODO

## Project status
Sprint 1
