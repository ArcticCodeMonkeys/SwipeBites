# Rec engine: handoff and next steps

*Written 2026-11-19 so the next session can start straight away. The full design is in [`recommendation-engine.md`](recommendation-engine.md), under "Roadmap: learning from stored swipes".*

## Where things stand

- **Branch:** `savit/rec-engine-demo`, rebased onto `origin/main` (`8c47cb2`).
  - Two commits ahead of `main`: `13f21af` (choose the cheapest set of filter relaxations; price is a soft filter) and `392807d` (centre decks on UW; always show the Google account picker).
  - **Not pushed.** The remote branch was deleted after the last merge, so push with `git push -u origin savit/rec-engine-demo`.
- **Uncommitted:** `recommendation-engine.md` (the new roadmap section) and this file.
- **Tests:** run `./kotlin test -p jvm`; all 69 pass. A plain `./kotlin test` fails on iOS because Xcode isn't installed.
- **Build a single module:** `./kotlin build -m <Module>`. The `./kotlin build <Module>` form in CLAUDE.md doesn't work.
- **Open teammate branches:** Bright's `b63wang-main-patch-89842` / `-43216` / `-92799` add `LoginScreen`, `LogoutScreen` and `SettingsScreen`. None are wired into `App.kt` yet, and `LoginScreen` may duplicate `AuthScreen`. `b63wang-main-patch-44088` is out of date and has a broken filename (`SessionLobbyScreen/kt`).
- **Stashes:** `stash@{0}` (filter chips / match screen on `main`; may already be merged) and `stash@{1}` (auth work in progress for refactor step 5).

## Decisions made

1. **Store every swipe raw.** It's the source of truth. Taste vectors are a **derived cache** (`user_taste`) with a `formula_version`, so they can always be rebuilt.
2. **Storage isn't a concern at our scale.** The free tier holds about 3–4 million swipes; class-scale use is about 18 MB a year. If it ever is, keep only the last ~6 months or 500 swipes per user.
3. **Served versus pending vectors:** the vector loaded at join stays frozen for that session's deck. In-session learning happens in stage 4, and the result is committed once when the member leaves or the session ends. Only global data (the CF table, popularity) is rebuilt on a timer.
4. **CF is a scoring feature, not a candidate source**, while the catalog is about 441 restaurants.
5. **One update rule at two speeds:** fast in the session (stage 4), slow when committed to `user_taste`.

## Changes to make, in order

### 1. Stable restaurant ID — decided 2026-11-19: use `locations.id`
Swipes key on the existing `locations.id` UUID, with `on delete restrict` so deleting a restaurant can't silently erase history. Re-seeding is rare enough not to plan around. The `place_id` work below is now optional (it would let the seed script refresh ratings without duplicates). Note that `collect_data.py` fetches Google's ID but drops it from its output, so `place_id` would need a backfill.
- [ ] (Optional) Add a `place_id TEXT UNIQUE` column to `locations`.
- [ ] Change `~Scripts/seed_supabase.py` to upsert on `place_id` instead of insert-only with a `name + address` duplicate check. This also refreshes ratings.
- [ ] Map `place_id` into `Location` / `Restaurant` in `Server/src/data/RestaurantRepository.kt`.

### 2. Verified identity — done 2026-11-19 (`7192042`)
- [x] The server verifies the Supabase access token on join and on `POST /session`. No guests: a missing or rejected token makes the client refresh and retry once, then sign in again; if it can't be checked, the join is refused.
- [x] `accountId` on `User` and `MemberProfile`.

### 3. Record data (mechanical; Claude can write it)
- [x] Write the tables in `~Scripts/migrations/001_swipe_logging.sql` (uses `location_id`, not `place_id`; adds `score_breakdown jsonb`). **Not yet run on Supabase.**
  - `swipes(account_id, place_id, session_id, liked, deck_position, served_score, engine_version, explore, created_at)`, with an index on `(account_id, created_at desc)`
  - `session_outcomes(session_id, matched_place_id, accepted, member_count, swipes_to_match, ended_at)`
  - `user_taste(account_id PK, vector, swipe_count, formula_version, updated_at)`
- [x] Add `SwipeRepository` in `Server/src/data/`. It writes with the service-role key, read at runtime from `SUPABASE_SERVICE_ROLE_KEY` or `.env` and never compiled into `Secrets`. Without a key the server logs nothing.
- [x] Save each swipe in the background from `SessionSocket.onSwipe`, on the application scope so a write outlives a disconnect. Guests (no `accountId`) aren't saved.
- [x] Write `session_outcomes` in `onMatchDecision` (one row per accept or reject).
- [ ] **Kept for now:** the client-side `updateProfileSwipes` also feeds the "saved restaurants" list (`App.kt:719`), so removing it breaks that UI. Replace it with a server-backed list later (Carter/Bright).
- [ ] Set `SUPABASE_SERVICE_ROLE_KEY` on Render.

### 4. Taste vectors — done 2026-11-19
The rule is in `recommendation-engine.md` under "Taste", with simulation results.
- [x] Load each member's `user_taste` on **join** (not `onStart`, so late joiners are covered), rebuilding from `swipes` when missing or outdated.
- [x] `RestaurantScorer`: taste is Σ v_c / √m in [−1, 1], profile picks blended per cuisine.
- [x] `SessionAdaptation`: same rule from session swipes only.
- [x] Commit to `user_taste` when a member leaves (the session ending disconnects everyone).
- [ ] Show "cuisines we think you like" (`TasteVector.confidentLikes()`) on the profile page. Needs an endpoint and UI (Bright).
- [ ] Known gap: if someone rejoins before their previous commit lands, that session's increment is lost from `user_taste` (raw swipes are kept; a formula bump rebuilds it).

### 5. Collaborative filtering — done 2026-11-19
Described in `recommendation-engine.md` under "Collaborative filtering".
- [x] `SimilarityJob`: on server start and every 6 hours, builds the item-item table (top 20 neighbours) from all `swipes`, read in pages of 1,000.
- [x] `cf` feature in `RestaurantScorer` (weight 0.20, in [−1, 1]), for members with 30+ swipes; null otherwise.
- [ ] Not validated offline (the simulation has no restaurant-level tastes). Revisit the weight once there are real users with 30+ swipes.

### 6. History rules in candidate generation — done 2026-11-19
- [x] Soft rules in `CandidateGenerator.softFilters`: any member matched here in the last 14 days (cost 3); a member rejected it in 2+ separate sessions and hasn't liked it since (cost 4).
- [x] `session_outcomes.account_ids`, written on each match decision. **Needs `~Scripts/migrations/002_outcome_accounts.sql` run before deploying**, or outcome inserts fail.

### 7. Smaller items
- [x] **Exploration slot** (`Exploration.kt`): cards 8, 16, 24, … are the best-scoring later card with a cuisine the deck hasn't shown yet, re-applied after each in-session re-rank, and logged with `explore = true`. No measurable cost in the simulation.
- [x] ~~**Late joiners:** rescore the deck when someone joins after the start.~~ Replaced (Dec 2026): sessions are closed to new accounts once started, because a newcomer holds up every card the group already agreed on. A member who drops out can rejoin with their swipes (see `recommendation-engine.md`). `RecommendationEngine.rescore` is no longer called.
- [x] **Catalog caching:** `CachedRestaurantRepository` keeps `loadRestaurants()` for 10 minutes; inserting locations clears it.
- [x] **Out-of-date comment** on `DeckRequest.maxPriceLevel`.
- [x] `RecommendationEngine.VERSION` bumped to 2 (taste, CF, history rules, exploration), so swipes logged before and after can be told apart.
- [ ] **Stretch:** fit `RestaurantScorer` weights with a logistic regression from the logged breakdowns to `liked`.
- [x] **Open-now filtering** (2026-11-20): `OpeningHours` parses Google's strings; a soft filter leaves out closed places (cost 10) and places closing within 30 minutes (cost 4); cards show an hours note.
- [ ] **Later:** Bayesian ratings (needs `userRatingCount` in `collect_data.py`).
- [x] **Housekeeping:** CLAUDE.md rewritten for the current modules and commands; `.DS_Store` and Office lock files (`~$*`) gitignored.
- [ ] **Stretch, needs data:** fitting the weights needs hundreds of logged swipes (there are ~64).

## Open questions (answered 2026-11-19; see "Taste" in recommendation-engine.md)

1. **Update rule:** write `v_new = f(v_old, swipe(categories, liked), Δt)`. Dislikes as negative weights or a separate "avoid" vector? Keep cosine meaningful either way.
2. **Cold start:** how do profile picks and the learned vector blend as `swipe_count` grows (not a fixed 50/50)?
3. **People who like everything:** someone who likes 38 of 40 cards tells us little. How should the vector update and the CF weighting account for that?
4. **CF similarity:** which measure (for example, cosine over co-likes with users weighted by how selective they are), and how many swipes before it's switched on?
