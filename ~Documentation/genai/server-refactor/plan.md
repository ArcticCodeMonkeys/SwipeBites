# Server refactor: plan

*Reconstructed in December 2026 from session notes. The steps and their order are as agreed on 2026-11-05.*

| Step | Change | Why |
|---|---|---|
| 0 | Baseline: all 37 Server tests pass | A known-good starting point |
| 1 | Pass the dependencies into `Application.module()`: a `RestaurantRepository` interface with a fake for tests. Delete the hand-copied handler in `ServerIntegrationTest`. | Tests can run the real handler without Supabase. Expect the blank-username test to fail, which shows a real bug. |
| 2 | Move the WebSocket message handlers into `ws/SessionSocket.kt` | One place for each connection's message handling |
| 3 | One broadcast helper and one deck-sending helper | Removes repeated send loops |
| 4 | `Session` owns its state: one participant map, a phase enum, private setters, admin handover | Shared state changes in one place, under one lock |
| 5 | Authentication: the server verifies the client's Supabase token, keys participants by account ID, and applies the duplicate-login policy | The actual fix, now small |

Each step is one commit, and the tests pass before moving on.
