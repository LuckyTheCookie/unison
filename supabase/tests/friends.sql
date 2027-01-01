-- Friends: who can read and write what. Run by run.sh; stops at the first failure.
\set ON_ERROR_STOP 1
insert into auth.users(id,email) values ('00000000-0000-0000-0000-00000000000a','a'),('00000000-0000-0000-0000-00000000000b','b'),('00000000-0000-0000-0000-00000000000c','c');
create function public.be(u text) returns void language sql as $$ select set_config('request.jwt.claim.sub', case when u='' then '' else '00000000-0000-0000-0000-00000000000'||u end, false) $$;
create function public.ok(what text, good boolean) returns void language plpgsql as $$ begin if good is not true then raise exception 'FAIL: %', what; end if; raise notice 'ok: %', what; end $$;
create function public.fails(what text, q text, code text default null) returns void language plpgsql as $$
begin
  begin execute q; exception when others then
    if code is not null and sqlstate <> code then raise exception 'FAIL: % (got % %)', what, sqlstate, sqlerrm; end if;
    raise notice 'ok: % [%]', what, sqlstate; return; end;
  raise exception 'FAIL, accepted: %', what; end $$;
\set A '\'00000000-0000-0000-0000-00000000000a\''
\set B '\'00000000-0000-0000-0000-00000000000b\''
\set C '\'00000000-0000-0000-0000-00000000000c\''
set role authenticated;
select be('a'); insert into friend_cards(name,color,taste) values ('Alice',1,'{"v":1}');
insert into favorites(track_id,title,artist,added_at,changed_at) values ('t1','One','X',1,1),('t2','Two','Y',2,2),('ta','Secret A','Z',3,3);
select be('b'); insert into friend_cards(name,color,taste) values ('Bob',2,'{"v":1}');
insert into favorites(track_id,title,artist,added_at,changed_at) values ('t1','One','X',1,1),('other','two','y',2,2),('tb','Secret B','Z',3,3);
insert into play_events(device,seq,track_id,title,artist,played_at) values ('d',1,'t1','One','X',1);
select be('c'); insert into friend_cards(name,color,taste) values ('Cleo',3,'{"v":1}');
select be('a');
select ok('stranger card hidden', (select count(*)=1 from friend_cards));
select ok('stranger favorites empty', (select count(*)=0 from common_favorites(:B)));
select fails('no direct friendship', $$insert into friendships(a,b) values ('00000000-0000-0000-0000-00000000000a','00000000-0000-0000-0000-00000000000b')$$, '42501');
select fails('no card for someone else', $$insert into friend_cards(user_id,name) values ('00000000-0000-0000-0000-0000000000ff','x')$$);
select fails('previous is not writable', $$update friend_cards set previous='{}' $$, '42501');
select fails('day is not writable', $$update friend_cards set day='2000-01-01' $$, '42501');
select fails('private table closed', $$select * from private.friend_pairs$$, '42501');
select fails('bad code', $$select friend_join('abc')$$, '22023');
select ok('first waits', friend_join(repeat('ab',32)) is null);
select ok('same phone twice still waits', friend_join(repeat('ab',32)) is null);
select ok('no friendship yet', (select count(*)=0 from friendships));
select be('b'); select ok('second joins', friend_join(repeat('ab',32)) = :A);
select be('a'); select ok('first learns it', friend_join(repeat('ab',32)) = :B);
select be('c'); select fails('third refused', $$select friend_join(repeat('ab',32))$$, '22023');
select ok('third sees nothing', (select count(*)=1 from friend_cards) and (select count(*)=0 from friendships) and (select count(*)=0 from common_favorites(:A)));
select be('a');
select ok('friend card visible', (select count(*)=2 from friend_cards));
select ok('friend history hidden', (select count(*)=0 from play_events));
select ok('friend favorites hidden', (select count(*)=3 from favorites));
select ok('common favorites only', (select array_agg(track_id order by track_id)='{t1,t2}' from common_favorites(:B)));
update friend_cards set name='Hacked' where user_id=:B; delete from friend_cards where user_id=:B;
select ok('friend card untouched', (select name='Bob' from friend_cards where user_id=:B));
select fails('40 kB limit', $$update friend_cards set taste=jsonb_build_object('x',repeat('a',41000)) where user_id=auth.uid()$$, '23514');
-- same day: previous is the first version of the day; next day: moves
update friend_cards set taste='{"v":2}' where user_id=:A;
select ok('first day keeps its first version', (select previous='{"v":1}' from friend_cards where user_id=:A));
reset role; alter table friend_cards disable trigger stamp_card; update friend_cards set day=day-1 where user_id=:A; alter table friend_cards enable trigger stamp_card; set role authenticated;
update friend_cards set name='Alice2' where user_id=:A;
select ok('rename does not count as a taste change', (select day < (now() at time zone 'utc')::date from friend_cards where user_id=:A));
update friend_cards set taste='{"v":3}' where user_id=:A; update friend_cards set taste='{"v":4}' where user_id=:A;
select ok('previous is yesterday''s', (select previous='{"v":2}' and taste='{"v":4}' from friend_cards where user_id=:A));
insert into friend_cards(user_id,name,color,taste) values (:A,'Up',5,'{"v":5}') on conflict (user_id) do update set name=excluded.name,color=excluded.color,taste=excluded.taste;
select ok('upsert as PostgREST does', (select name='Up' and previous='{"v":2}' from friend_cards where user_id=:A));
-- pause
update friend_cards set taste=null where user_id=:A;
select ok('pause erases both', (select taste is null and previous is null from friend_cards where user_id=:A));
select ok('pause closes common favorites', (select count(*)=0 from common_favorites(:B)));
select be('b'); select ok('and for the friend', (select count(*)=0 from common_favorites(:A)));
-- unfriend, by the second one
delete from friendships; select ok('friend gone', (select count(*)=1 from friend_cards));
select ok('old code does not bring back', friend_join(repeat('ab',32)) = :A and (select count(*)=0 from friendships));
select be('a'); select ok('gone for the other too', (select count(*)=1 from friend_cards));
-- expiry
select friend_join(repeat('cd',32)); reset role; update private.friend_pairs set expires_at=now()-interval '1 s'; set role authenticated;
select be('b'); select ok('expired code does not join', friend_join(repeat('cd',32)) is null);
-- cap
select be('c'); select count(friend_join(lpad(to_hex(i),64,'0'))) from generate_series(1,50) i;
select fails('50 waiting codes', $$select friend_join(repeat('ee',32))$$, '54000');
-- anon
select be(''); set role anon;
select fails('anon cards', 'select * from friend_cards', '42501'); select fails('anon friendships','select * from friendships','42501');
select fails('anon join', $$select friend_join(repeat('ab',32))$$, '42501'); select fails('anon favorites', $$select * from common_favorites('00000000-0000-0000-0000-00000000000a')$$,'42501');
-- account deletion
set role authenticated; select be('a'); select friend_join(repeat('0f',32)); select be('b'); select friend_join(repeat('0f',32));
select ok('friends again', (select count(*)=1 from friendships)); select delete_my_account(); reset role;
select ok('deletion erases all', (select count(*)=0 from friendships) and not exists(select 1 from friend_cards where user_id=:B) and not exists (select 1 from private.friend_pairs where :B in (first_user,second_user)));
