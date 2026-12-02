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
  computeMonthlyBudgets,
  planRecurringMonthBudgets,
  planLegacyBudgets12Months,
  evaluateNewBudgetAlerts,
  applyBudgetEditScope,
  sanitizeBudgetAmountInput,
  parseBudgetAmountPaise,
  computeBudgetPlannerSummary,
  copyLastMonthBudgetRows,
  computeThreeMonthAverageBudgets,
  splitRemainingEvenly,
  planLegacyMonthlyBudgetPlans,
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

// 6. Per-month budgets: add ₹300, delete, edit ₹500, November unchanged
const novBills = {
  id: 'b-nov-bills',
  user_id: 'u1',
  category_id: 'cat-bills',
  month: 11,
  year: 2026,
  month_start: '2026-11-01',
  repeat_monthly: true,
  amount: 5000,
  created_at: '2026-11-01T00:00:00Z',
};
const decBills = {
  id: 'b-dec-bills',
  user_id: 'u1',
  category_id: 'cat-bills',
  month: 12,
  year: 2026,
  month_start: '2026-12-01',
  repeat_monthly: true,
  amount: 5000,
  created_at: '2026-12-01T00:00:00Z',
};
const dec300 = { ...dupTx, id: 'bill-300', category_id: 'cat-bills', type: 'expense', amount: 300, date: '2026-12-05' };
const decAggAdd = computeMonthlyBudgets([novBills, decBills], [dec300], 2026, 12);
const novAggUnchanged = computeMonthlyBudgets([novBills, decBills], [dec300], 2026, 11);
assert.equal(decAggAdd.items[0].spent, 300);
assert.equal(decAggAdd.items[0].remaining, 4700);
assert.equal(novAggUnchanged.items[0].spent, 0);
assert.equal(novAggUnchanged.items[0].remaining, 5000);

// Delete restores remaining; editing ₹300 -> ₹500 updates remaining
const decAggDeleted = computeMonthlyBudgets([novBills, decBills], [], 2026, 12);
assert.equal(decAggDeleted.items[0].remaining, 5000);
const decAggEdited = computeMonthlyBudgets([novBills, decBills], [{ ...dec300, amount: 500 }], 2026, 12);
assert.equal(decAggEdited.items[0].spent, 500);
assert.equal(decAggEdited.items[0].remaining, 4500);

// Moving expense from Nov 30 to Dec 1 shifts spent cleanly across months
const txNov30 = { ...dec300, id: 'move-1', date: '2026-11-30', amount: 750 };
assert.equal(computeMonthlyBudgets([novBills, decBills], [txNov30], 2026, 11).items[0].spent, 750);
assert.equal(computeMonthlyBudgets([novBills, decBills], [txNov30], 2026, 12).items[0].spent, 0);
const txMovedDec1 = { ...txNov30, date: '2026-12-01' };
assert.equal(computeMonthlyBudgets([novBills, decBills], [txMovedDec1], 2026, 11).items[0].spent, 0);
assert.equal(computeMonthlyBudgets([novBills, decBills], [txMovedDec1], 2026, 12).items[0].spent, 750);

// IST boundaries: Nov 30 23:59 IST -> Nov; Dec 1 00:00 IST (including UTC 2026-11-30T18:30:00Z) -> Dec
const nov2359Ist = { ...dec300, id: 'ist-1', amount: 200, date: '2026-11-30T23:59:00+05:30' };
const nov1829Utc = { ...dec300, id: 'ist-2', amount: 100, date: '2026-11-30T18:29:00Z' };
const dec0000Ist = { ...dec300, id: 'ist-3', amount: 400, date: '2026-12-01T00:00:00+05:30' };
const dec1830Utc = { ...dec300, id: 'ist-4', amount: 150, date: '2026-11-30T18:30:00Z' };
assert.equal(computeMonthlyBudgets([novBills, decBills], [nov2359Ist, nov1829Utc, dec0000Ist, dec1830Utc], 2026, 11).items[0].spent, 300);
assert.equal(computeMonthlyBudgets([novBills, decBills], [nov2359Ist, nov1829Utc, dec0000Ist, dec1830Utc], 2026, 12).items[0].spent, 550);

// Recurring carry-over: Repeat ON copies limits with 0 spent; Repeat OFF skips
const novShopNoRepeat = { ...novBills, id: 'b-nov-shop', category_id: 'cat-shop', repeat_monthly: false, amount: 2000 };
const janCopies = planRecurringMonthBudgets([novBills, novShopNoRepeat], 2027, 1, 'u1');
assert.equal(janCopies.length, 1);
assert.equal(janCopies[0].category_id, 'cat-bills');
assert.equal(janCopies[0].amount, 5000);
assert.equal(computeMonthlyBudgets(janCopies, [dec300], 2027, 1).items[0].spent, 0);

// Legacy 12-month migration plan keeps existing row and creates 11 future copies
const legacyMigrated = planLegacyBudgets12Months([decBills], { year: 2026, month: 12 }, 'u1');
assert.equal(legacyMigrated.length, 11);

// Edit scope: This month only vs This & future months
const janBills = { ...decBills, id: 'b-jan-bills', month: 1, year: 2027, month_start: '2027-01-01', amount: 5000 };
const singleEdit = applyBudgetEditScope({
  allBudgets: [novBills, decBills, janBills],
  categoryId: 'cat-bills',
  targetYear: 2026,
  targetMonth: 12,
  newAmount: 6500,
  repeatMonthly: true,
  scope: 'single_month',
  userId: 'u1',
});
assert.equal(singleEdit.length, 1);
assert.equal(singleEdit[0].id, 'b-dec-bills');

const futureEdit = applyBudgetEditScope({
  allBudgets: [novBills, decBills, janBills],
  categoryId: 'cat-bills',
  targetYear: 2026,
  targetMonth: 12,
  newAmount: 7000,
  repeatMonthly: true,
  scope: 'future_months',
  userId: 'u1',
});
assert.equal(futureEdit.length, 2);
assert.ok(futureEdit.every((b) => b.amount === 7000 && b.month_start !== '2026-11-01'));

// Unbudgeted category ignored cleanly; over-budget state & one-alert-per-threshold-per-month
const unbudgetedTx = { ...dec300, id: 'unb-1', category_id: 'cat-ent', amount: 9000 };
const tx4200 = { ...dec300, id: 'b-warn', amount: 4200 }; // 84%
const tx5400 = { ...dec300, id: 'b-over', amount: 5400 }; // 108% -> ₹400 over
const overAgg = computeMonthlyBudgets([decBills], [tx5400, unbudgetedTx], 2026, 12);
assert.equal(overAgg.items.length, 1);
assert.equal(overAgg.items[0].isOverBudget, true);
assert.equal(overAgg.items[0].overAmount, 400);
assert.equal(overAgg.items[0].remaining, -400);

const alerts80First = evaluateNewBudgetAlerts([decBills], [tx4200], [], 2026, 12);
assert.equal(alerts80First.length, 1);
assert.equal(alerts80First[0].threshold, 80);
const log80 = { id: 'l1', user_id: 'u1', category_id: 'cat-bills', month_start: '2026-12-01', threshold: 80, triggered_at: '2026-12-05T00:00:00Z' };
assert.equal(evaluateNewBudgetAlerts([decBills], [tx4200], [log80], 2026, 12).length, 0);
const alerts100First = evaluateNewBudgetAlerts([decBills], [tx5400], [log80], 2026, 12);
assert.equal(alerts100First.length, 1);
assert.equal(alerts100First[0].threshold, 100);
// New month resets alerts cleanly
assert.equal(evaluateNewBudgetAlerts([janBills], [{ ...tx4200, date: '2027-01-05' }], [log80], 2027, 1).length, 1);

// --- Monthly Budget Plans & Add/Edit Planner Tests ---
const total31kPaise = parseBudgetAmountPaise('₹31,000');
assert.equal(total31kPaise, 3100000);
const plannerRows = [
  { categoryId: 'cat-food', amountPaise: 1200000, repeatMonthly: true },
  { categoryId: 'cat-groc', amountPaise: 800000, repeatMonthly: true },
  { categoryId: 'cat-shop', amountPaise: 600000, repeatMonthly: true },
  { categoryId: 'cat-bills', amountPaise: 500000, repeatMonthly: true },
];
const fullPlanner = computeBudgetPlannerSummary(total31kPaise, plannerRows);
assert.equal(fullPlanner.assignedPaise, 3100000);
assert.equal(fullPlanner.leftToAssignPaise, 0);
assert.equal(fullPlanner.status, 'fully_assigned');
assert.equal(fullPlanner.canSave, true);

// Changing Bills to ₹7,000 -> -₹2,000 over total & Save blocked
const overRows = plannerRows.map((r) => (r.categoryId === 'cat-bills' ? { ...r, amountPaise: 700000 } : r));
const overPlanner = computeBudgetPlannerSummary(total31kPaise, overRows);
assert.equal(overPlanner.leftToAssignPaise, -200000);
assert.equal(overPlanner.overTotalPaise, 200000);
assert.equal(overPlanner.status, 'over_total');
assert.equal(overPlanner.canSave, false);

// Lowering total does not alter category rows, shows over_total
const loweredTotalPlanner = computeBudgetPlannerSummary(2500000, plannerRows);
assert.equal(loweredTotalPlanner.status, 'over_total');
assert.equal(loweredTotalPlanner.overTotalPaise, 600000);

// Sanitization: commas pasted, negatives rejected, max ₹1,00,00,000 guard
assert.equal(sanitizeBudgetAmountInput('₹ 1,25,000'), '125000');
assert.equal(sanitizeBudgetAmountInput('-450.259'), '450.25');
assert.equal(computeBudgetPlannerSummary(1000000100, plannerRows).isTotalValid, false);

// Copy last month + 3-month avg rounded to nearest ₹100 + Split evenly remaining
const novGroc = { id: 'b-nov-groc', user_id: 'u1', category_id: 'cat-groc', month: 11, year: 2026, month_start: '2026-11-01', repeat_monthly: false, amount: 7500, created_at: '2026-11-01T00:00:00Z' };
const novFood = { ...novGroc, id: 'b-nov-food', category_id: 'cat-food', repeat_monthly: true, amount: 11000 };
const copiedPrev = copyLastMonthBudgetRows([novGroc, novFood], 2026, 12);
assert.equal(copiedPrev.get('cat-food').amount, 11000);
assert.equal(copiedPrev.get('cat-groc').repeatMonthly, false);

const avgHist = [
  { id: 'h1', user_id: 'u1', category_id: 'cat-food', type: 'expense', amount: 9100, date: '2026-09-10', payment_method: 'upi', created_at: '' },
  { id: 'h2', user_id: 'u1', category_id: 'cat-food', type: 'expense', amount: 9000, date: '2026-10-12', payment_method: 'upi', created_at: '' },
  { id: 'h3', user_id: 'u1', category_id: 'cat-food', type: 'expense', amount: 9000, date: '2026-11-15', payment_method: 'upi', created_at: '' },
  { id: 'h4', user_id: 'u1', category_id: 'cat-bills', type: 'expense', amount: 4500, date: '2026-10-05', payment_method: 'upi', created_at: '' },
  { id: 'h5', user_id: 'u1', category_id: 'cat-bills', type: 'expense', amount: 4700, date: '2026-11-05', payment_method: 'upi', created_at: '' },
];
const avgRes = computeThreeMonthAverageBudgets(avgHist, ['cat-food', 'cat-bills', 'cat-shop'], 2026, 12);
assert.equal(avgRes.limitsByCategory.get('cat-food'), 9000);
assert.equal(avgRes.limitsByCategory.get('cat-bills'), 3100);
assert.equal(avgRes.totalAmount, 12100);

const split = splitRemainingEvenly(500000, ['c1', 'c2', 'c3']);
assert.equal(split.get('c1'), 1667);
assert.equal(split.get('c2'), 1667);
assert.equal(split.get('c3'), 1666);

// Dec Groceries ₹300 & unbudgeted Ent ₹500 under Total Plan ₹31,000 (assigned ₹20,000, unassigned ₹11,000)
const decGroc = { id: 'b-dec-groc', user_id: 'u1', category_id: 'cat-groc', month: 12, year: 2026, month_start: '2026-12-01', repeat_monthly: true, amount: 8000, created_at: '2026-12-01T00:00:00Z' };
const decFood = { ...decGroc, id: 'b-dec-food', category_id: 'cat-food', amount: 12000 };
const txGroc300 = { id: 'tx-g300', user_id: 'u1', category_id: 'cat-groc', type: 'expense', amount: 300, date: '2026-12-04', payment_method: 'upi', created_at: '' };
const txEnt500 = { id: 'tx-e500', user_id: 'u1', category_id: 'cat-ent', type: 'expense', amount: 500, date: '2026-12-05', payment_method: 'upi', created_at: '' };
const decSummary = computeMonthlyBudgets([novGroc, decGroc, decFood], [txGroc300, txEnt500], 2026, 12, 31000);
assert.equal(decSummary.planTotal, 31000);
assert.equal(decSummary.assignedTotal, 20000);
assert.equal(decSummary.unassigned, 11000);
assert.equal(decSummary.totalSpentAllExpenses, 800);
assert.equal(decSummary.spentOutsideBudgeted, 500);
assert.equal(decSummary.planRemaining, 30200);
assert.equal(decSummary.items.find((i) => i.budget.category_id === 'cat-groc').remaining, 7700);
assert.equal(computeMonthlyBudgets([novGroc], [txGroc300, txEnt500], 2026, 11).totalSpentAllExpenses, 0);

// Legacy plans migration creates plan per existing month equal to sum of limits
const migratedPlans = planLegacyMonthlyBudgetPlans([novGroc, decGroc, decFood], [], 'u1');
assert.equal(migratedPlans.length, 2);
assert.equal(migratedPlans.find((p) => p.month === '2026-11-01').total_amount, 7500);
assert.equal(migratedPlans.find((p) => p.month === '2026-12-01').total_amount, 20000);

console.log('ALL WEB FINANCE MATH TESTS PASSED!');
