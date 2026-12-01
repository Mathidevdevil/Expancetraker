-- ==============================================================================
-- SPENDWISE PER-MONTH BUDGETS MIGRATION (UP)
-- 1. Adds month_start (date, YYYY-MM-01) and repeat_monthly (boolean, default true)
--    to public.budgets with unique (user_id, category_id, month_start).
-- 2. Non-destructively ensures current IST month + next 11 months exist for all
--    existing budgets (recording auto-seeded copy IDs for clean rollback).
-- 3. Adds public.budget_alert_logs (once per threshold per category per month)
--    with strict owner RLS.
-- 4. Adds reactive public.budget_monthly_status view (never stores spent).
-- ==============================================================================

begin;

-- 1. Extend public.budgets non-destructively
alter table public.budgets
    add column if not exists month_start date;

alter table public.budgets
    add column if not exists repeat_monthly boolean not null default true;

-- Backfill month_start for existing rows using IST current month if year/month missing
update public.budgets
set month_start = make_date(
    coalesce(year, extract(year from (now() at time zone 'Asia/Kolkata'))::integer),
    coalesce(month, extract(month from (now() at time zone 'Asia/Kolkata'))::integer),
    1
)
where month_start is null;

alter table public.budgets
    alter column month_start set not null;

-- Keep unique constraint on (user_id, category_id, month_start)
do $$
begin
    if not exists (
        select 1 from pg_constraint
        where conname = 'budgets_user_category_month_start_key'
          and conrelid = 'public.budgets'::regclass
    ) then
        alter table public.budgets
            add constraint budgets_user_category_month_start_key
            unique (user_id, category_id, month_start);
    end if;
end $$;

create index if not exists idx_budgets_user_month_start
    on public.budgets(user_id, month_start);

-- 2. Migration audit table so rollback deletes ONLY migration-seeded rows
create table if not exists public.budget_migration_backups (
    seeded_budget_id text primary key,
    source_budget_id text not null,
    created_at timestamptz not null default now()
);

-- Assign existing budgets to current IST month (copying if missing) + next 11 months
do $$
declare
    cur_ist_month date := date_trunc('month', now() at time zone 'Asia/Kolkata')::date;
    src record;
    offset_m integer;
    target_month_start date;
    target_id text;
begin
    for src in
        select distinct on (user_id, category_id)
            id, user_id, category_id, amount, coalesce(repeat_monthly, true) as repeat_monthly
        from public.budgets
        order by user_id, category_id, month_start desc, updated_at desc
    loop
        for offset_m in 0..11 loop
            target_month_start := (cur_ist_month + make_interval(months => offset_m))::date;
            if not exists (
                select 1 from public.budgets b
                where b.user_id = src.user_id
                  and b.category_id = src.category_id
                  and b.month_start = target_month_start
            ) then
                target_id := gen_random_uuid()::text;
                insert into public.budgets (
                    id, user_id, category_id, month, year, month_start, repeat_monthly, amount
                ) values (
                    target_id,
                    src.user_id,
                    src.category_id,
                    extract(month from target_month_start)::integer,
                    extract(year from target_month_start)::integer,
                    target_month_start,
                    src.repeat_monthly,
                    src.amount
                )
                on conflict (user_id, category_id, month_start) do nothing;

                if found then
                    insert into public.budget_migration_backups (seeded_budget_id, source_budget_id)
                    values (target_id, src.id)
                    on conflict (seeded_budget_id) do nothing;
                end if;
            end if;
        end loop;
    end loop;
end $$;

-- 3. Per-month per-category threshold alert log (fires once at 80 and once at 100 per month)
create table if not exists public.budget_alert_logs (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    category_id text references public.categories(id) on delete cascade not null,
    month_start date not null,
    threshold integer not null check (threshold in (80, 100)),
    triggered_at timestamptz not null default now(),
    unique (user_id, category_id, month_start, threshold)
);

create index if not exists idx_budget_alert_logs_user_month
    on public.budget_alert_logs(user_id, month_start);

revoke all on table public.budget_alert_logs from anon;
grant select, insert, update, delete on table public.budget_alert_logs to authenticated;
alter table public.budget_alert_logs enable row level security;

drop policy if exists "budget_alert_logs_select_own" on public.budget_alert_logs;
drop policy if exists "budget_alert_logs_insert_own" on public.budget_alert_logs;
drop policy if exists "budget_alert_logs_update_own" on public.budget_alert_logs;
drop policy if exists "budget_alert_logs_delete_own" on public.budget_alert_logs;

create policy "budget_alert_logs_select_own" on public.budget_alert_logs
    for select to authenticated using ((select auth.uid())::text = user_id);
create policy "budget_alert_logs_insert_own" on public.budget_alert_logs
    for insert to authenticated with check ((select auth.uid())::text = user_id);
create policy "budget_alert_logs_update_own" on public.budget_alert_logs
    for update to authenticated using ((select auth.uid())::text = user_id)
    with check ((select auth.uid())::text = user_id);
create policy "budget_alert_logs_delete_own" on public.budget_alert_logs
    for delete to authenticated using ((select auth.uid())::text = user_id);

-- 4. Reactive read view for monthly budget usage (never stores spent)
drop view if exists public.budget_monthly_status;
create view public.budget_monthly_status
with (security_invoker = true) as
select
    b.id,
    b.user_id,
    b.category_id,
    b.month,
    b.year,
    b.month_start,
    b.repeat_monthly,
    b.amount as limit_amount,
    coalesce(sum(t.amount), 0)::numeric(12, 2) as spent_amount,
    (b.amount - coalesce(sum(t.amount), 0))::numeric(12, 2) as remaining_amount,
    case
        when b.amount > 0 then round((coalesce(sum(t.amount), 0) / b.amount) * 100.0, 2)
        else 0
    end as percent_used
from public.budgets b
left join public.transactions t
    on t.user_id = b.user_id
   and t.category_id = b.category_id
   and lower(trim(t.type)) = 'expense'
   and date_trunc('month', t.date::timestamp)::date = b.month_start
group by b.id, b.user_id, b.category_id, b.month, b.year, b.month_start, b.repeat_monthly, b.amount;

grant select on public.budget_monthly_status to authenticated;

do $$
begin
    if not exists (
        select 1 from pg_publication_tables
        where pubname = 'supabase_realtime' and tablename = 'budget_alert_logs'
    ) then
        alter table public.budget_alert_logs replica identity full;
        alter publication supabase_realtime add table public.budget_alert_logs;
    end if;
end $$;

commit;
