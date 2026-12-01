import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';
import vm from 'node:vm';

const require = createRequire(import.meta.url);
const ts = require(path.resolve('web/node_modules/typescript'));

const code = fs.readFileSync(path.resolve('web/src/lib/finance-math.ts'), 'utf8');
const js = ts.transpileModule(code, {
  compilerOptions: {
    module: ts.ModuleKind.CommonJS,
    target: ts.ScriptTarget.ES2020,
    esModuleInterop: true,
  },
}).outputText;
const mod = { exports: {} };
vm.runInNewContext(js, { module: mod, exports: mod.exports, console }, { filename: 'finance-math.js' });

const {
  parseIsoDateParts,
  deduplicateById,
  computeTotals,
  computeDashboardSummary,
  computeMonthlyFlow6Months,
  computeBudgetSpendingByCategory,
} = mod.exports;

// 1. Deduplication eliminates double-counted transactions with same id (e.g. optimistic + realtime race)
const dupTx = {
  id: 'tx-uuid-1',
  user_id: 'u1',
  category_id: 'cat-food',
  type: 'expense',
  amount: 250.55,
  date: '2026-12-01',
  payment_method: 'upi',
  created_at: '2026-12-01T10:00:00Z',
};
const incTx = {
  id: 'tx-uuid-2',
  user_id: 'u1',
  category_id: 'cat-sal',
  type: 'Income', // mixed case normalized
  amount: 50000.1,
  date: '2026-12-01T00:05:00Z',
  payment_method: 'bank_transfer',
  created_at: '2026-12-01T10:00:00Z',
};
const invalidTx = {
  id: 'tx-uuid-3',
  user_id: 'u1',
  category_id: null,
  type: 'unknown',
  amount: 999,
  date: '2026-12-01',
  payment_method: 'cash',
  created_at: '2026-12-01T10:00:00Z',
};

const deduped = deduplicateById([dupTx, incTx, { ...dupTx }]);
assert.equal(deduped.length, 2);

const totals = computeTotals([dupTx, incTx, dupTx, invalidTx]);
assert.equal(totals.income, 50000.1);
assert.equal(totals.expense, 250.55);
assert.equal(totals.net, 49749.55);

// 2. Date parsing never shifts 1st-of-month UTC string into previous month
const parts = parseIsoDateParts('2026-12-01');
assert.equal(parts.year, 2026);
assert.equal(parts.month, 12);
assert.equal(parts.day, 1);

// 3. Dashboard summary, monthly flow, and budget spending match to exact paise
const float1 = { ...dupTx, id: 'f1', amount: 0.1 };
const float2 = { ...dupTx, id: 'f2', amount: 0.2 };
const dash = computeDashboardSummary([float1, float2, incTx, float1], [], 2026, 12);
assert.equal(dash.monthlyExpense, 0.3);
assert.equal(dash.monthlyIncome, 50000.1);
assert.equal(dash.totalBalance, 49999.8);

const budgetSpend = computeBudgetSpendingByCategory([float1, float2, float1], 2026, 12);
assert.equal(budgetSpend.get('cat-food'), 0.3);

// 4. Monthly flow keys by year+month so Dec 2025 never merges into Dec 2026
const dec2025 = { ...incTx, id: 'old-dec', date: '2025-12-15', amount: 10000 };
const flow = computeMonthlyFlow6Months([incTx, dec2025], new Date(2026, 11, 1));
const decBucket = flow.find((b) => b.monthKey === '2026-12');
assert.equal(decBucket.income, 50000.1);

// 5. Editing a transaction in-place updates dashboard, totals, and category budget without double-counting
const origTx = { ...dupTx, id: 'edit-1', amount: 500, type: 'expense', category_id: 'cat-food', date: '2026-12-01' };
const editedAmountTx = { ...origTx, amount: 800 };
const afterAmountEdit = deduplicateById([origTx, editedAmountTx]);
assert.equal(afterAmountEdit.length, 1);
assert.equal(afterAmountEdit[0].amount, 800);
assert.equal(computeDashboardSummary(afterAmountEdit, [], 2026, 12).monthlyExpense, 800);

const switchedToIncome = { ...editedAmountTx, type: 'income', category_id: 'cat-sal', trip_id: null, amount: 1200 };
const afterTypeSwitch = deduplicateById([editedAmountTx, switchedToIncome]);
assert.equal(afterTypeSwitch.length, 1);
const switchDash = computeDashboardSummary(afterTypeSwitch, [], 2026, 12);
assert.equal(switchDash.monthlyIncome, 1200);
assert.equal(switchDash.monthlyExpense, 0);
assert.equal(computeBudgetSpendingByCategory(afterTypeSwitch, 2026, 12).get('cat-food') || 0, 0);

console.log('ALL WEB FINANCE MATH TESTS PASSED!');
