# SwipeBites Recommendation Engine

## Overview

The engine builds one shared, ranked deck per swiping session and keeps re-ranking it while the group swipes. It is **content-based**: it combines restaurant metadata (rating, distance, price, cuisine, dietary flags) with each member's profile picks and the session's swipes so far. Collaborative filtering across sessions is future work (see the end of this doc).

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

Hard constraints are **never relaxed**:
- Dietary restrictions: the restaurant must have **all** the required flags.
- Price ceiling.

Soft constraints are relaxed step by step while fewer than 20 restaurants survive, so strict filters don't end the session with an empty deck:

1. As set
2. Distance × 1.5
3. Distance × 2.5
4. Distance × 2.5 and no rating floor
5. No distance or rating limit

Each relaxation is logged.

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

## Next steps

- **Persist swipes** to a `swipes` table (`account_id, restaurant_id, session_id, liked, created_at`). The server currently keys users by a per-connection ID, so this needs verified account IDs first.
- **Learn user taste vectors** from swipe history (exponential decay, with matches counted double) instead of relying only on profile picks.
- **Item-item collaborative filtering** on co-liked restaurants, once there are a few hundred stored swipes.
- **Bayesian-average ratings:** this needs `userRatingCount` from Google Places, which `collect_data.py` doesn't fetch yet.
- **Open-now filtering:** `hours_of_operation` is stored as Google's display strings and needs parsing.
- **Align profile preference options** with `CuisineCategory`. The profile screen currently offers only 6 picks, and "Tacos" maps to just 2 restaurants.
