# Server refactor: tasks

*Reconstructed in December 2026 from commits and session notes.*

- [x] **Step 0:** run the Server tests and record the baseline (37 passing).
- [x] **Step 1** (`f3a858a`, 2026-11-05): `RestaurantRepository` interface and fake; `module()` takes the repository and session manager; integration tests use the real handler. This exposed and fixed the server not sending an error for a blank username.
- [x] **Steps 2 and 3** (`36768e2`, 2026-11-05): `SessionSocket` for each connection's handlers; shared broadcast and deck helpers.
- [x] **Merge** to main (`8f010a6`, 2026-11-06).
- [ ] **Step 4 (partly done):** `Session` has admin handover and private setters for its deck and decisions, but it never got a single phase enum, and there was no separate commit for this step.
- [x] **Step 5** (`7192042`, 2026-11-19): `AccountVerifier` checks each Supabase access token on join and on `POST /session`. A rejected token makes the client refresh and retry once. There are no guests. This replaced an interim fix (`d33dbb3`) that trusted an account ID sent by the client.
- [x] **Follow-up** (2026-12-10, branch `savit/rejoin-race`): close the older connection only after the newer one has taken over its member, which fixed a race found by `ServerIntegrationTest`.
