# Friends system: plan

*Reconstructed in December 2026 from commit `574e5d5` and session notes.*

**Database** (`~Scripts/migrations/004_friends.sql`)
- `friendships(requester_id, addressee_id, status)`, with a unique index on the unordered pair (least/greatest), so a pair has at most one row.
- `session_invites(session_id, from_id, to_id)`. Sessions live only in the server's memory, so the client deletes an invite once it's used or its session is gone.
- RLS policies: either person can read and delete a friendship; you can only send requests as yourself; only the addressee can accept. A policy only sees the new row, so updates are limited to the `status` column with a column-level grant. You can only invite accepted friends.
- Backfill `friend_list` entries as pending requests.

**Shared** (`Shared/src/Friends.kt`): one function per action: load everything in one snapshot, search, send (accepting a crossed request), accept, remove, invite, delete invite.

**Client**
- `FriendsViewModel` holds the snapshot, search results with each person's state, and the people with an action in progress (so buttons can't be pressed twice).
- `FriendsModal` (search and friends), `FriendInboxModal` (requests and invites), `InviteFriendsModal` (from the lobby).
- An Inbox button on the profile, and Invite Friends in the lobby.
- Poll for new requests and invites every 15 seconds. That's simpler than Supabase Realtime and fast enough for invites.

**Ownership:** friends are in Carter's area (profiles). Claude Code first left the RLS policies and the search debounce for Savit to write. Savit was short on time and asked Claude Code to write them too.
