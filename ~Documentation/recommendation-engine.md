# SwipeBites Recommendation Engine

## Overview

The recommendation engine generates a ranked deck of restaurant cards for each swiping session. It uses a **content-based filtering** approach: restaurants are scored against the group's location and constraints, with no dependency on historical user data (collaborative filtering is planned for Sprint 3).

The pipeline has two stages: **hard filtering** (binary pass/fail) followed by **soft scoring** (weighted multi-factor ranking).

## Architecture

```
┌─────────────────────────────────────────────────────────┐
│                    DATA SOURCES                         │
│                                                         │
│  Supabase `locations` table        Client WebSocket     │
│  ┌─────────────────────┐           ┌───────────────┐    │
│  │ name, rating,       │           │ user lat/lng  │    │
│  │ price_level,        │           │ dietary set   │    │
│  │ lat, lng,           │           │ max price     │    │
│  │ cuisine_tags,       │           └───────┬───────┘    │
│  │ dietary_flags       │                   │            │
│  └─────────┬───────────┘                   │            │
│            │                               │            │
└────────────┼───────────────────────────────┼────────────┘
             │                               │
             ▼                               ▼
┌─────────────────────────────────────────────────────────┐
│              STAGE 1: HARD FILTERS                      │
│                                                         │
│  ┌─────────────────────────────────────────────────┐    │
│  │ Dietary Restriction Filter                      │    │
│  │ Restaurant must have ALL flags in the group's   │    │
│  │ restriction set. Conjunctive (AND) logic.       │    │
│  │                                                 │    │
│  │ e.g. group = {halal, vegetarian}                │    │
│  │      restaurant flags = {halal, vegetarian, gf} │    │
│  │      → PASS (superset)                          │    │
│  └─────────────────────────────────────────────────┘    │
│                         │                               │
│                         ▼                               │
│  ┌─────────────────────────────────────────────────┐    │
│  │ Price Ceiling Filter                            │    │
│  │ If maxPriceLevel is set, restaurant's price     │    │
│  │ rank must be ≤ the ceiling.                     │    │
│  │                                                 │    │
│  │ Rank mapping:                                   │    │
│  │   Free=0  $=1  $$=2  $$$=3  $$$$=4             │    │
│  │                                                 │    │
│  │ e.g. max = "$$" (rank 2)                        │    │
│  │      restaurant = "$$$" (rank 3) → REJECTED     │    │
│  └─────────────────────────────────────────────────┘    │
│                         │                               │
│              survivors pass to Stage 2                   │
└─────────────────────────┬───────────────────────────────┘
                          │
                          ▼
┌─────────────────────────────────────────────────────────┐
│            STAGE 2: SOFT SCORING                        │
│                                                         │
│  For each restaurant, compute three normalized          │
│  feature scores in [0, 1] using min-max normalization   │
│  across the surviving set:                              │
│                                                         │
│  ┌──────────────────────────────────────────┐           │
│  │         Haversine Distance               │           │
│  │                                          │           │
│  │  d = 2R · arcsin(√(sin²(Δlat/2) +       │           │
│  │      cos(lat₁)·cos(lat₂)·sin²(Δlng/2))) │           │
│  │                                          │           │
│  │  Computed from user lat/lng to each      │           │
│  │  restaurant's lat/lng. R = 6371 km.      │           │
│  └──────────────────────────────────────────┘           │
│                                                         │
│  ┌──────────────────────────────────────────┐           │
│  │       Min-Max Normalization              │           │
│  │                                          │           │
│  │  norm(x) = (x - min) / (max - min)      │           │
│  │  If max = min → 0.5 (no discrimination) │           │
│  └──────────────────────────────────────────┘           │
│                                                         │
│  ┌──────────────────────────────────────────┐           │
│  │       Weighted Composite Score           │           │
│  │                                          │           │
│  │  score = 0.50 · norm(rating)             │           │
│  │        + 0.30 · (1 - norm(distance))     │           │
│  │        + 0.20 · (1 - norm(priceRank))    │           │
│  │                                          │           │
│  │  Distance and price are inverted so      │           │
│  │  closer + cheaper = higher score.        │           │
│  └──────────────────────────────────────────┘           │
│                                                         │
│              Sort descending by score                    │
└─────────────────────────┬───────────────────────────────┘
                          │
                          ▼
┌─────────────────────────────────────────────────────────┐
│                 OUTPUT: RANKED DECK                      │
│                                                         │
│  Ordered list of Restaurant objects sent to client       │
│  via WebSocket as:                                       │
│  DECK|id,name,price,rating,distKm,tag1+tag2;...         │
└─────────────────────────────────────────────────────────┘
```

## Scoring Weights

| Factor   | Weight | Direction | Rationale |
|----------|--------|-----------|-----------|
| Rating   | 0.50   | Higher is better | Quality is the primary signal users care about |
| Distance | 0.30   | Lower is better  | Proximity matters but shouldn't override a much better restaurant slightly further away |
| Price    | 0.20   | Lower is better  | Affordability is a tiebreaker; hard filter handles strict budget limits |

Weights are configurable constants in `RecommendationEngine.companion`. They must sum to 1.0.

## Normalization

All three dimensions use **min-max normalization** computed over the surviving set (post hard-filter), not the full catalog. This means:

- Scores are always relative to what's available after filtering
- If all survivors share the same value for a dimension (e.g. all rated 4.5), that dimension normalizes to 0.5 and contributes equally — it doesn't distort the ranking
- The scoring adapts to different geographic regions and datasets without manual tuning

## Key Design Decisions

**Why Haversine over Euclidean?** Lat/lng are spherical coordinates. Euclidean distance on raw lat/lng values distorts at higher latitudes (1 degree of longitude is ~55 km at Waterloo vs ~111 km at the equator). Haversine gives accurate great-circle distance.

**Why min-max over z-score normalization?** The output is bounded [0, 1] which makes weight interpretation straightforward. Z-score normalization can produce unbounded values that make weight tuning less intuitive, and we don't have the large sample sizes where z-score's distributional properties matter.

**Why conjunctive (AND) dietary filtering?** If a user is both halal and gluten-free, a restaurant must satisfy both — partial matches are not safe. This is a hard constraint, not a preference.

**Why price as both hard and soft filter?** The hard filter (`maxPriceLevel`) enforces a budget ceiling the group sets explicitly. The soft scoring further prefers cheaper options among survivors, so a $$ restaurant edges out a $$$ one even when both are within budget.

## Data Contract with Database

The engine consumes `Restaurant` objects mapped from the Supabase `locations` table:

| Engine field     | DB column          | Type          |
|------------------|--------------------|---------------|
| `id`             | `id`               | UUID string   |
| `name`           | `name`             | String        |
| `rating`         | `rating`           | Float         |
| `priceLevel`     | `price_level`      | String        |
| `latitude`       | `latitude`         | Double        |
| `longitude`      | `longitude`        | Double        |
| `cuisineTags`    | `cuisine_tags`     | String array  |
| `dietaryFlags`   | `dietary_flags`    | String array  |

## Planned Enhancements (Sprint 3+)

- **Collaborative filtering**: use swipe history across sessions to compute user similarity and boost restaurants liked by similar users
- **Cuisine preference weighting**: within a session, track which cuisine tags the user swipes right on and boost matching restaurants later in the deck
- **Open-now filtering**: use `hours_of_operation` from the DB to hard-filter closed restaurants
- **Session-level preference aggregation**: combine dietary restrictions and price preferences from all users in a group session
