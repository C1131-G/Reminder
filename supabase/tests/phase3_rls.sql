begin;

select set_config('reminder.test_owner', (select id::text from auth.users limit 1), true);
select set_config('reminder.test_id', gen_random_uuid()::text, true);
select set_config('reminder.test_occurrence', gen_random_uuid()::text, true);
select set_config('reminder.test_media', gen_random_uuid()::text, true);
select set_config('reminder.test_own_insert', gen_random_uuid()::text, true);

insert into public.reminders (id, owner_id, title, kind, start_date, local_time, repeat_rule)
values (current_setting('reminder.test_id')::uuid, current_setting('reminder.test_owner')::uuid,
        'Temporary RLS check', 'CUSTOM', current_date, '08:00', 'ONCE');

insert into public.reminder_occurrences (id, owner_id, reminder_id, due_local, action, occurred_at)
values (current_setting('reminder.test_occurrence')::uuid, current_setting('reminder.test_owner')::uuid,
        current_setting('reminder.test_id')::uuid, localtimestamp, 'COMPLETED', now());
insert into public.media_items (id, owner_id, media_type, title)
values (current_setting('reminder.test_media')::uuid, current_setting('reminder.test_owner')::uuid,
        'MOVIE', 'Temporary media check');
insert into public.suggestion_settings (owner_id)
values (current_setting('reminder.test_owner')::uuid) on conflict do nothing;

update public.reminders set title = 'Newest', updated_at = now() + interval '2 seconds'
where id = current_setting('reminder.test_id')::uuid;
update public.reminders set title = 'Older', updated_at = now() + interval '1 second'
where id = current_setting('reminder.test_id')::uuid;
do $$
begin
  if (select title from public.reminders where id = current_setting('reminder.test_id')::uuid) <> 'Newest' then
    raise exception 'older edit replaced newer edit';
  end if;
end;
$$;

select set_config('request.jwt.claim.sub', current_setting('reminder.test_owner'), true);
set local role authenticated;

insert into public.reminders (id, owner_id, title, kind, start_date, local_time, repeat_rule)
values (current_setting('reminder.test_own_insert')::uuid, current_setting('reminder.test_owner')::uuid,
        'Owner insert check', 'CUSTOM', current_date, '09:00', 'ONCE');
update public.reminders set title = 'Owner update check', updated_at = now() + interval '3 seconds'
where id = current_setting('reminder.test_own_insert')::uuid;

do $$
begin
  if (select title from public.reminders where id = current_setting('reminder.test_own_insert')::uuid) <> 'Owner update check' then
    raise exception 'owner cannot insert and update their reminder';
  end if;
  if (select count(*) from public.reminders where id = current_setting('reminder.test_id')::uuid) <> 1 then
    raise exception 'owner cannot read their reminder';
  end if;
  if (select count(*) from public.reminder_occurrences where id = current_setting('reminder.test_occurrence')::uuid) <> 1 then
    raise exception 'owner cannot read their occurrence';
  end if;
  if (select count(*) from public.media_items where id = current_setting('reminder.test_media')::uuid) <> 1 then
    raise exception 'owner cannot read their media';
  end if;
  if (select count(*) from public.suggestion_settings where owner_id = current_setting('reminder.test_owner')::uuid) <> 1 then
    raise exception 'owner cannot read their settings';
  end if;
end;
$$;

select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000001', true);

do $$
begin
  if (select count(*) from public.reminders where id = current_setting('reminder.test_id')::uuid) <> 0 then
    raise exception 'another account can read this reminder';
  end if;
  if (select count(*) from public.reminder_occurrences where id = current_setting('reminder.test_occurrence')::uuid) <> 0 then
    raise exception 'another account can read this occurrence';
  end if;
  if (select count(*) from public.media_items where id = current_setting('reminder.test_media')::uuid) <> 0 then
    raise exception 'another account can read this media item';
  end if;
  if (select count(*) from public.suggestion_settings where owner_id = current_setting('reminder.test_owner')::uuid) <> 0 then
    raise exception 'another account can read settings';
  end if;
  begin
    insert into public.reminders (id, owner_id, title, kind, start_date, local_time, repeat_rule)
    values (gen_random_uuid(), current_setting('reminder.test_owner')::uuid,
            'Forbidden', 'CUSTOM', current_date, '08:00', 'ONCE');
    raise exception 'another account can insert for owner';
  exception when insufficient_privilege then
    null;
  end;
end;
$$;

rollback;
