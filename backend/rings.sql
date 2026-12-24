-- Apply after leaderboard.sql. Both clients share the one-use round ticket.
-- The original table and scoring functions stay available to version 1.0.
begin;
create table if not exists range_private.ring_best (
  player bytea not null,
  tag text not null,
  nickname text not null check (nickname collate "C" ~ '^[A-Za-z0-9一-鿿_-]{1,8}$'),
  mode integer not null check (mode in (0,1)),
  points integer not null check (points between 1 and 9480),
  achieved timestamptz not null,
  primary key (player,mode)
);
alter table range_private.ring_best add column if not exists accuracy integer
  not null default 0 check (accuracy between 0 and 10000);
create index if not exists ring_rank on range_private.ring_best(mode,points desc,accuracy desc,achieved);
alter table range_private.ring_best enable row level security;
revoke all on range_private.ring_best from public, anon, authenticated;

create or replace function public.range_ring_name(who uuid, nickname text)
returns boolean language plpgsql security definer set search_path='' as $$
begin
  if who is null or nickname is null or nickname collate "C" !~ '^[A-Za-z0-9一-鿿_-]{1,8}$'
    then raise exception 'invalid name'; end if;
  update range_private.ring_best as b set nickname=$2
    where b.player=sha256(convert_to(who::text,'UTF8')) and b.nickname<>$2;
  return true;
end;
$$;

create or replace function public.range_ring_finish(who uuid, kind integer, ticket uuid,
    nickname text, tally integer[], fired integer)
returns boolean language plpgsql security definer set search_path='' as $$
declare
  pid bytea := sha256(convert_to(who::text,'UTF8'));
  weights constant integer[] := array[1,2,4,6,10,5,8,12,15];
  total integer := 0;
  hits integer := 0;
  score integer := 0;
  pct integer := 0;
begin
  if kind is null or kind not in (0,1) or who is null or ticket is null
     or fired is null or fired not between 0 and 316*(kind+1)
     or tally is null or cardinality(tally)<>10 or array_ndims(tally)<>1 or array_lower(tally,1)<>1
     -- Four lanes, at most four expiries per lane before the 30 s horn.
     or tally[10] is null or tally[10] not between 0 and 16
  then raise exception 'invalid round'; end if;
  for i in 1..9 loop
    if tally[i] is null or tally[i]<0 or tally[i]>fired then raise exception 'invalid count'; end if;
    hits := hits+tally[i];
    total := total+weights[i]*tally[i];
  end loop;
  if hits>fired then raise exception 'too many hits'; end if;
  if hits+tally[10]<16 then raise exception 'incomplete lane history'; end if;
  delete from range_private.challenge
    where player=pid and mode=kind and token=ticket
    and opened between now()-interval '120 seconds' and now()-interval '29 seconds';
  if not found then raise exception 'round expired or not complete'; end if;
  perform public.range_ring_name(who,nickname);
  if hits>0 then
    score := greatest(0,(total*hits+fired/2)/fired - 10*tally[10]);
    pct := (10000*hits+fired/2)/fired;
  end if;
  if score>0 then
    insert into range_private.ring_best as prev(player,tag,nickname,mode,points,accuracy,achieved)
    values(pid,upper(left(who::text,8)),nickname,kind,score,pct,now())
    on conflict(player,mode) do update set points=excluded.points,accuracy=excluded.accuracy,
      achieved=excluded.achieved,nickname=excluded.nickname
      where (prev.points,prev.accuracy)<(excluded.points,excluded.accuracy);
  end if;
  return true;
end;
$$;

create or replace function public.range_rank_top(kind integer)
returns table(tag text,nickname text,points integer,accuracy integer) language sql stable security definer set search_path='' as $$
  select b.tag,b.nickname,b.points,b.accuracy from range_private.ring_best b
   where b.mode=kind order by b.points desc,b.accuracy desc,b.achieved asc,b.tag asc limit 5;
$$;
revoke all on function public.range_ring_name(uuid,text),
  public.range_ring_finish(uuid,integer,uuid,text,integer[],integer),
  public.range_rank_top(integer) from public, authenticated;
grant execute on function public.range_ring_name(uuid,text),
  public.range_ring_finish(uuid,integer,uuid,text,integer[],integer),
  public.range_rank_top(integer) to anon;
commit;
