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
