-- Resume playback: the last device to write wins, timed by the server.
-- Before, keep_latest compared the devices' own clocks: a device whose clock ran behind had its writes silently
-- dropped. Writes to playback_state are now stamped with the server time and never refused.
drop trigger keep_latest on public.playback_state;

create function public.stamp_playback() returns trigger
language plpgsql set search_path = '' as $$
begin
    new.changed_at := (extract(epoch from now()) * 1000)::bigint;
    new.synced_at := now();
    return new;
end;
$$;
revoke execute on function public.stamp_playback() from public, anon, authenticated;
create trigger stamp_playback before insert or update on public.playback_state
    for each row execute function public.stamp_playback();

-- The account's playback row plus its age in milliseconds, measured by the server, so that an app whose clock is
-- off still knows how long ago the other device reported. Null when nothing was ever played.
create function public.my_playback() returns jsonb
language sql stable security invoker set search_path = '' as $$
    select to_jsonb(p) || jsonb_build_object('age_ms', greatest(0, (extract(epoch from now()) * 1000)::bigint - p.changed_at))
    from public.playback_state p
    where p.user_id = (select auth.uid());
$$;
revoke execute on function public.my_playback() from public, anon;
grant execute on function public.my_playback() to authenticated;
