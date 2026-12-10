# Recommendation engine: tasks

*Phase 1's list was reconstructed in December 2026 from commits `ee3202d`, `c07704c` and `6c5de15`. Phase 2's list was written at the time and is linked below.*

## Phase 1: rebuild (2026-11-13)

**Server** (`ee3202d`)
- [x] `CandidateGenerator`: dietary and price hard filters; relaxation ladder for distance and rating.
- [x] `RestaurantScorer`: per-member features, group mean − 0.5σ, breakdown and reason per pick.
- [x] `DiversityReranker`: sliding-window maximal marginal relevance over cuisines.
- [x] `SessionAdaptation`: reorder after each swipe; `Message.DeckReordered`.
- [x] `CuisineTaxonomy`: map ~120 location tags and the profile picks onto shared categories.
- [x] `GeoMath`: one copy of the haversine and price-rank helpers.
- [x] Add preferences to `Message.Join` and a reason to `DeckRestaurant`.
- [x] `RecommendationPipelineTest` (one group of tests per stage) and new integration tests.
- [x] Rewrite `~Documentation/recommendation-engine.md` with the simulation results.

**Client** (`c07704c`)
- [x] `NetworkClient` and `App` send the profile's preferences on join.
- [x] `SwipeViewModel.reorderDeck` applies `DeckReordered` and keeps the top card where it is.
- [x] Cards show the engine's reason.

**Follow-up** (`6c5de15`, `13f21af`, `392807d`)
- [x] Send dietary restrictions on join, and map the new profile tag options onto cuisine categories.
- [x] Choose the cheapest combination of relaxations; make price a soft filter; relax dietary restrictions only as a last resort.
- [x] Centre decks on the University of Waterloo when members are outside Kitchener-Waterloo.

## Phase 2: learning from stored swipes (2026-11-19 to 2026-11-20)

Written at the time and checked off as work landed: [`~Documentation/rec-engine-next-steps.md`](../../rec-engine-next-steps.md). Steps 2 to 7 were done in commits `8f20cce`, `7192042`, `fe456a4`, `8f0beb9`, `c2a654b`, `371194a` and `ada4db4`.
