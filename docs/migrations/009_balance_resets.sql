-- 009_balance_resets.sql
-- Balance resets: the super admin sets fuel left, machine hours left and/or cash on hand
-- to what was counted on site on a date. The app and the Telegram bot then count on from
-- those figures. Past entries, production and profit are not changed.
--  * balance_resets: one row per count. A blank figure means "not counted, keep as is".
--
-- Who can do what:
--  * read:                 everyone assigned to the site (super admin: every site)
--  * add, change, delete:  the super admin only
-- Every add, change and delete is recorded in the change history, and a reset dated on a
-- day whose Telegram report is already posted updates that report.
--
-- Run AFTER 008. The app works before and after this is run. Safe to run more than once.
begin;

create table if not exists public.balance_resets (
  id uuid primary key default gen_random_uuid(),
  site_id uuid not null references public.sites(id),
  date date not null,
  fuel_barrels numeric check (fuel_barrels >= 0),
  machine_hrs numeric check (machine_hrs >= 0),
  cash_etb numeric check (cash_etb >= 0),
  reason text not null check (length(btrim(reason)) > 0),
  created_by uuid not null default auth.uid(),
  created_at timestamptz not null default now(),
  updated_at timestamptz,
  constraint balance_resets_something_counted
    check (fuel_barrels is not null or machine_hrs is not null or cash_etb is not null)
);
create index if not exists balance_resets_site_date on public.balance_resets (site_id, date);

alter table public.balance_resets enable row level security;
revoke all on public.balance_resets from anon;
grant select, insert, update, delete on public.balance_resets to authenticated;

drop policy if exists balance_resets_select on public.balance_resets;
create policy balance_resets_select on public.balance_resets for select to authenticated
  using (public.has_site_access(site_id));
drop policy if exists balance_resets_insert on public.balance_resets;
create policy balance_resets_insert on public.balance_resets for insert to authenticated
  with check (public.can_edit_delete_operational(site_id) and created_by = auth.uid());
drop policy if exists balance_resets_update on public.balance_resets;
create policy balance_resets_update on public.balance_resets for update to authenticated
  using (public.can_edit_delete_operational(site_id))
  with check (public.can_edit_delete_operational(site_id));
drop policy if exists balance_resets_delete on public.balance_resets;
create policy balance_resets_delete on public.balance_resets for delete to authenticated
  using (public.can_edit_delete_operational(site_id));

drop trigger if exists balance_resets_audit on public.balance_resets;
create trigger balance_resets_audit after insert or update or delete on public.balance_resets
  for each row execute function public.write_audit_log();

-- Telegram: a reset also updates a day's report that is already in the channel.
drop trigger if exists telegram_notify_change on public.audit_log;
create trigger telegram_notify_change
  after insert on public.audit_log
  for each row
  when (new.table_name in ('daily_logs', 'transactions',
                           'sack_counts', 'milling_results', 'excavator_logs', 'shaft_samples',
                           'balance_resets'))
  execute function public.telegram_notify_change();

commit;

notify pgrst, 'reload schema';

-- Check: every row must say ok = true.
select 'balance resets are protected' as check_name,
       (select relrowsecurity from pg_class where oid = 'public.balance_resets'::regclass) as ok
union all
select 'people who are not logged in cannot read them',
       not has_table_privilege('anon', 'public.balance_resets', 'select')
union all
select 'only the super admin can add, change or delete',
       (select count(*) from pg_policies
        where schemaname = 'public' and tablename = 'balance_resets'
          and cmd in ('INSERT', 'UPDATE', 'DELETE')
          and coalesce(qual, '') || coalesce(with_check, '') like '%can_edit_delete_operational%') = 3
union all
select 'every add, change and delete is recorded in the history',
       exists (select 1 from pg_trigger where tgname = 'balance_resets_audit'
               and tgrelid = 'public.balance_resets'::regclass)
union all
select 'Telegram reports watch balance resets',
       exists (select 1 from pg_trigger
               where tgname = 'telegram_notify_change' and tgrelid = 'public.audit_log'::regclass
                 and pg_get_triggerdef(oid) like '%balance_resets%');

-- UNDO (only if something goes wrong). This deletes every balance reset:
-- drop table if exists public.balance_resets;
-- drop trigger if exists telegram_notify_change on public.audit_log;
-- create trigger telegram_notify_change after insert on public.audit_log for each row
--   when (new.table_name in ('daily_logs', 'transactions', 'sack_counts', 'milling_results',
--                            'excavator_logs', 'shaft_samples'))
--   execute function public.telegram_notify_change();
