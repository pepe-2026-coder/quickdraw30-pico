-- Apply after leaderboard.sql. Both clients share the one-use round ticket.
-- The original table and scoring functions stay available to version 1.0.
begin;

-- Only numeric style IDs cross the write API. Keep this list in the exact
-- same order as CallSigns.kt, including when adding to it in the future.
create or replace function range_private.call_sign(id integer)
returns text language sql immutable strict set search_path='' as $$
  select case when id between 0 and 6399 then
    (array[
        '疾风猎鹰', '极光白狼', '星海飞鱼', '雪原银狐', '长空雨燕', '松林黑熊', '远山云豹', '深海蓝鲸',
        '赤焰火狐', '晨曦云雀', '雷霆雄狮', '月影山猫', '青松白鹤', '流星飞马', '碧空海燕', '北极雪鸮',
        '暗夜猎隼', '晴空飞鹰', '林间小鹿', '银翼猎豹', '逐日金雕', '暮色夜鹰', '星河飞龙', '云端天马',
        '山谷岩羊', '风暴海豚', '雪山白虎', '海岛白鸥', '霜林白兔', '苍穹游隼', '晨雾灰狼', '冰川企鹅',
        '晚霞朱鹮', '天际飞鹤', '风林赤狐', '落日金乌', '云岭山鹰', '浪花海狮', '绿野松鼠', '竹林熊猫',
        '星辰白马', '长风猎犬', '极地白熊', '蓝天雨燕', '丛林黑豹', '金色狮鹫', '碧海白帆', '星空灯塔',
        '北辰流光', '长夜星火', '赤色彗星', '雪域晨星', '荒原疾风', '云海飞舟', '晴天霹雳', '远航星舰',
        '云霄飞翼', '山间清泉', '银色闪电', '晨光飞羽', '苍山飞雪', '月下流星', '银河信使', '破晓微光'
    ])[1+id/100] || lpad((id%100)::text,2,'0')
  end;
$$;

create table if not exists range_private.ring_best (
  player bytea not null,
  tag text not null,
  nickname text not null,
  mode integer not null check (mode in (0,1)),
  points integer not null check (points between 1 and 9480),
  achieved timestamptz not null,
  primary key (player,mode)
);
alter table range_private.ring_best add column if not exists accuracy integer
  not null default 0 check (accuracy between 0 and 10000);
-- The same installation has one name across modes. Migrate old rows only
-- once. The score, accuracy, tag and achievement time stay intact.
alter table range_private.ring_best add column if not exists alias_id integer;
with old as (
  select player,mode,(get_byte(decode(tag,'hex'),0)*256 + get_byte(decode(tag,'hex'),1)) % 6400 as id
  from range_private.ring_best where alias_id is null
)
update range_private.ring_best b
  set alias_id=old.id, nickname=range_private.call_sign(old.id)
  from old where b.player=old.player and b.mode=old.mode;
alter table range_private.ring_best alter column alias_id set not null;
do $$
begin
  if not exists (select 1 from pg_constraint where conrelid='range_private.ring_best'::regclass
                 and conname='ring_best_call_sign') then
    alter table range_private.ring_best add constraint ring_best_call_sign
      check (alias_id between 0 and 6399 and nickname=range_private.call_sign(alias_id));
  end if;
end;
$$;
create index if not exists ring_rank on range_private.ring_best(mode,points desc,accuracy desc,achieved);
alter table range_private.ring_best enable row level security;
revoke all on range_private.ring_best from public, anon, authenticated;

-- Retire both previous free-text overloads in the same transaction.
drop function if exists public.range_ring_finish(uuid,integer,uuid,text,integer[],integer);
drop function if exists public.range_ring_name(uuid,text);

create or replace function public.range_ring_name(who uuid, call_id integer)
returns boolean language plpgsql security definer set search_path='' as $$
declare
  label text := range_private.call_sign(call_id);
begin
  if who is null or label is null then raise exception 'invalid call sign'; end if;
  update range_private.ring_best as b set alias_id=call_id, nickname=label
    where b.player=sha256(convert_to(who::text,'UTF8')) and b.alias_id<>call_id;
  return true;
end;
$$;

create or replace function public.range_ring_finish(who uuid, kind integer, ticket uuid,
    call_id integer, tally integer[], fired integer)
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
     or call_id is null or call_id not between 0 and 6399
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
  perform public.range_ring_name(who,call_id);
  if hits>0 then
    score := greatest(0,(total*hits+fired/2)/fired - 10*tally[10]);
    pct := (10000*hits+fired/2)/fired;
  end if;
  if score>0 then
    insert into range_private.ring_best as prev(player,tag,alias_id,nickname,mode,points,accuracy,achieved)
    values(pid,upper(left(who::text,8)),call_id,range_private.call_sign(call_id),kind,score,pct,now())
    on conflict(player,mode) do update set points=excluded.points,accuracy=excluded.accuracy,
      achieved=excluded.achieved,alias_id=excluded.alias_id,nickname=excluded.nickname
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
revoke all on function public.range_ring_name(uuid,integer),
  public.range_ring_finish(uuid,integer,uuid,integer,integer[],integer),
  public.range_rank_top(integer) from public, authenticated;
grant execute on function public.range_ring_name(uuid,integer),
  public.range_ring_finish(uuid,integer,uuid,integer,integer[],integer),
  public.range_rank_top(integer) to anon;
commit;
