-- What Supabase provides and the migrations rely on, reduced to the minimum, for a plain Postgres.
create role anon nologin; create role authenticated nologin; create role authenticator login noinherit; grant anon, authenticated to authenticator;
create schema auth; create schema realtime;
create table auth.users(id uuid primary key default gen_random_uuid(), email text);
create function auth.uid() returns uuid language sql stable as $$ select coalesce(nullif(current_setting('request.jwt.claim.sub', true), ''), nullif(current_setting('request.jwt.claims', true), '')::jsonb ->> 'sub')::uuid $$;
grant usage on schema auth, public to anon, authenticated; grant execute on function auth.uid() to anon, authenticated;
create table realtime.messages(extension text, topic text); alter table realtime.messages enable row level security;
create function realtime.topic() returns text language sql stable as $$ select ''::text $$;
-- Supabase's defaults: everything created in public is granted to the API roles.
alter default privileges in schema public grant all on tables to anon, authenticated;
alter default privileges in schema public grant execute on functions to anon, authenticated;
