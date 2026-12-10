# Friends system: tasks

*Reconstructed in December 2026 from commits `574e5d5`, `222ff38` and `07596c6`.*

- [x] Migration: the `friendships` and `session_invites` tables and indexes.
- [x] RLS policies, the `status`-only update grant, and the invite check that both people are friends.
- [x] Backfill from `profiles.friend_list`.
- [x] `Shared/src/Friends.kt`: snapshot, search (escaping `LIKE` wildcards), send/accept/remove, invite/delete invite.
- [x] Remove the old one-way friend helpers from `SupabaseClient.kt`.
- [x] `FriendsViewModel`.
- [x] `FriendsModal`, `FriendInboxModal` and `InviteFriendsModal`, with a 300 ms search debounce.
- [x] Inbox button with a count on `ProfileScreen`; Invite Friends in `LobbyScreen`.
- [x] Join a session from an invite, and clean up invites whose session has ended.
- [x] Poll every 15 seconds while signed in.
- [x] Run the migration in Supabase and test with two accounts.
- [x] Renumber the migration to `004` when merging Josh's `003_unique_profiles.sql` (`222ff38`, `07596c6`).
- [x] Later (`e4599a4`): a `FriendsBackend` interface so `FriendsViewModel` can be tested with a fake.
