-- ==============================================================================
-- SPENDWISE MONTHLY BUDGET PLANS MIGRATION (UP)
-- 1. Creates public.monthly_budget_plans (one planned monthly total per user/month)
--    with unique (user_id, month) and strict owner-scoped RLS.
-- 2. Keeps public.budgets unchanged.
-- 3. Non-destructively backfills a monthly plan row for every existing (user_id, month_start)
--    in public.budgets where total_amount = SUM(amount) > 0, recording seeded IDs
--    for clean reversible rollback.
-- ==============================================================================

begin;

create table if not exists public.monthly_budget_plans (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    month date not null,
    total_amount numeric(14, 2) not null check (total_amount > 0 and total_amount <= 10000000),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (user_id, month)
);

create index if not exists idx_monthly_budget_plans_user_month
    on public.monthly_budget_plans(user_id, month);

drop trigger if exists trg_monthly_budget_plans_updated_at on public.monthly_budget_plans;
create trigger trg_monthly_budget_plans_updated_at
    before update on public.monthly_budget_plans
    for each row execute function public.handle_updated_at();

revoke all on table public.monthly_budget_plans from anon;
grant select, insert, update, delete on table public.monthly_budget_plans to authenticated;

alter table public.monthly_budget_plans enable row level security;

drop policy if exists "monthly_budget_plans_select_own" on public.monthly_budget_plans;
create policy "monthly_budget_plans_select_own" on public.monthly_budget_plans
    for select to authenticated using ((select auth.uid())::text = user_id);

drop policy if exists "monthly_budget_plans_insert_own" on public.monthly_budget_plans;
create policy "monthly_budget_plans_insert_own" on public.monthly_budget_plans
    for insert to authenticated with check ((select auth.uid())::text = user_id);

drop policy if exists "monthly_budget_plans_update_own" on public.monthly_budget_plans;
create policy "monthly_budget_plans_update_own" on public.monthly_budget_plans
    for update to authenticated
    using ((select auth.uid())::text = user_id)
    with check ((select auth.uid())::text = user_id);

drop policy if exists "monthly_budget_plans_delete_own" on public.monthly_budget_plans;
create policy "monthly_budget_plans_delete_own" on public.monthly_budget_plans
    for delete to authenticated using ((select auth.uid())::text = user_id);

-- Reversible audit backup for migration-seeded plan rows
create table if not exists public.monthly_budget_plan_migration_backups (
    seeded_plan_id text primary key,
    created_at timestamptz not null default now()
);

do $$
declare
    src record;
    seeded_id text;
begin
    for src in
        select
            b.user_id,
            coalesce(b.month_start, make_date(b.year, b.month, 1)) as month_first_day,
            least(10000000::numeric(14, 2), round(sum(b.amount)::numeric, 2)) as total_amt
        from public.budgets b
        group by b.user_id, coalesce(b.month_start, make_date(b.year, b.month, 1))
        having sum(b.amount) > 0
    loop
        if not exists (
            select 1 from public.monthly_budget_plans p
            where p.user_id = src.user_id
              and p.month = src.month_first_day
        ) then
            seeded_id := gen_random_uuid()::text;
            insert into public.monthly_budget_plans (id, user_id, month, total_amount)
            values (seeded_id, src.user_id, src.month_first_day, src.total_amt)
            on conflict (user_id, month) do nothing;

            if found then
                insert into public.monthly_budget_plan_migration_backups (seeded_plan_id)
                values (seeded_id)
                on conflict (seeded_plan_id) do nothing;
            end if;
        end if;
    end loop;
end $$;

commit;
