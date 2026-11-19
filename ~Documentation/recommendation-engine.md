# SwipeBites Recommendation Engine

## Overview

The engine builds one shared, ranked deck per swiping session and keeps re-ranking it while the group swipes. It is **content-based**: it combines restaurant metadata (rating, distance, price, cuisine, dietary flags) with each member's profile picks and the session's swipes so far. Learning from stored swipes, including collaborative filtering, is planned; see [Roadmap: learning from stored swipes](#roadmap-learning-from-stored-swipes).

```
locations table ─┐
lobby filters ───┼─► 1. Candidate generation ─► 2. Scoring ─► 3. Diversity ─► deck
member profiles ─┘     (hard + relaxed soft)     (per member     re-rank
                                                  → group)
                                                                    ▲
                    swipes during the session ──► 4. Adaptation ────┘ (after every swipe)
```

Code lives in `Server/src/domain/`:

| Stage | Class | File |
|---|---|---|
| Orchestration | `RecommendationEngine` | `RecommendationEngine.kt` |
| 1. Candidates | `CandidateGenerator` | `CandidateGenerator.kt` |
| 2. Scoring | `RestaurantScorer` | `RestaurantScorer.kt` |
| 3. Diversity | `DiversityReranker` | `DiversityReranker.kt` |
| 4. Adaptation | `SessionAdaptation` | `SessionAdaptation.kt` |
| Cuisine mapping | `CuisineCategory`, `CuisineTaxonomy` | `CuisineTaxonomy.kt` |
| Inputs/outputs | `DeckRequest`, `MemberProfile`, `ScoredRestaurant` | `Recommendation.kt` |

## Inputs

- **Catalog:** the Supabase `locations` table (via `RestaurantRepository`).
- **Lobby filters:** each member's `FilterCriteria`, merged by `combineFilters`: the strictest distance, rating and price, and the union of dietary restrictions.
- **Origin:** the average of the members' locations (UW campus if none are shared).
- **Member profiles:** the client sends the profile's `preferences` list in `Message.Join`. `MemberProfile.fromPreferences` maps them to cuisine categories ("Sushi" → Japanese) and dietary needs ("Gluten Free" → `gluten-free`).

## Stage 1: candidate generation

Distance, minimum rating and the price ceiling are **soft filters**. Each has relaxation levels with a cost: how far that level strays from what the group asked for.

| Filter | Levels (cost) |
|---|---|
| Distance | as set (0), ×1.5 (1), ×2.5 (3), no limit (6) |
| Minimum rating | as set (0), −0.5★ (1), −1★ (3), no floor (6) |
| Price ceiling | as set (0), one tier higher (8) |

If fewer than 20 restaurants pass, the generator tries **every combination** of levels (at most 4 × 4 × 2 = 32) and picks the cheapest one that reaches 20. Ties go to the combination with more restaurants. If no combination reaches 20, it uses the one with the most restaurants.

Trying every combination never loosens more than necessary. Example: if lowering the rating floor by 0.5★ (cost 1) is enough, distance isn't touched. If two small changes together are enough (cost 1 + 1), neither filter is dropped entirely. Relaxing one filter at a time can't guarantee that.

**Dietary restrictions are relaxed only as a last resort**: when fewer than 5 restaurants meet them even with every soft filter at its loosest. When that happens:
1. Every compliant restaurant is kept, regardless of distance or rating.
2. The deck is topped up with the restaurants missing the fewest required flags.
3. Each top-up restaurant is marked with the flags it's missing. In stage 2 it loses 1.0 from its score, so it always ranks below every compliant restaurant, and its card shows "⚠ Not marked vegan" (or whichever flag) instead of a reason.

On the KW catalog, vegan alone (18 restaurants) never triggers this. Halal + vegan + gluten-free (0 restaurants) does.

Each relaxation is logged, e.g. "widened distance to 1.5 km, lowered rating floor to 4.0★".

## Stage 2: scoring

Each member gets a score in [0, 1] for each candidate. It is a weighted average of these features:

| Feature | Weight | Definition |
|---|---|---|
| quality | 0.35 | Rating scaled so 2.5★ → 0 and 5★ → 1. A missing rating uses the candidate average. |
| distance | 0.20 | `exp(-km / 3)` |
| price | 0.05 | `1 − (rank − 1) / 3`; cheaper is slightly better. Most of the catalog is `$`/`$$`. |
| taste | 0.30 | Cosine similarity between the member's cuisine picks and the restaurant's cuisine categories |
| dietary | 0.10 | Fraction of the member's profile dietary needs the restaurant meets |

`taste` and `dietary` only count for members who filled them in. Otherwise those weights are dropped and the rest are renormalized, so a user with no preferences gets quality, distance and price.

**Group score** = `mean(member scores) − 0.5 × stddev(member scores)`. A place everyone likes beats one that only some members love.

Each `ScoredRestaurant` keeps a `breakdown` (the group-average feature values) and a `reason`, e.g. "Because 2 of 3 of you like Cafe", "Fits your dietary needs", "Highly rated" or "Close by". The reason is sent to clients in `DeckRestaurant.reason` and shown on the card. When a session starts, the server logs the top 10 with their breakdowns.

**Why exponential distance and absolute rating scaling instead of min-max?** Min-max normalization depends on the candidate set. One far-away restaurant squashes everyone else's distance score, and scores shift whenever filters change. The fixed curves keep a restaurant's score stable.

**Why profile dietary needs are soft:** only 18 restaurants are flagged vegan and 25 gluten-free. Making profile dietary needs hard filters would often empty the deck, so the lobby's dietary chips stay the hard filter.

## Stage 3: diversity re-rank

The deck is reordered with greedy maximal marginal relevance (MMR) over a sliding window. Each next card maximizes:

```
0.85 × score − 0.15 × max Jaccard(cuisines, last 2 cards)
```

This keeps the deck from opening with five cafés. Only the first 60 cards are diversified; the rest follow in score order.

## Stage 4: in-session adaptation

After every swipe that isn't a match, the server re-ranks the deck. It always starts from the stage-2 scores, so repeated re-ranks don't compound:

- **Partial matches rise:** `+0.4 × share of members who liked it`. Everyone else has to see a restaurant for it to become a match.
- **Rejected restaurants sink** to the bottom. A match needs everyone to like it, so once anyone has rejected a restaurant it can't match.
- **Cuisine affinity:** `+0.25 × net like rate of the restaurant's cuisines` across the group's swipes so far, so cuisines the group keeps rejecting fall away.

The server sends each member a `Message.DeckReordered` with the IDs of their remaining cards. The client (`SwipeViewModel.reorderDeck`) reorders the cards it already has and keeps the top card in place, so nothing jumps mid-swipe.

## Offline evaluation

There is a simulation against the 441-restaurant KW catalog:
- Groups of 2–4. Each user secretly likes 2 of the common cuisine categories.
- Like probability is 0.75 for a matching cuisine and 0.12 otherwise, nudged up for 4.5★+ and down for places more than 6 km away.
- Profiles are realistic: 30% of users have none, and the rest list only one of their two cuisines.
- 150 groups per seed, averaged over 3 seeds. Every strategy faces identical users.
- Swipes are capped at 60 per user.

| Strategy | Match rate | Median swipes/user to match | Matched within 10 swipes |
|---|---|---|---|
| Previous engine (rating/distance/price only) | 80% | 6.7 | 49% |
| New, no profiles, static deck | 81% | 9.7 | 44% |
| **New, no profiles + in-session adaptation** | **94%** | **5.8** | **63%** |
| New, with profiles, static deck | 88% | 6.0 | 54% |
| **New, with profiles + in-session adaptation** (what ships) | **96%** | **4.6** | **68%** |

In-session adaptation is the biggest win, and it applies whether or not members have filled in their profiles. Without adaptation, the no-profile deck is slightly slower than the old engine: diversity re-ranking trades a little early speed for cuisine coverage. These are synthetic users, so treat the numbers as directional.

## Data contract with the database

The engine consumes `Restaurant` objects mapped from the Supabase `locations` table:

| Engine field | DB column | Type |
|---|---|---|
| `id` | `id` | UUID string |
| `name` | `name` | String |
| `rating` | `rating` | Float |
| `priceLevel` | `price_level` | String |
| `latitude` / `longitude` | `latitude` / `longitude` | Double |
| `cuisineTags` | `cuisine_tags` | String array (mapped to categories by `CuisineTaxonomy`) |
| `dietaryFlags` | `dietary_flags` | String array |

## Roadmap: learning from stored swipes

*Planned design, agreed November 2026. Nothing in this section is built yet.*

The four stages stay. What changes is around them: what we record, how restaurants and users are identified, and a periodic batch job that turns the records into features.

### Principle: raw log as the source of truth, vectors as a cache

We store **every swipe** as its own row, and derive per-user taste vectors from them. The vectors are fast to read when a session starts. The raw log is what lets us change the formula, fix bugs, evaluate offline, and compute collaborative filtering. A fixed-size vector on its own can't do any of those, because restaurant identity is lost and past swipes can't be replayed.

**Storage check (Supabase free tier, 500 MB):** a swipe row plus its index takes about 120–150 bytes, so the free tier holds roughly 3–4 million swipes. A class-sized user base (30 users, 2 sessions a week, 40 swipes each) produces about 125k swipes, or around 18 MB, a year. We'd only approach the limit with about 1,000 active users. If we get there, keep only the last ~6 months or the last 500 swipes per user. Vectors can still be rebuilt from what remains.

### 1. Prerequisites: stable identity

- **Restaurants:** `locations.id` is a UUID generated on insert, and `seed_supabase.py` checks for duplicates by `name + address`. A reseed would point every stored swipe at a restaurant that no longer exists, and a change in address formatting would create a duplicate row. Fix: add Google's `place_id` as a `UNIQUE` column, upsert on it (which also refreshes ratings), and key all history on it.
- **Users:** the pipeline keys members by a per-connection `userId`, and `accountId` comes from the client unverified. History must key on a **verified** account ID (the server checks the Supabase token). `MemberProfile` gains an optional `accountId`. Guests without an account still get profile-only scoring.

### 2. What we record

| Table | Columns | Why |
|---|---|---|
| `swipes` | `account_id, place_id, session_id, liked, deck_position, served_score, engine_version, explore, created_at` | Position and the score at the time it was shown let us correct for top cards getting more likes, and fit weights later. `explore` marks cards from the exploration slot. |
| `session_outcomes` | `session_id, matched_place_id, accepted, member_count, swipes_to_match, ended_at` | Accepting or rejecting a match is the strongest signal we get. This is also our real-world success metric. |
| `user_taste` | `account_id, vector, swipe_count, formula_version, updated_at` | The derived cache. Bumping `formula_version` rebuilds every vector from `swipes`. |

**When to write:**
- **Swipes are inserted as they happen**, in the background so the swipe doesn't wait. Each one is a new row, so there's no overwrite race. Waiting until session end would lose data: `Session.removeUser` drops a leaving member's swipes, and the session is destroyed when the last member disconnects.
- **`user_taste` is updated when a member leaves or the session ends.** The vector loaded at join is the "served" vector and stays frozen for that session's deck. In-session learning is handled by stage 4, and its result is committed once at the end.
- The client-side `updateProfileSwipes` (a liked-names array on `profiles`) is replaced by the server-side insert.

### 3. Changes per stage

**Stage 1, candidate generation.** It stays an eligibility gate. With ~441 restaurants we score every eligible one, so collaborative filtering comes in as a scoring feature, not a second candidate source. Splitting retrieval into several sources only pays off at tens of thousands of restaurants. New soft rules that come from history, each with a relaxation cost:
- A restaurant the group matched on recently sinks or is excluded for a while.
- A restaurant a member rejected in several separate sessions sinks.

**Stage 2, scoring.**
- `taste` becomes a weighted cosine between the member's learned vector (over the 18 `CuisineCategory` dimensions) and the restaurant's categories, blended with profile picks for members with little history.
- New feature `cf`: the average item-item similarity between the restaurant and the member's recent likes. It's null without history, and dropped and renormalized like `taste` is today.
- The feature weights (currently hand-picked) can be **fitted** with a logistic regression from the logged breakdowns to `liked`, once there's enough data.
- The group combination (`mean − 0.5σ`) is unchanged.

**Stage 3, diversity re-rank.** Unchanged, apart from an **exploration slot**: about 1 card in 8 is picked for coverage rather than score, and tagged `explore`. Otherwise the engine only ever learns about what it already ranks highly.

**Stage 4, in-session adaptation.** Instead of building a cuisine affinity from zero each session, it applies **the same update rule as the stored vector, with a faster learning rate**. That's one formula at two timescales: fast while swiping, and slow when committed to `user_taste`.

### 4. Batch job

It runs on the server at startup and then every few hours on a timer. It's small enough not to need a separate service, since 441² is about 195k pairs. It builds:
- An **item-item similarity table**: the top ~20 neighbours per restaurant, from how many people liked both, with users who like everything weighted down.
- Popularity, and rating averages adjusted for review count (needs `userRatingCount`).

### Target architecture

```
                 ┌─ batch job (startup + every N h) ─────────────┐
 swipes ─────────┤  item-item CF table, popularity, rating priors│
 session_outcomes└───────────────────────────────────────────────┘
      ▲                                  │
      │ insert per swipe                 ▼
 SessionSocket ── onStart ─► load catalog (cached) + members' user_taste + recent swipes
      │                         │
      │             1. Eligibility (filters + "already been" / repeated rejections)
      │                         ▼
      │             2. Scorer: quality, distance, price, taste(vector), cf, dietary
      │                        → group combine (mean − λσ)
      │                         ▼
      │             3. DiversityReranker + exploration slot → deck
      ▼
 onSwipe ─► 4. in-session vector (fast rule) → SessionAdaptation reorder
 onLeave/onEnd ─► commit slow rule → user_taste
```

### Open design questions

- **Update rule:** how `v` changes for a like or a dislike, and how time since the last update decays it. Dislikes as negative weights, or a separate "avoid" vector? Cosine similarity has to stay meaningful either way.
- **Cold start:** how to blend profile picks with the learned vector, moving weight toward learned as `swipe_count` grows.
- **People who like everything:** a user who likes 38 of 40 cards gives little information. How should both the vector update and the collaborative filtering weight them?
- **CF similarity measure:** for example, cosine over co-likes with users weighted by how selective they are.

### Plan

| # | Item | Owner |
|---|---|---|
| 1 | `place_id` column and upsert in the seed scripts | Josh |
| 2 | Verified `accountId` on joins and on `MemberProfile` | Savit |
| 3 | `swipes`, `session_outcomes`, `user_taste` tables and the background swipe insert | Savit (with Josh on the schema) |
| 4 | Taste update rule, used in-session and at commit | Savit |
| 5 | CF feature and batch job | Savit |
| 6 | Fit scoring weights from logs | Savit (stretch) |
| 7 | Exploration slot, scoring members who join after the start, catalog caching | Savit |

### Other improvements

- **Bayesian-average ratings:** needs `userRatingCount` from Google Places, which `collect_data.py` doesn't fetch yet.
- **Open-now filtering:** `hours_of_operation` is stored as Google's display strings and needs parsing.
- **Members who join late** aren't in the stage-2 scores (the deck is built once in `onStart`), though stage 4 does count their swipes.
- **The catalog is reloaded** from `locations` every time a session starts; cache it in memory.
