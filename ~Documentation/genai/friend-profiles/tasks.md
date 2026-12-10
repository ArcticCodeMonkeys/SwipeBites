# Friend profiles: tasks

*Written on 2026-12-10. Work is on branch `savit/friend-profiles`.*

- [x] Migration `006_friend_would_eat.sql`: the friends-can-read policy on `would_eat`, with a SQL editor check.
- [x] `FriendDetails` and `loadFriendDetails` in `Shared/src/Friends.kt`.
- [x] Rename `loadWouldEat`'s parameter to `accountId` and document the friend case.
- [x] `FriendProfileView` state, `openProfile` and `closeProfile` in `FriendsViewModel`. Alias the top-level `loadWouldEat` import, since the backend's own `loadWouldEat` would otherwise call itself.
- [x] `ProfileHeader` and `ChipSection` shared by `ProfileScreen` and the new `FriendProfileModal`.
- [x] Make friend rows open the profile; add the dialog in `App.kt`.
- [x] Four `FriendsViewModelTest` tests: loads both parts, shows an error on failure, ignores a stale load, stays closed when closed during a load.
- [x] Note the new policy in `CLAUDE.md`.
- [x] Commit `c98b9fd`.
- [x] Follow-up `927b0ab`: `CollapsibleSection` with an arrow; `RestaurantChips` shared by both Would Eat lists; a View button on each friend.
- [ ] Run migration 006 in Supabase before releasing.
