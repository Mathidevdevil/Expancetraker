-- ==============================================================================
-- SPENDWISE PER-MONTH BUDGETS MIGRATION (REVERSIBLE ROLLBACK / DOWN)
-- Removes only objects & auto-seeded rows created by 20261202000001_monthly_budgets.sql.
-- Never deletes any user transactions or pre-existing budgets.
-- ==============================================================================

begin;

-- 1. Drop reactive view
drop view if exists public.budget_monthly_status;

-- 2. Delete ONLY migration-seeded 12-month future/current copies
do $$
begin
    if to_regclass('public.budget_migration_backups') is not null then
        delete from public.budgets b
        using public.budget_migration_backups m
        where b.id = m.seeded_budget_id;

        drop table public.budget_migration_backups;
    end if;
end $$;

-- 3. Drop alert log table & index
drop table if exists public.budget_alert_logs cascade;

-- 4. Drop added constraint, index & columns on public.budgets
alter table public.budgets
    drop constraint if exists budgets_user_category_month_start_key;

drop index if exists public.idx_budgets_user_month_start;

alter table public.budgets
    drop column if exists repeat_monthly;

alter table public.budgets
    drop column if exists month_start;

commit;
