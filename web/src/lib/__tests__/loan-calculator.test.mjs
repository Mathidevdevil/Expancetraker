import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';
import vm from 'node:vm';

const require = createRequire(import.meta.url);
const ts = require(path.resolve('web/node_modules/typescript'));

const code = fs.readFileSync(path.resolve('web/src/lib/loan-calculator.ts'), 'utf8');
const js = ts.transpileModule(code, {
  compilerOptions: {
    module: ts.ModuleKind.CommonJS,
    target: ts.ScriptTarget.ES2020,
    esModuleInterop: true,
  },
}).outputText;
const mod = { exports: {} };
vm.runInNewContext(js, { module: mod, exports: mod.exports, console }, { filename: 'loan-calculator.js' });

const {
  calculateEmiPaise,
  calculateLoanSummary,
  calculateSimpleLoanSummary,
  dueDateForInstallment,
  previewPartPayment,
  formatInrPaise,
  formatLoanDate,
} = mod.exports;

// 1. EMI checkpoints
const emi10L = calculateEmiPaise(10_00_000_00, 900, 240);
assert.ok(Math.abs(emi10L / 100 - 8997) <= 2, `Expected ~₹8,997, got ₹${emi10L / 100}`);

const emi5L = calculateEmiPaise(5_00_000_00, 1200, 12);
assert.ok(Math.abs(emi5L / 100 - 44424) <= 2, `Expected ~₹44,424, got ₹${emi5L / 100}`);

const zeroRate = calculateEmiPaise(1_20_000_00, 0, 12);
assert.equal(zeroRate, 10_000_00);

// 2. Schedule closing = 0, principal sum = principal, interest >= 0
const loan10L = {
  id: 'loan-1',
  principal_paise: 10_00_000_00,
  interest_rate_bps: 900,
  tenure_months: 240,
  start_date: '2026-01-05',
  emi_amount_paise: emi10L,
  is_custom_emi: false,
  emi_due_day: 5,
  status: 'Active',
};
const summary10L = calculateLoanSummary(loan10L, [], '2026-01-10');
assert.equal(summary10L.schedule.length, 240);
assert.equal(summary10L.schedule[239].closingBalancePaise, 0);
const sumPrincipals = summary10L.schedule.reduce((s, r) => s + r.principalPaise, 0);
assert.equal(sumPrincipals, loan10L.principal_paise);
assert.ok(summary10L.schedule.every((r) => r.interestPaise >= 0));

// 3. Part-payment reduce_tenure & reduce_emi
const carLoan = {
  id: 'loan-2',
  principal_paise: 5_00_000_00,
  interest_rate_bps: 1200,
  tenure_months: 24,
  start_date: '2026-01-05',
  emi_amount_paise: calculateEmiPaise(5_00_000_00, 1200, 24),
  is_custom_emi: false,
  emi_due_day: 5,
  status: 'Active',
};
const ppTenure = previewPartPayment(carLoan, [], 1_50_000_00, '2026-02-01', 'reduce_tenure');
assert.ok(ppTenure.monthsSaved > 0 && ppTenure.newTotalMonths < 24 && ppTenure.interestSavedPaise > 0);

const ppEmi = previewPartPayment(carLoan, [], 1_50_000_00, '2026-02-01', 'reduce_emi');
const baseCar = calculateLoanSummary(carLoan, [], '2026-01-10');
assert.ok(ppEmi.newEmiPaise < baseCar.effectiveEmiPaise && ppEmi.newTotalMonths === 24 && ppEmi.interestSavedPaise > 0);

// 4. Due day 31 in February
assert.equal(dueDateForInstallment('2026-01-31', 31, 1), '2026-02-28');
assert.equal(dueDateForInstallment('2024-01-31', 31, 1), '2024-02-29');

// 5. Formatting
assert.equal(formatInrPaise(10_00_000_00), '₹10,00,000');
assert.equal(formatLoanDate('2026-11-20'), '20 Nov 2026');

// 6. Simple loan summary (total, paid, remaining)
const simplePartial = calculateSimpleLoanSummary(
  { principal_paise: 5_00_000_00, status: 'Active' },
  [{ amount_paise: 1_50_000_00 }, { amount_paise: 50_000_00 }]
);
assert.equal(simplePartial.totalAmountPaise, 5_00_000_00);
assert.equal(simplePartial.paidPaise, 2_00_000_00);
assert.equal(simplePartial.remainingPaise, 3_00_000_00);
assert.equal(simplePartial.isClosed, false);

const simpleClosed = calculateSimpleLoanSummary(
  { principal_paise: 5_00_000_00, status: 'Closed' },
  []
);
assert.equal(simpleClosed.isClosed, true);
assert.equal(simpleClosed.remainingPaise, 0);
assert.equal(simpleClosed.paidPaise, 5_00_000_00);

console.log('ALL WEB LOAN CALCULATOR TESTS PASSED!');
