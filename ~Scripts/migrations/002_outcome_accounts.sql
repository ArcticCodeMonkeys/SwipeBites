-- Who was in each matched session, so a group isn't shown a place it just went to
-- (rec-engine-next-steps.md, step 6). Run once in the Supabase SQL editor, BEFORE deploying the
-- server that writes this column: inserts naming an unknown column fail.

alter table public.session_outcomes
    add column account_ids uuid[] not null default '{}';

-- For "matches that include this account": account_ids @> '{<id>}'
create index session_outcomes_accounts on public.session_outcomes using gin (account_ids);
