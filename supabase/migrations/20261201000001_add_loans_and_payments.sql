-- ==============================================================================
-- SPENDWISE LOANS & EMI FEATURE MIGRATION
-- Additive only: adds default expense category 'cat-loans-emi' plus new tables
-- public.loans and public.loan_payments with strict owner RLS & Realtime.
-- Money amounts stored strictly as integer paise (bigint).
-- ==============================================================================

begin;

-- 1. Seed canonical default category "Loans & EMI"
insert into public.categories (id, user_id, name, type, icon, color, is_default)
values ('cat-loans-emi', null, 'Loans & EMI', 'expense', 'Landmark', '#D4AF6A', true)
on conflict (id) do update set
    name = excluded.name,
    type = excluded.type,
    icon = excluded.icon,
    color = excluded.color,
    is_default = excluded.is_default;

-- 2. Create public.loans table
create table if not exists public.loans (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    name text not null check (length(trim(name)) between 1 and 100),
    lender text not null check (length(trim(lender)) between 1 and 100),
    type text not null check (type in ('Home', 'Car', 'Personal', 'Education', 'Credit card EMI', 'Gold', 'Other')),
    principal_paise bigint not null check (principal_paise > 0),
    interest_rate_bps integer not null check (interest_rate_bps between 0 and 6000),
    tenure_months integer not null check (tenure_months between 1 and 600),
    start_date date not null,
    emi_amount_paise bigint not null check (emi_amount_paise > 0),
    is_custom_emi boolean not null default false,
    emi_due_day integer not null check (emi_due_day between 1 and 31),
    payment_method text not null default 'bank_transfer' check (payment_method in ('cash', 'upi', 'card', 'bank_transfer', 'net_banking')),
    status text not null default 'Active' check (status in ('Active', 'Closed')),
    reminder_enabled boolean not null default false,
    auto_mark_paid boolean not null default false,
    rate_changes_json text,
    notes text check (length(coalesce(notes, '')) <= 500),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- 3. Create public.loan_payments table
create table if not exists public.loan_payments (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    loan_id text not null references public.loans(id) on delete cascade,
    date date not null,
    amount_paise bigint not null check (amount_paise > 0),
    kind text not null check (kind in ('EMI', 'Part-payment', 'Foreclosure')),
    part_payment_mode text check (part_payment_mode in ('reduce_tenure', 'reduce_emi') or part_payment_mode is null),
    linked_transaction_id text references public.transactions(id) on delete set null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- 4. Indexes
create index if not exists idx_loans_user on public.loans(user_id);
create index if not exists idx_loan_payments_user_loan on public.loan_payments(user_id, loan_id, date desc);
create index if not exists idx_loan_payments_linked_tx on public.loan_payments(linked_transaction_id);

-- 5. Updated-at triggers
drop trigger if exists trg_loans_updated_at on public.loans;
create trigger trg_loans_updated_at
    before update on public.loans
    for each row execute function public.handle_updated_at();

drop trigger if exists trg_loan_payments_updated_at on public.loan_payments;
create trigger trg_loan_payments_updated_at
    before update on public.loan_payments
    for each row execute function public.handle_updated_at();

-- 6. Permissions & Row Level Security
revoke all on table public.loans from anon;
revoke all on table public.loan_payments from anon;
grant select, insert, update, delete on table public.loans to authenticated;
grant select, insert, update, delete on table public.loan_payments to authenticated;

alter table public.loans enable row level security;
alter table public.loan_payments enable row level security;

drop policy if exists "loans_select_own" on public.loans;
create policy "loans_select_own" on public.loans for select to authenticated
    using ((select auth.uid())::text = user_id);

drop policy if exists "loans_insert_own" on public.loans;
create policy "loans_insert_own" on public.loans for insert to authenticated
    with check ((select auth.uid())::text = user_id);

drop policy if exists "loans_update_own" on public.loans;
create policy "loans_update_own" on public.loans for update to authenticated
    using ((select auth.uid())::text = user_id)
    with check ((select auth.uid())::text = user_id);

drop policy if exists "loans_delete_own" on public.loans;
create policy "loans_delete_own" on public.loans for delete to authenticated
    using ((select auth.uid())::text = user_id);

drop policy if exists "loan_payments_select_own" on public.loan_payments;
create policy "loan_payments_select_own" on public.loan_payments for select to authenticated
    using ((select auth.uid())::text = user_id);

drop policy if exists "loan_payments_insert_own" on public.loan_payments;
create policy "loan_payments_insert_own" on public.loan_payments for insert to authenticated
    with check ((select auth.uid())::text = user_id);

drop policy if exists "loan_payments_update_own" on public.loan_payments;
create policy "loan_payments_update_own" on public.loan_payments for update to authenticated
    using ((select auth.uid())::text = user_id)
    with check ((select auth.uid())::text = user_id);

drop policy if exists "loan_payments_delete_own" on public.loan_payments;
create policy "loan_payments_delete_own" on public.loan_payments for delete to authenticated
    using ((select auth.uid())::text = user_id);

-- 7. Realtime publication
alter table public.loans replica identity full;
alter table public.loan_payments replica identity full;

do $$
begin
    if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and tablename = 'loans') then
        alter publication supabase_realtime add table public.loans;
    end if;
    if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and tablename = 'loan_payments') then
        alter publication supabase_realtime add table public.loan_payments;
    end if;
end $$;

commit;
