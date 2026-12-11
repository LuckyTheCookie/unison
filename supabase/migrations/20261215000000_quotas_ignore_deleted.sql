-- Quotas count only live rows. A deleted favorite or playlist stays as a tombstone (deleted = true) so other devices
-- learn about the deletion; counting those meant that, over time, deleted playlists used up the 1,000 allowed.
create function private.limit_live_rows() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
    cap constant bigint := tg_argv[0]::bigint;
    n bigint;
begin
    if new.deleted then
        return new;
    end if;
    execute format('select count(*) from %I.%I where user_id = $1 and not deleted', tg_table_schema, tg_table_name) into n using new.user_id;
    if n >= cap then
        raise exception '% quota reached', tg_table_name using errcode = '54000';
    end if;
    return new;
end;
$$;
revoke execute on function private.limit_live_rows() from public, anon, authenticated;

drop trigger limit_rows on public.playlists;
drop trigger limit_rows on public.favorites;
create trigger limit_rows before insert on public.playlists for each row execute function private.limit_live_rows('1000');
create trigger limit_rows before insert on public.favorites for each row execute function private.limit_live_rows('100000');
