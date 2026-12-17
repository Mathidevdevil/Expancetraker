-- ==============================================================================
-- SPENDWISE DATABASE SCHEMA & CONFIGURATION FOR SUPABASE
-- Personal Finance & Travel Tracker (Web + Native Android)
-- ==============================================================================

-- 1. Enable Required Extensions
create extension if not exists "uuid-ossp";
create extension if not exists "pgcrypto";

-- 2. Drop existing tables to cleanly migrate to flexible schema
drop table if exists public.budgets cascade;
drop table if exists public.transactions cascade;
drop table if exists public.trips cascade;
drop table if exists public.categories cascade;

-- 3. Create Categories Table
-- Supports both default slugs ('cat-food') and custom user categories
create table public.categories (
    id text primary key default gen_random_uuid()::text,
    user_id text,
    name text not null,
    type text not null check (type in ('expense', 'income')),
    icon text not null default 'Tag',
    color text not null default '#6366F1',
    is_default boolean not null default false,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- 4. Create Trips Table (Travel Plans)
create table public.trips (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    destination text not null,
    start_date date not null,
    end_date date not null,
    budget numeric(12, 2) not null default 0 check (budget >= 0),
    notes text,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    check (end_date >= start_date)
);

-- 5. Create Transactions Table
create table public.transactions (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    category_id text references public.categories(id) on delete set null,
    trip_id text references public.trips(id) on delete set null,
    type text not null check (type in ('expense', 'income')),
    amount numeric(12, 2) not null check (amount > 0),
    date date not null default current_date,
    note text,
    payment_method text not null default 'upi' check (payment_method in ('cash', 'upi', 'card', 'bank_transfer', 'net_banking')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- 6. Create Budgets Table (Monthly category budgets, never stores spent)
create table public.budgets (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    category_id text references public.categories(id) on delete cascade not null,
    month integer not null check (month between 1 and 12),
    year integer not null check (year between 2000 and 2100),
    month_start date not null default make_date(2026, 1, 1),
    repeat_monthly boolean not null default true,
    amount numeric(12, 2) not null check (amount >= 0),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (user_id, category_id, month, year),
    unique (user_id, category_id, month_start)
);

-- 6b. Monthly Budget Plans Table (One overall monthly limit per user & month)
create table public.monthly_budget_plans (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    month date not null,
    total_amount numeric(14, 2) not null check (total_amount > 0 and total_amount <= 10000000),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (user_id, month)
);

-- 6c. Budget Alert Log Table (once per category per month per threshold)
create table public.budget_alert_logs (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    category_id text references public.categories(id) on delete cascade not null,
    month_start date not null,
    threshold integer not null check (threshold in (80, 100)),
    triggered_at timestamptz not null default now(),
    unique (user_id, category_id, month_start, threshold)
);

-- 7. Indexes for High Performance Queries
create index if not exists idx_categories_user on public.categories(user_id);
create index if not exists idx_transactions_user_date on public.transactions(user_id, date desc);
create index if not exists idx_transactions_category on public.transactions(category_id);
create index if not exists idx_transactions_trip on public.transactions(trip_id);
create index if not exists idx_budgets_user_period on public.budgets(user_id, year, month);
create index if not exists idx_budgets_user_month_start on public.budgets(user_id, month_start);
create index if not exists idx_monthly_budget_plans_user_month on public.monthly_budget_plans(user_id, month);
create index if not exists idx_budget_alert_logs_user_month on public.budget_alert_logs(user_id, month_start);
create index if not exists idx_trips_user on public.trips(user_id);

-- 8. Updated At Trigger Function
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

drop trigger if exists trg_categories_updated_at on public.categories;
create trigger trg_categories_updated_at
    before update on public.categories
    for each row execute function public.handle_updated_at();

drop trigger if exists trg_trips_updated_at on public.trips;
create trigger trg_trips_updated_at
    before update on public.trips
    for each row execute function public.handle_updated_at();

drop trigger if exists trg_transactions_updated_at on public.transactions;
create trigger trg_transactions_updated_at
    before update on public.transactions
    for each row execute function public.handle_updated_at();

drop trigger if exists trg_budgets_updated_at on public.budgets;
create trigger trg_budgets_updated_at
    before update on public.budgets
    for each row execute function public.handle_updated_at();

drop trigger if exists trg_monthly_budget_plans_updated_at on public.monthly_budget_plans;
create trigger trg_monthly_budget_plans_updated_at
    before update on public.monthly_budget_plans
    for each row execute function public.handle_updated_at();

-- 9. Strict Owner-Scoped Row Level Security (RLS)
revoke all on table public.categories from anon;
revoke all on table public.trips from anon;
revoke all on table public.transactions from anon;
revoke all on table public.budgets from anon;

grant select on table public.categories to anon;
grant select, insert, update, delete on table public.categories to authenticated;
grant select, insert, update, delete on table public.trips to authenticated;
grant select, insert, update, delete on table public.transactions to authenticated;
grant select, insert, update, delete on table public.budgets to authenticated;

alter table public.categories enable row level security;
alter table public.trips enable row level security;
alter table public.transactions enable row level security;
alter table public.budgets enable row level security;

create policy "categories_select_own_or_default" on public.categories for select to authenticated
    using ((user_id is null and is_default = true) or (select auth.uid())::text = user_id);
create policy "categories_anon_select_default" on public.categories for select to anon
    using (user_id is null and is_default = true);
create policy "categories_insert_own" on public.categories for insert to authenticated
    with check ((select auth.uid())::text = user_id and is_default = false);
create policy "categories_update_own" on public.categories for update to authenticated
    using ((select auth.uid())::text = user_id and is_default = false)
    with check ((select auth.uid())::text = user_id and is_default = false);
create policy "categories_delete_own" on public.categories for delete to authenticated
    using ((select auth.uid())::text = user_id and is_default = false);

create policy "trips_select_own" on public.trips for select to authenticated using ((select auth.uid())::text = user_id);
create policy "trips_insert_own" on public.trips for insert to authenticated with check ((select auth.uid())::text = user_id);
create policy "trips_update_own" on public.trips for update to authenticated using ((select auth.uid())::text = user_id) with check ((select auth.uid())::text = user_id);
create policy "trips_delete_own" on public.trips for delete to authenticated using ((select auth.uid())::text = user_id);

create policy "transactions_select_own" on public.transactions for select to authenticated using ((select auth.uid())::text = user_id);
create policy "transactions_insert_own" on public.transactions for insert to authenticated with check ((select auth.uid())::text = user_id);
create policy "transactions_update_own" on public.transactions for update to authenticated using ((select auth.uid())::text = user_id) with check ((select auth.uid())::text = user_id);
create policy "transactions_delete_own" on public.transactions for delete to authenticated using ((select auth.uid())::text = user_id);

create policy "budgets_select_own" on public.budgets for select to authenticated using ((select auth.uid())::text = user_id);
create policy "budgets_insert_own" on public.budgets for insert to authenticated with check ((select auth.uid())::text = user_id);
create policy "budgets_update_own" on public.budgets for update to authenticated using ((select auth.uid())::text = user_id) with check ((select auth.uid())::text = user_id);
create policy "budgets_delete_own" on public.budgets for delete to authenticated using ((select auth.uid())::text = user_id);

revoke all on table public.monthly_budget_plans from anon;
grant select, insert, update, delete on table public.monthly_budget_plans to authenticated;
alter table public.monthly_budget_plans enable row level security;

create policy "monthly_budget_plans_select_own" on public.monthly_budget_plans for select to authenticated using ((select auth.uid())::text = user_id);
create policy "monthly_budget_plans_insert_own" on public.monthly_budget_plans for insert to authenticated with check ((select auth.uid())::text = user_id);
create policy "monthly_budget_plans_update_own" on public.monthly_budget_plans for update to authenticated using ((select auth.uid())::text = user_id) with check ((select auth.uid())::text = user_id);
create policy "monthly_budget_plans_delete_own" on public.monthly_budget_plans for delete to authenticated using ((select auth.uid())::text = user_id);

revoke all on table public.budget_alert_logs from anon;
grant select, insert, update, delete on table public.budget_alert_logs to authenticated;
alter table public.budget_alert_logs enable row level security;

create policy "budget_alert_logs_select_own" on public.budget_alert_logs for select to authenticated using ((select auth.uid())::text = user_id);
create policy "budget_alert_logs_insert_own" on public.budget_alert_logs for insert to authenticated with check ((select auth.uid())::text = user_id);
create policy "budget_alert_logs_update_own" on public.budget_alert_logs for update to authenticated using ((select auth.uid())::text = user_id) with check ((select auth.uid())::text = user_id);
create policy "budget_alert_logs_delete_own" on public.budget_alert_logs for delete to authenticated using ((select auth.uid())::text = user_id);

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

-- 10. Direct Seed Global Default Categories (Accessible by all users)
insert into public.categories (id, user_id, name, type, icon, color, is_default) values
    ('cat-food', null, 'Food & Dining', 'expense', 'Utensils', '#EF4444', true),
    ('cat-trans', null, 'Transportation', 'expense', 'Car', '#F59E0B', true),
    ('cat-shop', null, 'Shopping', 'expense', 'ShoppingBag', '#EC4899', true),
    ('cat-ent', null, 'Entertainment', 'expense', 'Film', '#8B5CF6', true),
    ('cat-bills', null, 'Bills & Utilities', 'expense', 'Zap', '#3B82F6', true),
    ('cat-health', null, 'Healthcare', 'expense', 'HeartPulse', '#10B981', true),
    ('cat-travel', null, 'Travel', 'expense', 'Plane', '#06B6D4', true),
    ('cat-groc', null, 'Groceries', 'expense', 'ShoppingCart', '#84CC16', true),
    ('cat-edu', null, 'Education', 'expense', 'GraduationCap', '#6366F1', true),
    ('cat-other-exp', null, 'Other Expense', 'expense', 'MoreHorizontal', '#64748B', true),
    ('cat-sal', null, 'Salary', 'income', 'Briefcase', '#10B981', true),
    ('cat-inv', null, 'Investment', 'income', 'TrendingUp', '#059669', true),
    ('cat-free', null, 'Freelance', 'income', 'Laptop', '#34D399', true),
    ('cat-gift', null, 'Gift / Bonus', 'income', 'Gift', '#2DD4BF', true),
    ('cat-other-inc', null, 'Other Income', 'income', 'PlusCircle', '#14B8A6', true),
    ('cat-loans-emi', null, 'Loans & EMI', 'expense', 'Landmark', '#D4AF6A', true)
on conflict (id) do update set
    name = excluded.name,
    type = excluded.type,
    icon = excluded.icon,
    color = excluded.color,
    is_default = excluded.is_default;

-- 11. Enable Supabase Realtime
alter table public.categories replica identity full;
alter table public.trips replica identity full;
alter table public.transactions replica identity full;
alter table public.budgets replica identity full;

-- Add tables to realtime publication if not already added
do $$
begin
    if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and tablename = 'categories') then
        alter publication supabase_realtime add table public.categories;
    end if;
    if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and tablename = 'trips') then
        alter publication supabase_realtime add table public.trips;
    end if;
    if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and tablename = 'transactions') then
        alter publication supabase_realtime add table public.transactions;
    end if;
    if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and tablename = 'budgets') then
        alter publication supabase_realtime add table public.budgets;
    end if;
end $$;

-- 12. Over-The-Air (OTA) App In-App Updates System
create table if not exists public.app_updates (
    id uuid primary key default gen_random_uuid(),
    version_code integer not null unique,
    version_name text not null,
    apk_url text not null,
    changelog text,
    is_mandatory boolean not null default false,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

alter table public.app_updates enable row level security;
alter table public.app_updates replica identity full;

-- Grant public read access so any installed Android app can check for latest release
grant select on table public.app_updates to anon, authenticated;
create policy "app_updates_public_read" on public.app_updates for select to anon, authenticated using (true);

-- Release v1.0.3 (Inline (+) Category, Edit Date, Activity Edit, Budget Target Edit, Container Borders)
insert into public.app_updates (version_code, version_name, apk_url, changelog, is_mandatory)
values (
    4,
    '1.0.3',
    'https://raw.githubusercontent.com/Mathidevdevil/Expancetraker/main/release/spendwise-v1.0.3.apk',
    '• Inline (+) New Category creation directly in Quick Add modal\n• Custom Date Picker & Edit Date with calendar selector\n• Activity Screen: Edit option for transactions (amount, category, date, notes, payment method)\n• Budgets Screen: Edit option for existing targets with quick increment chips\n• Crisp container borders & contrast optimization for Light and Dark modes',
    false
)
on conflict (version_code) do nothing;

-- 13. Loans & EMI Tracking (Additive, Integer Paise + Owner RLS)
create table if not exists public.loans (
    id text primary key default gen_random_uuid()::text,
    user_id text not null,
    name text not null check (length(trim(name)) between 1 and 100),
    lender text not null default '' check (length(trim(lender)) between 0 and 100),
    type text not null check (type in ('Home', 'Car', 'Personal', 'Education', 'Credit card EMI', 'Gold', 'Other')),
    principal_paise bigint not null check (principal_paise > 0),
    interest_rate_bps integer not null check (interest_rate_bps between 0 and 6000),
    tenure_months integer not null check (tenure_months between 1 and 600),
    start_date date not null,
    emi_amount_paise bigint not null default 0 check (emi_amount_paise >= 0),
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

create index if not exists idx_loans_user on public.loans(user_id);
create index if not exists idx_loan_payments_user_loan on public.loan_payments(user_id, loan_id, date desc);
create index if not exists idx_loan_payments_linked_tx on public.loan_payments(linked_transaction_id);

alter table public.loans enable row level security;
alter table public.loan_payments enable row level security;
grant select, insert, update, delete on table public.loans to authenticated;
grant select, insert, update, delete on table public.loan_payments to authenticated;

create policy "loans_select_own" on public.loans for select to authenticated using ((select auth.uid())::text = user_id);
create policy "loans_insert_own" on public.loans for insert to authenticated with check ((select auth.uid())::text = user_id);
create policy "loans_update_own" on public.loans for update to authenticated using ((select auth.uid())::text = user_id) with check ((select auth.uid())::text = user_id);
create policy "loans_delete_own" on public.loans for delete to authenticated using ((select auth.uid())::text = user_id);

create policy "loan_payments_select_own" on public.loan_payments for select to authenticated using ((select auth.uid())::text = user_id);
create policy "loan_payments_insert_own" on public.loan_payments for insert to authenticated with check ((select auth.uid())::text = user_id);
create policy "loan_payments_update_own" on public.loan_payments for update to authenticated using ((select auth.uid())::text = user_id) with check ((select auth.uid())::text = user_id);
create policy "loan_payments_delete_own" on public.loan_payments for delete to authenticated using ((select auth.uid())::text = user_id);


