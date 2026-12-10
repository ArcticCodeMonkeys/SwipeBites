# Server refactor: requirements

*Reconstructed in December 2026 from commits `f3a858a`, `36768e2` and `7192042`, and session notes.*

**Context (2026-11-05):** signing in to two copies of the app with one account created two users in the same session, because the server identified people by a random ID for each connection. Fixing that properly needed the server code to be easier to change and to test first.

**Requirements:**
1. Fix duplicate sign-ins at the root: identify users by a **verified** account, not by the connection or an ID the client sends.
2. Refactor before fixing, so the fix is small. Keep every existing test passing after every step.
3. Integration tests must run the real WebSocket handler, not a hand-copied version of it.
4. Savit writes the code to learn the server. Claude Code explains each step and reviews the diffs, but doesn't write the refactor.
5. Decide a policy for the same account joining twice (the newer connection replaces the older one).
