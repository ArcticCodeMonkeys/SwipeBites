# Recommendation engine: requirements

*Reconstructed in December 2026 from commits `ee3202d` and `c07704c`, the design document, and session notes. Phase 2's requirements were recorded at the time, in the roadmap section of `~Documentation/recommendation-engine.md`.*

## Phase 1: rebuild before the 1.0.3 demo (2026-11-13)

**Context:** the engine from 0.2 filtered on dietary restrictions and price, then sorted by a fixed score of rating, distance and price. Strict filters often left an empty deck, the same cuisine came up many times in a row, and nothing changed while the group swiped. The demo was the same day, so Claude Code was asked to write the rebuild.

**Requirements:**
1. Hard constraints are never broken: each member's dietary restrictions and the group's maximum price.
2. Strict soft filters (distance, minimum rating) must not end in an empty deck. Relax them step by step and say so.
3. Score each restaurant **per member**, then combine the scores for the group. A place one person dislikes should rank below a place everyone finds acceptable.
4. Use each member's profile cuisine preferences. Profile tags and the ~120 restaurant tags must map onto one shared set of categories.
5. Don't show the same cuisine several times in a row.
6. Adapt while the group swipes: places some members liked rise, rejected places sink, and liked cuisines get a boost. Send the new order to the clients.
7. Each card says why it was picked (for example, "Because 2 of 3 of you like Cafe").
8. The engine stays pure, so it can be tested without a server: everything it needs arrives in one request object.
9. Every stage has tests, and the design document is updated.

## Phase 2: learning from stored swipes (2026-11-19 to 2026-11-20)

The full requirements were agreed and written down at the time, in `~Documentation/recommendation-engine.md` under "Roadmap: learning from stored swipes". In short:

1. Store every swipe and match decision as raw rows (the source of truth). Keep per-user taste vectors as a derived cache that can be rebuilt.
2. Key history on a **verified** account ID, not one the client sends.
3. Learn each member's cuisine taste from their swipes, blended with profile picks for new users.
4. Add item-item collaborative filtering as a scoring feature.
5. Leave out places the group matched on recently, or that someone keeps rejecting.
6. Reserve an exploration slot so the engine doesn't only learn about what it already ranks highly.
7. Leave out restaurants that are closed or about to close.

**Division of work:** Savit owned the design decisions (the update rule, cold start, users who like everything, the similarity measure). Claude Code could write the mechanical parts (tables, inserts, plumbing). When Savit chose not to write the taste maths, Claude Code wrote it and tuned its constants with an offline simulation.
