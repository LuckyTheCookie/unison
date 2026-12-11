-- Cheap "has anything changed?" check for the apps' library sync.
-- Returns the latest synced_at of each synced table for the signed-in account. An app compares it with what it saw
-- last time and only downloads the tables that moved, instead of re-reading every favorite and playlist.
-- Runs as the caller (security invoker), so row-level security still limits it to their own rows.
create function public.sync_marks() returns jsonb
language sql stable security invoker set search_path = '' as $$
    select jsonb_build_object(
        'favorites',   (select max(synced_at) from public.favorites   where user_id = (select auth.uid())),
        'playlists',   (select max(synced_at) from public.playlists   where user_id = (select auth.uid())),
        'play_events', (select max(synced_at) from public.play_events where user_id = (select auth.uid()))
    );
$$;
revoke execute on function public.sync_marks() from public, anon;
grant execute on function public.sync_marks() to authenticated;
