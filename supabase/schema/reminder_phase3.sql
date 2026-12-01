create table public.reminders (
  id uuid primary key,
  owner_id uuid not null references auth.users (id) on delete cascade,
  title text not null check (char_length(btrim(title)) between 1 and 240),
  kind text not null check (kind in ('CUSTOM', 'WATCH', 'FRIEND', 'BIRTHDAY')),
  note text not null default '',
  tags text[] not null default '{}',
  start_date date not null,
  local_time time not null,
  repeat_rule text not null check (repeat_rule in ('ONCE', 'DAILY', 'WEEKLY', 'WEEKDAYS', 'MONTHLY', 'YEARLY')),
  weekday_mask integer not null default 0 check (weekday_mask between 0 and 127),
  completed_through date,
  snoozed_until timestamptz,
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  unique (owner_id, id)
);

create index reminders_owner_updated_idx on public.reminders (owner_id, updated_at desc);

create table public.reminder_occurrences (
  id uuid primary key,
  owner_id uuid not null references auth.users (id) on delete cascade,
  reminder_id uuid not null,
  due_local timestamp without time zone not null,
  action text not null check (action in ('COMPLETED', 'SNOOZED', 'MISSED')),
  occurred_at timestamptz not null,
  discussion_note text not null default '',
  updated_at timestamptz not null default now(),
  foreign key (owner_id, reminder_id) references public.reminders (owner_id, id) on delete cascade
);

create index reminder_occurrences_owner_recent_idx on public.reminder_occurrences (owner_id, occurred_at desc);

create table public.media_items (
  id uuid primary key,
  owner_id uuid not null references auth.users (id) on delete cascade,
  media_type text not null check (media_type in ('MOVIE', 'SERIES')),
  title text not null check (char_length(btrim(title)) between 1 and 240),
  tags text[] not null default '{}',
  watched_at timestamptz,
  rating integer check (rating between 1 and 5),
  review_note text not null default '',
  suggestion_cycle integer not null default 0,
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

create index media_items_owner_updated_idx on public.media_items (owner_id, updated_at desc);

create table public.suggestion_settings (
  owner_id uuid primary key references auth.users (id) on delete cascade,
  weekday_time time not null default '19:00',
  weekend_time time not null default '19:00',
  updated_at timestamptz not null default now()
);

alter table public.reminders enable row level security;
alter table public.reminder_occurrences enable row level security;
alter table public.media_items enable row level security;
alter table public.suggestion_settings enable row level security;

revoke all on public.reminders, public.reminder_occurrences, public.media_items, public.suggestion_settings from anon, public;
grant select, insert, update, delete on public.reminders, public.reminder_occurrences, public.media_items, public.suggestion_settings to authenticated;

create policy "owner reads reminders" on public.reminders for select to authenticated using ((select auth.uid()) = owner_id);
create policy "owner adds reminders" on public.reminders for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy "owner updates reminders" on public.reminders for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy "owner deletes reminders" on public.reminders for delete to authenticated using ((select auth.uid()) = owner_id);

create policy "owner reads occurrences" on public.reminder_occurrences for select to authenticated using ((select auth.uid()) = owner_id);
create policy "owner adds occurrences" on public.reminder_occurrences for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy "owner updates occurrences" on public.reminder_occurrences for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy "owner deletes occurrences" on public.reminder_occurrences for delete to authenticated using ((select auth.uid()) = owner_id);

create policy "owner reads media" on public.media_items for select to authenticated using ((select auth.uid()) = owner_id);
create policy "owner adds media" on public.media_items for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy "owner updates media" on public.media_items for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy "owner deletes media" on public.media_items for delete to authenticated using ((select auth.uid()) = owner_id);

create policy "owner reads settings" on public.suggestion_settings for select to authenticated using ((select auth.uid()) = owner_id);
create policy "owner adds settings" on public.suggestion_settings for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy "owner updates settings" on public.suggestion_settings for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy "owner deletes settings" on public.suggestion_settings for delete to authenticated using ((select auth.uid()) = owner_id);

create schema reminder_internal;
revoke all on schema reminder_internal from public, anon, authenticated;

create function reminder_internal.keep_newer_row() returns trigger
language plpgsql set search_path = pg_catalog, reminder_internal as $$
begin
  if new.updated_at < old.updated_at then
    return old;
  end if;
  return new;
end;
$$;

create trigger reminders_keep_newer before update on public.reminders
for each row execute function reminder_internal.keep_newer_row();
create trigger occurrences_keep_newer before update on public.reminder_occurrences
for each row execute function reminder_internal.keep_newer_row();
create trigger media_keep_newer before update on public.media_items
for each row execute function reminder_internal.keep_newer_row();
create trigger settings_keep_newer before update on public.suggestion_settings
for each row execute function reminder_internal.keep_newer_row();
