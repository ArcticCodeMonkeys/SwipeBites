-- AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
-- The requirements and plan are in ~Documentation/genai/rec-engine/.

-- Swipe logging for the recommendation engine (rec-engine-next-steps.md, step 3).
-- Run once in the Supabase SQL editor.
--
-- Only the server writes these tables, using the service-role key. Row level security is on with
-- no policies, so the publishable key that ships in the client can't read or write them.

-- Every swipe, raw. The source of truth that taste vectors and CF are derived from.
create table public.swipes (
    id              bigint generated always as identity primary key,
    account_id      uuid not null references public.profiles (id) on delete cascade,
    -- restrict: deleting a restaurant would silently erase its swipe history
    location_id     uuid not null references public.locations (id) on delete restrict,
    session_id      text not null,
    liked           boolean not null,
    -- How many cards this member had already swiped in the session (0 = first card)
    deck_position   integer not null,
    -- Group score and per-feature breakdown the card was served with, for fitting scorer weights
    served_score    double precision not null,
    score_breakdown jsonb not null,
    engine_version  integer not null,
    -- Picked for coverage rather than score (the exploration slot, not built yet)
    explore         boolean not null default false,
    created_at      timestamptz not null default now()
);
create index swipes_account_recent on public.swipes (account_id, created_at desc);
create index swipes_location on public.swipes (location_id);
alter table public.swipes enable row level security;

-- One row per match the admin accepts or rejects; a session can reject several before accepting.
create table public.session_outcomes (
    id                  bigint generated always as identity primary key,
    session_id          text not null,
    matched_location_id uuid not null references public.locations (id) on delete restrict,
    accepted            boolean not null,
    member_count        integer not null,
    -- Swipes by all members in the session up to this match
    swipes_to_match     integer not null,
    ended_at            timestamptz not null default now()
);
alter table public.session_outcomes enable row level security;

-- Derived cache, rebuilt from swipes whenever formula_version changes. Written in step 4.
create table public.user_taste (
    account_id      uuid primary key references public.profiles (id) on delete cascade,
    -- Cuisine category -> weight; negative weights are dislikes
    vector          jsonb not null,
    swipe_count     integer not null,
    formula_version integer not null,
    updated_at      timestamptz not null default now()
);
alter table public.user_taste enable row level security;
