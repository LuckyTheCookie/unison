-- Friends: two phones that touch agree on a random code; both accounts send it, and the friendship is created.
-- What a friend can read is one small card per account (name, colour, a summary of tastes). The history, favorites and
-- playlists stay owner-only.

-- 1. Friendships. One row per pair, smallest id first. Nobody inserts here through the API: only friend_join does.
create table public.friendships (
    a          uuid not null references auth.users (id) on delete cascade,
    b          uuid not null references auth.users (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (a, b),
    check (a < b)
);
create index friendships_b on public.friendships (b);
alter table public.friendships enable row level security;
create policy members_read   on public.friendships for select to authenticated using ((select auth.uid()) in (a, b));
-- Either of the two can end it, for both.
create policy members_delete on public.friendships for delete to authenticated using ((select auth.uid()) in (a, b));
revoke all on public.friendships from anon, authenticated;
grant select, delete on public.friendships to authenticated;

-- 2. Cards. taste is null while sharing is off. previous is the taste as it was before the last day it changed: both
--    phones compose the mix of the day from tastes settled before today, so a card updated at noon does not make the
--    two mixes differ.
create table public.friend_cards (
    user_id    uuid    primary key default auth.uid() references auth.users (id) on delete cascade,
    name       text    not null check (char_length(name) between 1 and 40),
    color      integer not null default 0,
    taste      jsonb   check (jsonb_typeof(taste) = 'object' and octet_length(taste::text) <= 40000),
    previous   jsonb,
    day        date    not null default (now() at time zone 'utc')::date,
    updated_at timestamptz not null default now()
);
alter table public.friend_cards enable row level security;
create policy own_rows on public.friend_cards for all to authenticated
    using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy friends_read on public.friend_cards for select to authenticated using (
    exists (
        select 1 from public.friendships f
        where (f.a = (select auth.uid()) and f.b = user_id) or (f.b = (select auth.uid()) and f.a = user_id)
    )
);
revoke all on public.friend_cards from anon, authenticated;
grant select, delete on public.friend_cards to authenticated;
-- previous, day and updated_at belong to the trigger below.
grant insert (user_id, name, color, taste), update (user_id, name, color, taste) on public.friend_cards to authenticated;

create function public.stamp_card() returns trigger
language plpgsql set search_path = '' as $$
declare
    today constant date := (now() at time zone 'utc')::date;
begin
    new.updated_at := now();
    if new.taste is null then
        -- Sharing switched off: nothing of the tastes stays, not even yesterday's.
        new.previous := null;
        new.day := today;
    elsif tg_op = 'INSERT' then
        -- First day: the first version stands for the whole day, or a reaction would reshuffle the mix being played.
        new.previous := new.taste;
        new.day := today;
    elsif new.taste is distinct from old.taste then
        new.previous := coalesce(case when old.day < today then old.taste else old.previous end, new.taste);
        new.day := today;
    else
        new.previous := old.previous;
        new.day := old.day;
    end if;
    return new;
end;
$$;
revoke execute on function public.stamp_card() from public, anon, authenticated;
create trigger stamp_card before insert or update on public.friend_cards for each row execute function public.stamp_card();

-- 3. Codes waiting for the second phone. Only a digest is kept. A used code stays until it expires, so that the first
--    phone can ask again and learn who joined.
create table private.friend_pairs (
    digest      bytea primary key,
    first_user  uuid not null references auth.users (id) on delete cascade,
    second_user uuid references auth.users (id) on delete cascade,
    expires_at  timestamptz not null default now() + interval '7 days'
);
create index friend_pairs_first   on private.friend_pairs (first_user);
create index friend_pairs_second  on private.friend_pairs (second_user);
create index friend_pairs_expires on private.friend_pairs (expires_at);
alter table private.friend_pairs enable row level security;

-- Returns the friend's id once both phones have sent the code, null while the other one is awaited.
-- The code is 32 random bytes agreed between the two phones over Bluetooth: it cannot be guessed, and sending it is the
-- consent of the account that sends it.
create function public.friend_join(code text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
    me constant uuid := auth.uid();
    d bytea;
    pair private.friend_pairs;
    other uuid;
begin
    if me is null then
        raise exception 'not signed in' using errcode = '42501';
    end if;
    if code is null or code !~ '^[0-9a-f]{64}$' then
        raise exception 'invalid code' using errcode = '22023';
    end if;
    d := sha256(decode(code, 'hex'));
    delete from private.friend_pairs where expires_at < now();

    if not exists (select 1 from private.friend_pairs where digest = d) then
        if (select count(*) from private.friend_pairs where first_user = me and second_user is null) >= 50 then
            raise exception 'too many codes waiting' using errcode = '54000';
        end if;
        insert into private.friend_pairs (digest, first_user) values (d, me) on conflict do nothing;
    end if;

    -- Locked: the two phones may well arrive at the same moment.
    select * into pair from private.friend_pairs where digest = d for update;
    if not found then
        raise exception 'invalid code' using errcode = '22023';
    end if;
    if pair.first_user = me then
        return pair.second_user;
    end if;
    if pair.second_user = me then
        return pair.first_user;
    end if;
    if pair.second_user is not null then
        raise exception 'invalid code' using errcode = '22023';
    end if;

    other := pair.first_user;
    if (select count(*) from public.friendships where me in (a, b)) >= 500
        or (select count(*) from public.friendships where other in (a, b)) >= 500 then
        raise exception 'friends quota reached' using errcode = '54000';
    end if;
    update private.friend_pairs set second_user = me where digest = d;
    insert into public.friendships (a, b) values (least(me, other), greatest(me, other)) on conflict do nothing;
    return other;
end;
$$;
revoke execute on function public.friend_join(text) from public, anon;
grant execute on function public.friend_join(text) to authenticated;

-- 4. The favorites two friends share, and only those. Nothing if they are not friends or if one of them stopped sharing.
create function public.common_favorites(friend uuid) returns table (
    track_id text, title text, artist text, album text, cover text, duration_ms bigint
)
language sql stable security definer set search_path = '' as $$
    with allowed as (
        select 1
        from public.friendships f
        join public.friend_cards mine   on mine.user_id = auth.uid() and mine.taste is not null
        join public.friend_cards theirs on theirs.user_id = friend   and theirs.taste is not null
        where f.a = least(auth.uid(), friend) and f.b = greatest(auth.uid(), friend)
    ), theirs as (
        select t.track_id, lower(t.title) as title, lower(t.artist) as artist
        from public.favorites t
        where t.user_id = friend and not t.deleted and exists (select 1 from allowed)
    )
    select m.track_id, m.title, m.artist, m.album, m.cover, m.duration_ms
    from public.favorites m
    where m.user_id = auth.uid() and not m.deleted and exists (select 1 from allowed)
      and (m.track_id in (select t.track_id from theirs t)
           or (lower(m.title), lower(m.artist)) in (select t.title, t.artist from theirs t))
    order by m.added_at desc
    limit 200;
$$;
revoke execute on function public.common_favorites(uuid) from public, anon;
grant execute on function public.common_favorites(uuid) to authenticated;
