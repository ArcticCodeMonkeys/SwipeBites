# Team Reflections

> **Project:** SwipeBites (CS 346 — Fall 2026) | **Team:** Bright Wang, Carter Reid, Joshua Wu, Savit Agarwal

---

## 1. Proposed vs. Final Features

### Vision vs. Final Product
Our original vision was a collaborative app that eliminates group-chat indecision: friends join a shared lobby, filter automatically by combined dietary restrictions, swipe right ("Eat") or left ("Skip"), and hit an instant "Match Found!" screen once everyone agrees. Our final **v1.0.5** release delivers that core loop—and goes further than planned on both the recommendation engine (multi-stage real-time adaptation, learned tastes, collaborative filtering, open-now filtering) and restaurant data (pulling our **Menu Integration** stretch goal into the core product via Apify scraping so users can tap a card to see dishes and prices).

| Feature Area | Final Status | Summary |
|---|---|---|
| **Group Swiping & Live Match** | **Completed & Expanded** | Shareable lobby codes, friend invites, synced WebSocket decks, instant Match Found (accept/reject + Google Maps directions), rejoin preserving swipes, and deck-exhausted fallback (*Relax Filters* / *Our Best Pick*). |
| **Recommendation Engine & Filters** | **Completed & Exceeded** | Strict union of lobby dietary filters, costed soft-filter relaxation, group-fair scoring (`mean − 0.5σ`), learned taste vectors, item-item CF, MMR diversity + exploration slot, one location per chain, and live re-ranking after every swipe. |
| **KW Database & Menus** | **Completed & Expanded** | ~441 KW restaurants (Google Places API) with hours, tags, multi-photo fallback, plus scraped menus, prices and featured menu photos. |
| **Profiles, Friends & Would Eat** | **Completed (Core)** | Google or email/password sign-in (server-verified JWTs) with password change, avatars, dietary/cuisine tags, two-way friend requests, username search, session invites with in-app notifications, friend profiles showing each other's Would Eat lists, and a searchable `would_eat` list synced with right-swipes. |
| **Mobile Targets (Android / iOS)** | **Dropped** | Shared `Client` module stays KMP-compatible, but we shipped Compose Desktop (macOS `.dmg` + JVM) with no mobile runners. |
| **Apple / Facebook OAuth & GPS** | **Changed** | Replaced Apple/Facebook with Google OAuth plus email/password sign-in; replaced Android GPS with IP geolocation (`ip-api.com`, defaulting to UW outside KW). |
| **Discover Mode & Post-Meal Ratings** | **Dropped / Replaced** | Dropped public feeds and standalone meal suggestions; replaced manual post-meal ratings with implicit learning from logged swipes and match decisions. |
| **Cron Refresh & Other Stretch Goals** | **Dropped** | Data updates run manually via `~Scripts/`; Meetups, Offline Mode, and Global Geolocation were not started. |

### How We Chose What to Drop
We prioritized **Scenario 1 (Group Dinner)** over **Scenario 2 (Discover Mode)** from our proposal. We cut features that:
- **Added heavy platform overhead** (iOS/Xcode packaging, Apple/Facebook OAuth approvals, Android GPS) without improving the core demo experience.
- **Suffered from cold-start friction** (a public Discover feed and manual post-meal rating forms require a large user base and extra user effort). Logging swipes and match outcomes implicitly gave us better signal for free.
- **Only paid off long-term** (weekly refresh cron jobs vs. manual scripts in `~Scripts/`).

Meanwhile, we promoted **Menu Integration** from a stretch goal because testing showed users couldn't confidently swipe without seeing real dishes and prices.

### Critical vs. Easiest Features
We kept the **most critical—and hardest—features**, not the easiest ones. Cutting extra OAuth buttons or static Discover views avoided straightforward UI work, whereas the features we shipped required heavy engineering: a pure multi-stage adapting recommendation engine with offline simulation, concurrent WebSocket session state with verified auth and rejoin recovery, RLS-guarded relational tables, and a cleaned 441-restaurant + menu dataset.

### Improvements for Future Projects
- **Lock target platforms in Sprint 1** after verifying team hardware and toolchains (e.g., Xcode availability and Amper packaging).
- **Split the roadmap into Must / Should / Cut-First tiers** from the start so scope pivots are intentional rather than ad-hoc.
- **Run early external-API spikes**—our Google Places vs. Yelp/Foursquare evaluation paid off, and doing the same for photo expiry, geolocation limits, and mobile packaging earlier would have saved rework.

---

## 2. Use of GenAI

### Why We Used It
We used GenAI as a productivity and review tool to ramp up quickly on unfamiliar parts of our stack, JetBrains **Amper**, Compose Multiplatform, Ktor WebSockets, Supabase RLS, and recommendation math—while still shipping well-tested code under tight sprint deadlines. All AI-assisted work was tracked via `~Documentation/genai/`, `AI-generated:` file headers, and release attributions.

### Harness, Models, and Team Setup
- **Savit (Server, Algorithm, Friends, Tests):** **Claude Code** (Anthropic CLI agent) connected to **IntelliJ IDEA** via MCP (`.mcp.json`), using **Claude Opus 5.5**. Persistent project context lived in `CLAUDE.md` (modules, Amper commands, DB schema, patterns) and loaded every session. Work followed a **Requirements → Plan → Task List** loop, running `./kotlin test -p jvm` after each step with human diff review before every commit.
- **Josh (Database & Data Collection):** **Gemini** (**Gemini CLI / Antigravity** in IntelliJ IDEA), with `GEMINI.md` pointing sessions to `CLAUDE.md` for shared context. Josh selected APIs, designed the `locations` schema and KW dietary/cuisine heuristics, and verified scripts against live services while Gemini generated and iterated on the Python pipeline scripts.
- **Bright (UI/UX):** **Gemini Hydrogen 4.0**, prompted iteratively for UI color contrast, palette design, and Material 3 theming templates. Primarily used Gemini to debug and improve all screens, and suggest additional features to add to upgrade SwipeBites.
- **Carter (Sessions, Profiles, Auth, Geolocation):** **Claude Code** with **Claude Opus 5.5**, and **GitHub Copilot** with **ChatGPT Luna 6**, in IntelliJ IDEA. Carter used them as co-authors and reviewed what they produced: bug fixes and merging code, small UI additions (progress indicators, spacing), parts of the server framework files, and client features such as the Would Eat modal, the deck-exhausted panel and the change-password flow, plus comments and documentation.

### Tasks Applied To
- **Human-written with AI review:** Server refactor steps 1–3 (dependency injection, `SessionSocket` extraction, real WebSocket test host)—Savit wrote the code to understand server internals while Claude Code reviewed diffs.
- **Backend, algorithm & tests (Claude Code):** Recommendation engine rebuild (v1.0.3) and Phase 2 swipe learning (`TasteModel`, `CollaborativeFiltering`, `HistoryRules`, `OpeningHours`, `Exploration`), server-side JWT verification, two-way friends & session invites (`004_friends.sql`), friend profiles, the session rejoin race fix, appearance settings, photo fallback (`refresh_photos.py`), release packaging, most of our **234 unit/integration tests**, and an offline simulation over the KW catalog to tune scoring constants.
- **Data & menu collection pipelines (Gemini CLI / Antigravity):** Python standard-library scripts for Google Places + OpenStreetMap Overpass ingestion, dietary/cuisine enrichment, photo CDN resolution, and idempotent Supabase seeding (`collect_data.py`, `enrich_restaurants.py`, `resolve_photos.py`, `seed_supabase.py`); plus multi-stage menu and photo scraping (`collect_menus.py`, `collect_apify_menus.py`, `enrich_missing_menus.py`, `collect_menu_photos.py` — including Apify Uber Eats matching, PDF-to-WebP rendering, and Supabase Storage upload).
- **UI theming & color design (Gemini Hydrogen 4.0):** Designing the "Warm Citrus & Basil" Light/Dark Material 3 palette (`Color.kt`, `Theme.kt`) and migrating screens off hardcoded monochrome colors to semantic theme tokens.
- **Client features, merges & fixes (Claude Code, GitHub Copilot):** The deck-exhausted panel and *Our Best Pick* (`SearchExhaustedPanel`), changing the password from Settings (`PasswordViewModel`, `ChangePasswordDialog`), the Would Eat modal, merge-conflict resolution, bug fixes and code comments. Planning documents are in `~Documentation/genai/exhausted-search/`, `change-password/` and `would-eat/`.
- **Screen Upgrades and Bug Fixes (Gemini Hydrogen 4.0):** Fixed several errors within multiple screens and its functions such as editing the profile screen and fixing the logout execution in settings screen.

### Most Valuable vs. Least Valuable
- **Most valuable:** Executing well-specified, multi-file implementations and complex scraping/enrichment scripts once contracts were clear; generating comprehensive fake-backed test suites and offline simulations (which caught issues like over-weighting the `Would Eat` bonus, leading us to drop it from `0.2` to `0.08`); iterating rapidly on UI color palettes/contrast; and acting as an on-demand diff reviewer. Resolving bugs and explaining errors thoroughly, simplifying the complexity of bugs, fixing them quickly, and ensuring that bugs are less likely to occur again.
- **Least valuable:** Resolving conflicting product assumptions between teammates (e.g., late-joiner rescoring vs. locking started sessions, or `profiles.swipes` vs. `would_eat`); navigating non-standard Amper CLI syntax until documented in `CLAUDE.md`; and debugging live runtime/API quirks (Google photo expiry, Wix/banner image noise in scraped menus, `ip-api.com` rate limits, Render cold starts, multi-window UI polish). Suggesting upgrades to screens, as many features were either already implemented before or were not as beneficial; ultimately took some of the suggested upgrades and made them better (such as Color.kt's and Theme.kt's template).

---

## 3. Teamwork

### Best Practices Adopted & Effectiveness
- **Clear domain ownership** (Josh: DB/Data, Savit: Algorithm/Server, Carter: Sessions/Auth/Geolocation, Bright: UI/UX): *Effective* for parallel velocity early on, though shared integration points (`App.kt`, `Message.kt`, DB tables) still needed tight coordination.
- **Shared typed contracts & numbered migrations:** Centralizing WebSocket messages in `Shared/src/Message.kt`, documenting DB contracts, and versioning schema changes (`~Scripts/migrations/001`–`006`) was *highly effective* at eliminating silent cross-module mismatches.
- **Feature branches & releases:** Topic branches kept `main` releasable (`v0.2`, `v1.0.3`, `v1.0.4`, `v1.0.5`), though *less effective* when long-lived or web-editor patch branches (`b63wang-main-patch-*`) diverged from `main` before merging.
- **Fake-backed unit tests & living docs (`CLAUDE.md`, handoff notes):** *Very effective*—fast JVM tests caught regressions during late merges, and shared docs reduced onboarding friction.

### How We Adapted
- **From siloed modules to earlier integration:** After painful pre-demo merges before Demo 2 (Oct 22–23) and Demo 3 (Nov 13 & 20)—caused by mismatched schema/UI assumptions—we coordinated merge order explicitly, numbered SQL migrations, and ran multi-window end-to-end tests ahead of releases.
- **From MVP shortcuts to correctness and security:** Early shortcuts (raw-string messages, unverified client IDs, array columns on `profiles`, one-way friends) broke under multi-user testing. Mid-term, we paused to refactor the server, verify Supabase JWTs server-side, enforce unique profiles (`003_unique_profiles.sql`), and move to RLS-protected relational tables (`friendships`, `would_eat`).
- **Fluid ownership near launch:** Teammates stepped across domains to close gaps—Savit helped on client friends UI, theming, and client tests; Carter built rejoin persistence, directions, and the deck-exhausted fallback; Josh added Apify menu scraping and DB constraints; Bright polished branding and final documentation.

### What We Would Do Differently Next Time
1. **Short-lived PRs + GitLab CI:** Run `./kotlin build` and `./kotlin test -p jvm` automatically on every merge request to catch merge breaks immediately.
2. **Freeze shared schemas and navigation shells before each sprint:** Start with proper relational tables instead of temporary array columns, and wire new screens into `App.kt` continuously to avoid duplicate or orphaned UI.
3. **Standardize local vs. remote dev targets in Sprint 1:** Setting up `AppLocal`/`AppRemote` and `.env` conventions early saves hours of environment debugging.

---

## 4. Technical and Design Challenges

### Design We Are Particularly Proud Of
We are proudest of our **Pure, Multi-Stage Recommendation Pipeline backed by a Raw-Log Data Architecture** (`Server/src/domain/` + Supabase `swipes`/`user_taste`):

- **Pure, testable core:** `RecommendationEngine` takes a single immutable `DeckRequest` (catalog, merged filters, profiles, tastes, CF table, session swipes) and runs four deterministic stages (`CandidateGenerator` → `RestaurantScorer` → `DiversityReranker` → `SessionAdaptation`) with zero server/DB coupling.
- **Costed combinatorial relaxation:** Rather than returning empty decks or dropping filters in a rigid order, Stage 1 evaluates combinations of soft-filter relaxations (distance, rating, price, opening hours, history rules—up to 384 combos) to pick the cheapest relaxation reaching 20 restaurants, relaxing dietary constraints only as a heavily penalized, clearly badged last resort (`⚠ Not marked vegan`).
- **Group fairness & two-timescale learning:** Group score uses `mean − 0.5σ` so consensus spots beat polarizing ones. One centered, time-decayed taste rule (`TasteModel`) runs fast in-session and slowly on commit, naturally discounting users who swipe right on almost everything.
- **Raw log as source of truth:** Appending every swipe asynchronously to `swipes` while caching derived vectors in `user_taste` (`FORMULA_VERSION`) lets us rebuild vectors whenever the formula improves and powers our 6-hour item-item CF job (`SimilarityJob`).
- **Validated by simulation:** Against our 441-restaurant KW catalog, offline multi-seed testing showed match rates rising from **80% → 97%** and median swipes-to-match dropping from **6.7 → 3.7** (75% matching within 10 swipes).

### Most Difficult Technical Challenge & How We Overcame It
Our toughest challenge was **keeping real-time multi-user session state consistent, secure, and responsive across Ktor WebSockets, Supabase Auth, and live deck adaptation** (alongside real-world external API limits).

**The Problem:**
- Early on, random per-connection IDs and unverified client-sent account IDs allowed one account signed into two windows to spawn duplicate participants that blocked matches and made swipe history untrustworthy.
- Mid-session disconnects, rejoins, and late joiners created race conditions: sessions lingered after everyone left, dropped users blocked consensus, late joiners held up already-liked cards, and live `DeckReordered` updates risked shifting the card currently on screen.
- Synchronous DB writes would lag swiping, Render's free tier introduced 30–50s cold starts, expired JWTs caused silent join failures, and external services broke in subtle ways (Yelp dropped its free tier, Google Places photo URLs expired, `ip-api.com` rate-limited requests).

**How We Overcame It:**
1. **Refactored the server first:** Injected `RestaurantRepository`, `SessionManager`, and `AccountVerifier`, extracted per-connection handling into `SessionSocket`, synchronized shared session state, and tested against the real WebSocket handler via Ktor's test host.
2. **Enforced verified identity:** Verified every client's Supabase JWT on `POST /session` and WebSocket `Join` (auto-refreshing expired tokens once), removed unverified guests, and replaced older connections when the same account joined twice.
3. **Hardened session lifecycle & UX:** Locked started sessions to existing members while preserving a disconnected member's swipes so they can rejoin cleanly—and allowing their departure to trigger a match if all remaining members already liked a card. On the client, `SwipeViewModel.reorderDeck` keeps the top card pinned during live reorders, and we added cold-start retry/loading states plus a deck-exhausted fallback.
4. **Decoupled persistence & resilient data:** Ran Supabase swipe/outcome writes asynchronously on the server's application scope (`inBackground`), kept `SUPABASE_SERVICE_ROLE_KEY` server-runtime-only (never in client `.dmg` builds), switched to a non-rate-limited IP geolocation endpoint with UW fallback, added multi-photo client fallback + `refresh_photos.py`, and scraped menus via Apify.
