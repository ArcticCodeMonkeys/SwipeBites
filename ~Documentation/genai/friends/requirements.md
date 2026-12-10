# Friends system: requirements

*Reconstructed in December 2026 from commit `574e5d5`, migration `004_friends.sql`, and session notes.*

**Context (2026-11-27):** friends were a one-way list (`profiles.friend_list`). Adding someone didn't ask them, and you couldn't bring a friend into a session except by sending them the code.

**Requirements:**
1. Friendship is **two-way**: a request stays pending until the other person accepts it.
2. Find people by username. Search starts at 3 characters and is debounced, so an older response can never replace a newer one.
3. Accept, decline, cancel and unfriend, with clear errors (no adding yourself, no duplicate requests). If two people send each other a request, the second one accepts the first.
4. **Invite friends to a live session.** The invite appears in their Inbox, and they can join from there.
5. The profile shows how many requests and invites are waiting.
6. The client talks to Supabase directly, so **row-level security** must stop users from reading or changing rows that aren't theirs. In particular, accepting a request must not be able to change who it is between.
7. Existing one-way friends are carried over as pending requests.
