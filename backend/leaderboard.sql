-- Run once on an empty Supabase project. APKs use only the publishable key.
begin;
create schema if not exists range_private;
revoke all on schema range_private from public, anon, authenticated;

create table if not exists range_private.challenge (
  player bytea primary key,
  mode integer not null check (mode in (0,1)),
  token uuid not null,
  opened timestamptz not null
);
create index if not exists challenge_time on range_private.challenge(opened);

create table if not exists range_private.best (
  player bytea not null,
  tag text not null,
  mode integer not null check (mode in (0,1)),
  hits integer not null check (hits > 0),
  achieved timestamptz not null,
  primary key (player,mode)
);
create index if not exists leaders on range_private.best(mode,hits desc,achieved);
alter table range_private.challenge enable row level security;
alter table range_private.best enable row level security;
revoke all on all tables in schema range_private from public, anon, authenticated;

create or replace function public.range_open(who uuid, kind integer)
returns uuid language plpgsql security definer set search_path='' as $$
declare
  issued uuid := gen_random_uuid();
  pid bytea := sha256(convert_to(who::text,'UTF8'));
begin
  if kind is null or kind not in (0,1) or who is null then raise exception 'invalid request'; end if;
  delete from range_private.challenge where opened < now()-interval '10 minutes';
  insert into range_private.challenge as prev (player,mode,token,opened)
    values(pid,kind,issued,now())
    on conflict (player) do update set mode=kind,token=issued,opened=now()
    where prev.opened < now()-interval '4 seconds';
  if not found then raise exception 'too soon'; end if;
  return issued;
end;
$$;

create or replace function public.range_finish(who uuid, kind integer, ticket uuid, points integer, fired integer)
returns boolean language plpgsql security definer set search_path='' as $$
declare
  pid bytea := sha256(convert_to(who::text,'UTF8'));
begin
  if kind is null or kind not in (0,1) or who is null or ticket is null
    or points is null or fired is null or points<0 or fired<points or fired>316*(kind+1)
  then raise exception 'invalid result'; end if;
  delete from range_private.challenge
  where player=pid and mode=kind and token=ticket
    and opened between now()-interval '120 seconds' and now()-interval '29 seconds';
  if not found then raise exception 'round expired or not complete'; end if;
  if points>0 then
    insert into range_private.best as prev (player,tag,mode,hits,achieved)
    values(pid,upper(left(who::text,8)),kind,points,now())
    on conflict(player,mode) do update set hits=points,achieved=now()
    where prev.hits<points;
  end if;
  return true;
end;
$$;

create or replace function public.range_top(kind integer)
returns table(tag text,hits integer) language sql stable security definer set search_path='' as $$
  select b.tag,b.hits from range_private.best b
  where b.mode=kind order by b.hits desc,b.achieved asc limit 5;
$$;
revoke all on function public.range_open(uuid,integer), public.range_finish(uuid,integer,uuid,integer,integer), public.range_top(integer) from public, authenticated;
grant execute on function public.range_open(uuid,integer), public.range_finish(uuid,integer,uuid,integer,integer), public.range_top(integer) to anon;
commit;
