-- Kasrazen beta sharing: run once in Supabase → SQL Editor → New query → Run.
--
-- What the app may do with its publishable (anon) key: ADD rows and photos. Nothing else. No policy lets the anon
-- role read, change or delete anything, so the key being inside the APK exposes no one's data. Retraining reads
-- the data with the secret (service) key, which only ever lives in the developer's shell environment.

-- One logged photo plate from a user who opted in.
create table if not exists public.plates (
  id          uuid primary key default gen_random_uuid(),
  created_at  timestamptz not null default now(),
  install     uuid not null,                 -- random per install, resettable by the user; not tied to a person
  app         text not null check (length(app) <= 20),
  photo       text check (length(photo) <= 120),   -- object path in the "plates" bucket: <install>/<stamp>.jpg
  phone       jsonb,                          -- the phone's reading: ["Dal tadka (toor / arhar)|150", …]
  gemini      jsonb,                          -- Gemini's reading, or null
  logged      jsonb not null,                 -- what the user logged (the label used for training)
  words       text check (length(words) <= 500),   -- what the user typed in "What's wrong?"
  reader      text check (reader in ('phone', 'gemini')),
  check (pg_column_size(phone) < 8000 and pg_column_size(gemini) < 8000 and pg_column_size(logged) < 8000)
);

-- Crashes, the daily open, plate reads and sessions: counts and timings, no food or names.
create table if not exists public.events (
  id          bigint generated always as identity primary key,
  created_at  timestamptz not null default now(),
  install     uuid not null,
  app         text not null check (length(app) <= 20),
  kind        text not null check (kind in ('open', 'crash', 'plate_read', 'session')),
  device      jsonb,                          -- {"model", "android", "ram_gb"}
  data        jsonb,
  check (pg_column_size(device) < 2000 and pg_column_size(data) < 16000)
);

create index if not exists plates_created on public.plates (created_at);
create index if not exists events_kind_created on public.events (kind, created_at);

alter table public.plates enable row level security;
alter table public.events enable row level security;

drop policy if exists "app adds plates" on public.plates;
create policy "app adds plates" on public.plates for insert to anon with check (true);
drop policy if exists "app adds events" on public.events;
create policy "app adds events" on public.events for insert to anon with check (true);

-- Photos: private bucket, JPEG only, 1 MB each at most (the app sends ~80 KB).
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('plates', 'plates', false, 1048576, array['image/jpeg'])
on conflict (id) do update set public = false, file_size_limit = 1048576, allowed_mime_types = array['image/jpeg'];

drop policy if exists "app adds plate photos" on storage.objects;
create policy "app adds plate photos" on storage.objects for insert to anon
  with check (bucket_id = 'plates' and (storage.foldername(name))[1] ~ '^[0-9a-f-]{36}$');

-- Deleting one person's data on request (they send the ID shown in You → Help improve Kasrazen, first 8 characters):
--   delete from public.plates where install::text like 'abcd1234%';
--   delete from public.events where install::text like 'abcd1234%';
--   and their photos: Storage → plates → the folder starting abcd1234 → Delete (Supabase blocks deleting
--   storage objects with SQL).
