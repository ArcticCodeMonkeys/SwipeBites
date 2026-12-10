# Friend profiles: plan

*Written on 2026-12-10. This is the plan Claude Code proposed after reading the code, before writing any.*

1. **Permission** (`~Scripts/migrations/006_friend_would_eat.sql`): profile rows are already readable, but `would_eat` only allows "read your own", so a friend's list would come back empty. Add a select policy for rows whose owner has an accepted friendship with you, in either direction. Policies for the same command are combined with OR, so it sits alongside the existing one.
2. **Query** (`Shared/src/Friends.kt`): `loadFriendDetails(friendId)` names its columns (location, preferences, dietary restrictions), so the email never leaves the database. The existing `loadWouldEat` already filters by account, so it works for friends once the policy is in.
3. **Component** (`Client/src/ui/`): move the header and chip sections out of `ProfileScreen` into shared composables. Add `FriendProfileModal`, which shows them read-only.
4. **State** (`FriendsViewModel`): `openProfile(friend)` loads the details and the list in parallel. A generation counter drops results for a profile that has since been closed or replaced. Add both calls to `FriendsBackend` and its test fake.
5. **Wiring:** friend rows open the profile; `App.kt` shows the modal below the restaurant card overlay.

Savit was offered the RLS policy to write, as the security-critical part, and chose to have Claude Code finish all the steps.
