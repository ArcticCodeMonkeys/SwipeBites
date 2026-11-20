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
