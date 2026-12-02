-- ==============================================================================
-- SPENDWISE MONTHLY BUDGET PLANS MIGRATION (REVERSIBLE ROLLBACK / DOWN)
-- Removes only public.monthly_budget_plans and its migration audit records.
-- Never deletes any user budgets or transactions.
-- ==============================================================================

begin;

do $$
begin
    if to_regclass('public.monthly_budget_plan_migration_backups') is not null then
        if to_regclass('public.monthly_budget_plans') is not null then
            delete from public.monthly_budget_plans p
            using public.monthly_budget_plan_migration_backups m
            where p.id = m.seeded_plan_id;
        end if;

        drop table public.monthly_budget_plan_migration_backups;
    end if;
end $$;

drop table if exists public.monthly_budget_plans cascade;

commit;
