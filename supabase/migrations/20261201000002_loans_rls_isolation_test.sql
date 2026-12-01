-- ==============================================================================
-- SPENDWISE LOANS & LOAN_PAYMENTS RLS ISOLATION TEST (ROLLBACK-SAFE)
-- ==============================================================================

begin;

do $$
declare
    user_a uuid := 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
    user_b uuid := 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb';
    loan_a text := 'loan-test-a-' || replace(gen_random_uuid()::text, '-', '');
    pay_a text := 'lpay-test-a-' || replace(gen_random_uuid()::text, '-', '');
    cnt integer;
    blocked boolean;
begin
    perform set_config('request.jwt.claim.sub', user_a::text, true);
    perform set_config('request.jwt.claim.role', 'authenticated', true);
    execute 'set local role authenticated';

    insert into public.loans (
        id, user_id, name, lender, type, principal_paise, interest_rate_bps,
        tenure_months, start_date, emi_amount_paise, emi_due_day
    ) values (
        loan_a, user_a::text, 'Home loan', 'HDFC', 'Home', 100000000, 900,
        240, '2026-01-05', 899726, 5
    );

    insert into public.loan_payments (id, user_id, loan_id, date, amount_paise, kind)
    values (pay_a, user_a::text, loan_a, '2026-02-05', 899726, 'EMI');

    select count(*) into cnt from public.loans where id = loan_a;
    if cnt <> 1 then raise exception 'RLS FAIL: User A cannot read own loan'; end if;

    perform set_config('request.jwt.claim.sub', user_b::text, true);
    perform set_config('request.jwt.claim.role', 'authenticated', true);

    select count(*) into cnt from public.loans where id = loan_a;
    if cnt <> 0 then raise exception 'RLS LEAK: User B read User A loan'; end if;

    select count(*) into cnt from public.loan_payments where id = pay_a;
    if cnt <> 0 then raise exception 'RLS LEAK: User B read User A loan payment'; end if;

    update public.loans set lender = 'Hacked' where id = loan_a;
    get diagnostics cnt = row_count;
    if cnt <> 0 then raise exception 'RLS LEAK: User B updated User A loan'; end if;

    blocked := false;
    begin
        insert into public.loans (
            id, user_id, name, lender, type, principal_paise, interest_rate_bps,
            tenure_months, start_date, emi_amount_paise, emi_due_day
        ) values (
            'loan-spoof', user_a::text, 'Spoof', 'HDFC', 'Personal', 100000, 1000,
            12, '2026-01-05', 8792, 5
        );
    exception when insufficient_privilege then
        blocked := true;
    end;
    if not blocked then raise exception 'RLS LEAK: User B inserted loan claiming User A'; end if;

    raise notice 'ALL LOANS RLS ISOLATION TESTS PASSED!';
end $$;

rollback;
