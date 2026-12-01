-- The "Would Eat" list: restaurants a user wants to try. Run once in the Supabase SQL editor, BEFORE
-- shipping a client that uses this table.
--
-- Replaces profiles.swipes (now dropped), which held restaurant names. A name can't tell two
-- locations of a chain apart, and the list has to open a restaurant's card and feed the
-- recommendation engine, so entries are location IDs.
--
-- Right swipes add to the list; nothing removes from it except the user.
--
-- The client reads and writes its own rows with the publishable key, so RLS guards them like
-- friendships. The server reads every member's list with the service-role key when they join a
-- session (TasteStore.loadHistory).

create table public.would_eat (
    account_id  uuid not null references public.profiles (id) on delete cascade,
    location_id uuid not null references public.locations (id) on delete cascade,
    created_at  timestamptz not null default now(),
    primary key (account_id, location_id)
);
alter table public.would_eat enable row level security;

create policy "would_eat: read your own" on public.would_eat
    for select to authenticated
    using (account_id = auth.uid());

create policy "would_eat: add to your own" on public.would_eat
    for insert to authenticated
    with check (account_id = auth.uid());

create policy "would_eat: remove from your own" on public.would_eat
    for delete to authenticated
    using (account_id = auth.uid());

-- Entries are only ever added or removed
revoke update on public.would_eat from anon, authenticated;
