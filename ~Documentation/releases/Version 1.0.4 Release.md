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
