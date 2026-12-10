# Recommendation engine: plan

*Phase 1 was reconstructed in December 2026 from commit `ee3202d` and the design document. Phase 2's plan was written at the time and is linked below.*

## Phase 1: a four-stage pipeline (2026-11-13)

Replace the single sort in `RecommendationEngine` with four stages in `Server/src/domain/`:

1. **Candidate generation** (`CandidateGenerator`): apply the hard filters (dietary, price). If the soft filters (distance, rating) leave too few restaurants, relax them along a ladder of steps, cheapest first, and record which ones were relaxed.
2. **Scoring** (`RestaurantScorer`): score each candidate for each member on rating, distance (with decay), price, cuisine taste from profile preferences, and dietary fit. Combine as the group mean minus 0.5 × the standard deviation, so disagreement costs points. Keep the breakdown and a short reason with each pick.
3. **Diversity re-rank** (`DiversityReranker`): maximal marginal relevance over a sliding window, so cuisines don't repeat back to back.
4. **In-session adaptation** (`SessionAdaptation`): after each swipe, reorder the rest of the deck and send it to the clients as a new `Message.DeckReordered`.

Supporting pieces:
- `CuisineTaxonomy` maps restaurant tags and profile picks onto shared categories.
- `GeoMath` holds the haversine distance and price-rank helpers, which were copied in three places.
- The `Join` message carries the member's profile preferences, and each `DeckRestaurant` carries its reason.
- Client: apply `DeckReordered` without moving the card on top, and show the reason on each card.

**Verification:** a test class for each stage, an integration test for reasons and reordering, and an offline simulation (kept outside the repository) whose results go in the design document.

## Phase 2: learning from stored swipes (2026-11-19)

Written at the time: [`~Documentation/recommendation-engine.md`](../../recommendation-engine.md), section "Roadmap: learning from stored swipes". It covers what to record, the changes to each stage, the batch job for collaborative filtering, the target architecture, the open design questions and who owns each item.
