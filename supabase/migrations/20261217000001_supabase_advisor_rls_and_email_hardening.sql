-- ==============================================================================
-- SPENDWISE SUPABASE SECURITY ADVISOR HARDENING MIGRATION
-- Addresses common Supabase Security Advisor email/dashboard warnings:
-- 1. Ensures RLS is enabled and direct API grants are revoked on migration
--    backup tables (budget_migration_backups, monthly_budget_plan_migration_backups).
-- 2. If public.profiles exists, ensures RLS is enabled with owner-scoped
--    select / insert / update policies ((select auth.uid())::text = id::text).
-- 3. Ensures public.handle_updated_at() has an immutable search_path = public.
-- ==============================================================================

begin;

-- 1. Lock down internal migration backup tables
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

-- 2. Secure public.profiles if present
do $$
begin
    if to_regclass('public.profiles') is not null then
        revoke all on table public.profiles from anon;
        grant select, insert, update on table public.profiles to authenticated;
        alter table public.profiles enable row level security;

        if not exists (
            select 1 from pg_policies
            where schemaname = 'public' and tablename = 'profiles' and policyname = 'profiles_select_own'
        ) then
            execute $pol$
                create policy "profiles_select_own"
                    on public.profiles for select to authenticated
                    using ((select auth.uid())::text = id::text)
            $pol$;
        end if;

        if not exists (
            select 1 from pg_policies
            where schemaname = 'public' and tablename = 'profiles' and policyname = 'profiles_insert_own'
        ) then
            execute $pol$
                create policy "profiles_insert_own"
                    on public.profiles for insert to authenticated
                    with check ((select auth.uid())::text = id::text)
            $pol$;
        end if;

        if not exists (
            select 1 from pg_policies
            where schemaname = 'public' and tablename = 'profiles' and policyname = 'profiles_update_own'
        ) then
            execute $pol$
                create policy "profiles_update_own"
                    on public.profiles for update to authenticated
                    using ((select auth.uid())::text = id::text)
                    with check ((select auth.uid())::text = id::text)
            $pol$;
        end if;
    end if;
end $$;

-- 3. Harden handle_updated_at() function search_path
create or replace function public.handle_updated_at()
returns trigger
language plpgsql
set search_path = public
as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

commit;
