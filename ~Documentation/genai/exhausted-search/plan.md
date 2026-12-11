# Exhausted search: plan

*Reconstructed on 2026-12-11 from the Claude Code session of 2026-12-07 and commit `b3ad2b7`.*

1. **Protocol** (`Shared/src/Message.kt`): the server sends `DeckExhausted` with the group's filters. The admin answers with `ExpandSearch` or `PickBestMatch`.
2. **Detection** (`Session`): the search has run out once every current member has swiped every card and no match is waiting.
3. **Adjusting filters:** reuse the lobby's filter panel. The new filters apply to the whole group, and only restaurants it hasn't seen are added.
4. **Best pick:** offer the card with the most likes, with ties going to the higher-ranked card. It uses the normal accept and reject screen.
5. **Permissions:** the server ignores both requests from anyone but the admin.
6. **UI** (`SearchExhaustedPanel`): everyone sees the filters, and only the admin sees the two buttons.
