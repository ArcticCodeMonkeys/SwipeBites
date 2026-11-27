-- =============================================================================
-- Migration: Enforce unique UUID (PK), username, and email on public.profiles
-- Run this in the Supabase SQL Editor.
--
-- Design note:
--   PostgreSQL allows only ONE PRIMARY KEY per table. A composite primary key
--   on (id, username, email) would NOT prevent duplicate usernames or emails
--   under different UUIDs. Instead:
--     - id (uuid)       -> PRIMARY KEY (immutable FK to auth.users.id)
--     - username (text) -> NOT NULL + UNIQUE + case-insensitive unique index
--     - email (text)    -> NOT NULL + UNIQUE + case-insensitive unique index
-- =============================================================================

-- Optional pre-flight checks (run separately first if you want to inspect rows):
-- SELECT lower(trim(username)) AS norm_username, count(*)
-- FROM public.profiles GROUP BY 1 HAVING count(*) > 1;
--
-- SELECT p.id, p.username FROM public.profiles p
-- LEFT JOIN auth.users u ON u.id = p.id WHERE u.id IS NULL;

BEGIN;

-- 1. Ensure public.profiles has `id` as its PRIMARY KEY.
DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1
    FROM pg_constraint
    WHERE conrelid = 'public.profiles'::regclass
      AND contype = 'p'
  ) THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_pkey PRIMARY KEY (id);
  END IF;
END $$;

-- Ensure `id` references auth.users(id) if no FK exists yet (skip if orphan rows exist).
DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1
    FROM pg_constraint
    WHERE conrelid = 'public.profiles'::regclass
      AND contype = 'f'
      AND confrelid = 'auth.users'::regclass
  ) THEN
    IF NOT EXISTS (
      SELECT 1
      FROM public.profiles p
      LEFT JOIN auth.users u ON u.id = p.id
      WHERE u.id IS NULL
    ) THEN
      ALTER TABLE public.profiles
        ADD CONSTRAINT profiles_id_fkey
        FOREIGN KEY (id) REFERENCES auth.users(id) ON DELETE CASCADE;
    END IF;
  END IF;
END $$;

-- 2. Normalize existing usernames and disambiguate any duplicates.
UPDATE public.profiles
SET username = btrim(username)
WHERE username IS NOT NULL AND username <> btrim(username);

UPDATE public.profiles
SET username = 'user_' || left(replace(id::text, '-', ''), 8)
WHERE username IS NULL OR btrim(username) = '';

WITH ranked AS (
  SELECT
    id,
    row_number() OVER (
      PARTITION BY lower(username)
      ORDER BY created_at ASC NULLS LAST, id ASC
    ) AS rn
  FROM public.profiles
)
UPDATE public.profiles p
SET username = p.username || '_' || left(replace(p.id::text, '-', ''), 6)
FROM ranked r
WHERE p.id = r.id
  AND r.rn > 1;

-- 3. Add `email` column to public.profiles (if missing) and backfill from auth.users.
ALTER TABLE public.profiles
  ADD COLUMN IF NOT EXISTS email text;

UPDATE public.profiles p
SET email = lower(btrim(u.email))
FROM auth.users u
WHERE p.id = u.id
  AND u.email IS NOT NULL
  AND (p.email IS NULL OR btrim(p.email) = '' OR p.email <> lower(btrim(u.email)));

-- 4. Enforce NOT NULL and non-blank constraints.
ALTER TABLE public.profiles
  ALTER COLUMN username SET NOT NULL;

-- Only enforce email NOT NULL once all rows have an email backfilled from auth.users.
-- If this fails, inspect orphan rows with the pre-flight query above.
ALTER TABLE public.profiles
  ALTER COLUMN email SET NOT NULL;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.profiles'::regclass
      AND conname = 'profiles_username_not_blank'
  ) THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_username_not_blank CHECK (btrim(username) <> '');
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.profiles'::regclass
      AND conname = 'profiles_email_not_blank'
  ) THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_email_not_blank CHECK (btrim(email) <> '');
  END IF;
END $$;

-- 5. Add explicit UNIQUE constraints + case-insensitive unique indexes.
DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.profiles'::regclass
      AND conname = 'profiles_username_unique'
  ) THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_username_unique UNIQUE (username);
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.profiles'::regclass
      AND conname = 'profiles_email_unique'
  ) THEN
    ALTER TABLE public.profiles
      ADD CONSTRAINT profiles_email_unique UNIQUE (email);
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS profiles_username_lower_uidx
  ON public.profiles (lower(username));

CREATE UNIQUE INDEX IF NOT EXISTS profiles_email_lower_uidx
  ON public.profiles (lower(email));

-- 6. Auto-fill `email` (and fallback `username`) on INSERT so any existing auth.users
--    trigger (e.g. handle_new_user) or older client that omits `email` still succeeds.
CREATE OR REPLACE FUNCTION public.ensure_profile_email_and_username()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  auth_email text;
  base_name text;
  candidate text;
BEGIN
  IF NEW.email IS NULL OR btrim(NEW.email) = '' THEN
    SELECT lower(btrim(u.email)) INTO auth_email
    FROM auth.users u
    WHERE u.id = NEW.id;
    NEW.email := auth_email;
  ELSE
    NEW.email := lower(btrim(NEW.email));
  END IF;

  IF NEW.username IS NULL OR btrim(NEW.username) = '' THEN
    base_name := COALESCE(
      NULLIF(btrim(split_part(COALESCE(NEW.email, ''), '@', 1)), ''),
      'user_' || left(replace(NEW.id::text, '-', ''), 8)
    );
    candidate := base_name;
    IF EXISTS (
      SELECT 1 FROM public.profiles
      WHERE lower(username) = lower(candidate) AND id <> NEW.id
    ) THEN
      candidate := base_name || '_' || left(replace(NEW.id::text, '-', ''), 6);
    END IF;
    NEW.username := candidate;
  ELSE
    NEW.username := btrim(NEW.username);
  END IF;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS before_profile_insert_defaults ON public.profiles;
CREATE TRIGGER before_profile_insert_defaults
BEFORE INSERT ON public.profiles
FOR EACH ROW
EXECUTE FUNCTION public.ensure_profile_email_and_username();

-- 7. Keep public.profiles.email synced whenever auth.users.email changes.
CREATE OR REPLACE FUNCTION public.sync_profile_email()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF NEW.email IS NOT NULL AND btrim(NEW.email) <> '' THEN
    UPDATE public.profiles
    SET email = lower(btrim(NEW.email))
    WHERE id = NEW.id;
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_email_updated ON auth.users;
CREATE TRIGGER on_auth_user_email_updated
AFTER UPDATE OF email ON auth.users
FOR EACH ROW
WHEN (OLD.email IS DISTINCT FROM NEW.email)
EXECUTE FUNCTION public.sync_profile_email();

COMMIT;
