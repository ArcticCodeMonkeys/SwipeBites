# GenAI planning documents

The course asks teams that used GenAI to plan and build tasks to keep the requirements, plans and task lists they gave it. This folder holds them, one subfolder per piece of work.

## Harness and models

- **Harness:** [Claude Code](https://claude.com/claude-code) (Anthropic's CLI agent), run in the repository and connected to IntelliJ IDEA through the IDE's MCP server (`.mcp.json`); Gemini (Gemini CLI / Antigravity in IntelliJ IDEA, Josh's work); GitHub Copilot (Carter's work).
- **Project context:** [`CLAUDE.md`](../../CLAUDE.md) at the repository root. Claude Code loads it at the start of every session, and `GEMINI.md` (gitignored) points Gemini sessions to it. It covers the modules, build commands, conventions and the current state of the project, and it was kept up to date as the project changed.
- **Model:** Claude Opus 5.5 (Savit and Carter's work), ChatGPT Luna 6 (Carter's work), Gemini Hydrogen 4.0 (Bright's work), Gemini (Josh's work).
- **Who:** Savit (algorithm and server), Josh (database and data collection), Bright (UI/UX), Carter (client features and bug fixes).

## How we worked with it

Each piece of work followed the same loop:

1. **Requirements:** we described what we wanted and the constraints (the course, the deadline, who owns which part).
2. **Plan:** Claude Code read the relevant code and proposed a plan. We changed it until we agreed with it.
3. **Tasks:** the plan became an ordered checklist. Claude Code worked through it and ran the tests after each step. We reviewed every diff before committing.

How much code it wrote varied. In the server refactor, Savit wrote the code and Claude Code explained each step and reviewed the diffs. Under deadline pressure (the recommendation engine rebuild before the 1.0.3 demo, and the friends system), Claude Code wrote most of the code from an agreed plan.

## Contents

Each folder has `requirements.md`, `plan.md` and `tasks.md`.

| Folder | Work | Dates | Main commits |
|---|---|---|---|
| [`data-collection/`](data-collection/) | Restaurant data collection, enrichment, photo resolution and Supabase seeding | 2026-10-16 to 2026-11-20 | `a825eed`, `1f61f0a`, `d3aff97`, `0572a4c`, `7ea313a` |
| [`menu-collection/`](menu-collection/) | Restaurant menu scraping (websites, Apify, PDFs, reviews) and visual menu photo collection | 2026-11-05 to 2026-12-03 | `6095531`, `7ea313a`, `cc3a43e`, `001ea18` |
| [`rec-engine/`](rec-engine/) | Rebuild of the recommendation engine, then learning from stored swipes | 2026-11-13 to 2026-11-20 | `ee3202d`, `c07704c`, `8f20cce` to `371194a`, `ada4db4` |
| [`server-refactor/`](server-refactor/) | Five-step server refactor ending in verified sign-in tokens | 2026-11-05 to 2026-11-19 | `f3a858a`, `36768e2`, `7192042` |
| [`friends/`](friends/) | Two-way friends, username search and session invites | 2026-11-27 | `574e5d5` |
| [`friend-profiles/`](friend-profiles/) | Viewing a friend's profile and Would Eat list | 2026-12-10 | `c98b9fd`, `927b0ab` |
| [`lobby-and-match-screens/`](lobby-and-match-screens/) | Join, lobby and match found screens | 2026-10-22 to 2026-10-30 | `c102160`, `a86f43e` |
| [`profile-and-edit-flow/`](profile-and-edit-flow/) | Profile screen and the edit profile dialog | 2026-11-10 | `f74a104`, `98c1f4b` |
| [`settings-and-login-logout/`](settings-and-login-logout/) | Login, settings, change password and log out screens | 2026-11-19 | `410cc79`, `416130f`, `96cf644` |
| [`themes-and-colours/`](themes-and-colours/) | Light and dark colour themes in place of hardcoded colours | 2026-12-01 to 2026-12-03 | `94b4b80`, `bb20b4c`, `4bc413a`, `f4c74a8` |
| [`in-app-notification/`](in-app-notification/) | Pop-up banner for new session invites | 2026-12-09 to 2026-12-11 | `10e6b67`, `22f10bc`, `9014d27` |
| [`would-eat/`](would-eat/) | Editable Would Eat list that feeds the engine | 2026-12-01 | `f347db1` |
| [`exhausted-search/`](exhausted-search/) | Adjusting filters or picking the best match when the deck runs out | 2026-12-07 | `b3ad2b7` |
| [`change-password/`](change-password/) | Changing your password from settings | 2026-12-07 to 2026-12-11 | `5ed5ff5` |

Other work done with Claude Code from a short plan, without separate documents: open-now filtering (`ada4db4`), the photo fallback and `refresh_photos.py` (`103de83`), the client tests (`e4599a4`), and packaging the 1.0.4 release.

## Original versus reconstructed

Planning happened in Claude Code sessions, and most of it was never saved as files. To meet the requirement afterwards, most documents here were **reconstructed in December 2026** from the commits, the design documents and session notes. Each file says which it is at the top. Two documents were written at the time and are linked rather than copied:

- [`~Documentation/recommendation-engine.md`](../recommendation-engine.md), section "Roadmap: learning from stored swipes": the plan for phase 2 of the engine, agreed 2026-11-19.
- [`~Documentation/rec-engine-next-steps.md`](../rec-engine-next-steps.md): the task list for that plan, written by Claude Code on 2026-11-19 as a handoff between sessions and checked off as items were done.
