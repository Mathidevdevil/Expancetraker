-- Optional migration: if a public.profiles table exists, add ui_theme and ui_mode text columns
-- so user theme choice syncs across devices while remaining completely non-fatal if absent.
begin;

do $$
begin
    if to_regclass('public.profiles') is not null then
        alter table public.profiles add column if not exists ui_theme text default 'royal_plum';
        alter table public.profiles add column if not exists ui_mode text default 'dark';
    end if;
end $$;

commit;
