-- AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
-- The requirements and plan are in ~Documentation/genai/friend-profiles/.

-- Lets friends see each other's "Would Eat" list on their profile. Run once in the Supabase SQL
-- editor, BEFORE shipping a client that shows friend profiles. Without it, a friend's list reads
-- as empty rather than failing.
--
-- Policies for the same command are ORed, so this adds to "would_eat: read your own" (005).
-- Only accepted friendships count: a pending request doesn't open up your list.

create policy "would_eat: friends can read" on public.would_eat
    for select to authenticated
    using (
        exists (
            select 1
            from public.friendships f
            where f.status = 'accepted'
              and ((f.requester_id = auth.uid() and f.addressee_id = account_id)
                or (f.requester_id = account_id and f.addressee_id = auth.uid()))
        )
    );

-- To check it, act as a user (see 004_friends.sql) and compare a friend's id with a stranger's:
--   begin;
--   set local role authenticated;
--   set local request.jwt.claims = '{"sub": "<your uuid>"}';
--   select count(*) from public.would_eat where account_id = '<friend uuid>';    -- their rows
--   select count(*) from public.would_eat where account_id = '<stranger uuid>';  -- 0
--   rollback;
