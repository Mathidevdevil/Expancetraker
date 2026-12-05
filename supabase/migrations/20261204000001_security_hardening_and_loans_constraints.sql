-- ==============================================================================
-- SPENDWISE SECURITY HARDENING & SIMPLIFIED LOANS CONSTRAINTS MIGRATION
-- 1. Revokes privileges and enables RLS on internal migration backup tables
--    (budget_migration_backups, monthly_budget_plan_migration_backups) so they
--    are not exposed via PostgREST in public schema.
-- 2. Relaxes public.loans lender & emi_amount_paise CHECK constraints to align
--    with simplified Loan Tracker (optional lender, emi_amount_paise >= 0).
-- ==============================================================================

begin;

-- 1. Lock down internal migration backup tables in public schema
do $$
begin
    if to_regclass('public.budget_migration_backups') is not null then
        revoke all on table public.budget_migration_backups from anon, authenticated;
        alter table public.budget_migration_backups enable row level security;
    end if;

    if to_regclass('public.monthly_budget_plan_migration_backups') is not null then
        revoke all on table public.monthly_budget_plan_migration_backups from anon, authenticated;
        alter table public.monthly_budget_plan_migration_backups enable row level security;
    end if;
end $$;

-- 2. Relax public.loans constraints for simplified Loan Tracker
do $$
declare
    c record;
begin
    if to_regclass('public.loans') is not null then
        for c in
            select conname
            from pg_constraint
            where conrelid = 'public.loans'::regclass
              and contype = 'c'
              and (
                  pg_get_constraintdef(oid) ilike '%lender%'
                  or pg_get_constraintdef(oid) ilike '%emi_amount_paise%'
              )
        loop
            execute format('alter table public.loans drop constraint if exists %I', c.conname);
        end loop;

        alter table public.loans alter column lender set default '';
        alter table public.loans alter column emi_amount_paise set default 0;

        alter table public.loans
            add constraint loans_lender_length_check
            check (length(trim(coalesce(lender, ''))) between 0 and 100);

        alter table public.loans
            add constraint loans_emi_amount_paise_nonneg_check
            check (emi_amount_paise >= 0);
    end if;
end $$;

commit;
