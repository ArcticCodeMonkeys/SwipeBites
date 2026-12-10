-- AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
-- The requirements and plan are in ~Documentation/genai/friends/.

-- Two-way friends with requests, and invites to a live session. Run once in the Supabase SQL
-- editor, BEFORE shipping a client that uses these tables.
--
-- Unlike swipes, the client reads and writes these tables directly with the publishable key, so
-- row level security policies are the only thing stopping one user from editing another's rows.

-- One row per pair of people. requester_id sent the request; accepting flips status to 'accepted'.
-- Declining, cancelling and unfriending all delete the row.
create table public.friendships (
    requester_id uuid not null references public.profiles (id) on delete cascade,
    addressee_id uuid not null references public.profiles (id) on delete cascade,
    status       text not null default 'pending' check (status in ('pending', 'accepted')),
    created_at   timestamptz not null default now(),
    primary key (requester_id, addressee_id),
    check (requester_id <> addressee_id)
);
-- At most one row per pair whichever way round, so A->B and B->A can't both be pending
create unique index friendships_pair on public.friendships (
    least(requester_id, addressee_id), greatest(requester_id, addressee_id)
);
create index friendships_addressee on public.friendships (addressee_id, status);
alter table public.friendships enable row level security;

-- "Come join my session." Sessions live only in the server's memory, so an invite can outlast its
-- session; the client deletes an invite once it's used or the session turns out to be gone.
create table public.session_invites (
    id         bigint generated always as identity primary key,
    session_id text not null,
    from_id    uuid not null references public.profiles (id) on delete cascade,
    to_id      uuid not null references public.profiles (id) on delete cascade,
    created_at timestamptz not null default now(),
    unique (session_id, to_id)
);
create index session_invites_to on public.session_invites (to_id, created_at desc);
alter table public.session_invites enable row level security;

-- ── Policies ─────────────────────────────────────────────────────────────────────────────────
-- Supabase grants the anon and authenticated roles full table privileges by default; these policies
-- then decide which rows each signed-in user (auth.uid()) can touch. Nothing here is open to anon.

-- friendships
create policy "friendships: either person can read" on public.friendships
    for select to authenticated
    using (auth.uid() in (requester_id, addressee_id));

create policy "friendships: send a request as yourself" on public.friendships
    for insert to authenticated
    with check (requester_id = auth.uid() and status = 'pending');

-- using picks the rows you may update (pending requests sent to you); with check limits what they
-- may become (accepted, still addressed to you)
create policy "friendships: addressee accepts" on public.friendships
    for update to authenticated
    using (addressee_id = auth.uid() and status = 'pending')
    with check (addressee_id = auth.uid() and status = 'accepted');

-- A policy only sees the new row, so on its own it would let the addressee rewrite requester_id
-- while accepting (making a "friendship" with someone who never asked). Allow updating status only.
revoke update on public.friendships from anon, authenticated;
grant update (status) on public.friendships to authenticated;

create policy "friendships: either person can remove" on public.friendships
    for delete to authenticated
    using (auth.uid() in (requester_id, addressee_id));

-- session_invites
create policy "session_invites: sender and recipient can read" on public.session_invites
    for select to authenticated
    using (auth.uid() in (from_id, to_id));

create policy "session_invites: invite your friends" on public.session_invites
    for insert to authenticated
    with check (
        from_id = auth.uid()
        and exists (
            select 1
            from public.friendships f
            where f.status = 'accepted'
              and ((f.requester_id = from_id and f.addressee_id = to_id)
                or (f.requester_id = to_id and f.addressee_id = from_id))
        )
    );

-- Invites are never edited, only created and deleted
revoke update on public.session_invites from anon, authenticated;

create policy "session_invites: sender and recipient can delete" on public.session_invites
    for delete to authenticated
    using (auth.uid() in (from_id, to_id));

-- To check these in the SQL editor, act as a user inside a transaction:
--   begin;
--   set local role authenticated;
--   set local request.jwt.claims = '{"sub": "<profile uuid>"}';
--   select * from public.friendships;  -- only rows involving that user
--   rollback;

-- ── Backfill ─────────────────────────────────────────────────────────────────────────────────
-- The old friends list was one-way (profiles.friend_list). Turn each entry into a pending request
-- from its owner, so the other person gets to accept it. If friend_list is jsonb rather than an
-- array, use jsonb_array_elements_text(p.friend_list) in place of unnest(p.friend_list).
insert into public.friendships (requester_id, addressee_id)
select p.id, f.friend_id::uuid
from public.profiles p
cross join lateral unnest(p.friend_list) as f(friend_id)
where f.friend_id::uuid <> p.id
  and exists (select 1 from public.profiles t where t.id = f.friend_id::uuid)
on conflict do nothing;
