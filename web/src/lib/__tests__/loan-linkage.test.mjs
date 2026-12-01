import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';
import vm from 'node:vm';

const require = createRequire(import.meta.url);
const ts = require(path.resolve('web/node_modules/typescript'));

function loadTsModule(relPath, extraModules = {}) {
  const code = fs.readFileSync(path.resolve(relPath), 'utf8');
  const js = ts.transpileModule(code, {
    compilerOptions: {
      module: ts.ModuleKind.CommonJS,
      target: ts.ScriptTarget.ES2020,
      esModuleInterop: true,
    },
  }).outputText;
  const mod = { exports: {} };
  const customRequire = (id) => {
    if (extraModules[id]) return extraModules[id];
    throw new Error(`Unexpected require: ${id}`);
  };
  vm.runInNewContext(js, { module: mod, exports: mod.exports, require: customRequire, console }, { filename: relPath });
  return mod.exports;
}

const loanCalc = loadTsModule('web/src/lib/loan-calculator.ts');
const loanLinkage = loadTsModule('web/src/lib/loan-linkage.ts', {
  './loan-calculator': loanCalc,
});

const sampleLoan = {
  id: 'loan-home-1',
  user_id: 'user-1',
  name: 'Home Loan',
  lender: 'HDFC Bank',
  type: 'Home',
  principal_paise: 100000000, // 10L
  interest_rate_bps: 900,
  tenure_months: 240,
  start_date: '2026-01-05',
  emi_amount_paise: 0,
  is_custom_emi: false,
  emi_due_day: 5,
  payment_method: 'Bank Transfer',
  status: 'Active',
  notes: null,
  auto_mark_paid: false,
  reminder_enabled: false,
  rate_changes_json: null,
  created_at: '2026-01-01T00:00:00Z',
  updated_at: '2026-01-01T00:00:00Z',
};

// 1. Mark EMI paid builds normal expense tx in cat-loans-emi + payment row, reduces outstanding balance
const beforeSummary = loanCalc.calculateLoanSummary(sampleLoan, [], '2026-02-05');
assert.equal(beforeSummary.outstandingPaise, 100000000);

const txInput = loanLinkage.buildLoanExpenseTxInput({
  loan: sampleLoan,
  amountPaise: beforeSummary.effectiveEmiPaise,
  date: '2026-02-05',
  kind: 'EMI',
});
assert.equal(txInput.type, 'expense');
assert.equal(txInput.category_id, 'cat-loans-emi');
assert.equal(txInput.note, 'Home Loan EMI (HDFC Bank)');
assert.ok(txInput.amount > 8990 && txInput.amount < 9005, `Expected ~8997.26 INR, got ${txInput.amount}`);

const paymentRow = loanLinkage.buildPartPaymentRecord({
  id: 'lp-1',
  userId: 'user-1',
  loanId: sampleLoan.id,
  date: '2026-02-05',
  amountPaise: beforeSummary.effectiveEmiPaise,
  kind: 'EMI',
  partPaymentMode: null,
  linkedTransactionId: 'tx-99',
});

const afterEmiSummary = loanCalc.calculateLoanSummary(sampleLoan, [paymentRow], '2026-02-05');
assert.ok(afterEmiSummary.outstandingPaise < beforeSummary.outstandingPaise, 'Outstanding must decrease after EMI');
assert.equal(afterEmiSummary.paidInstallmentsCount, 1);

// 2. Foreclose then undo by deleting linked transaction -> payment removed & loan reopened to Active
const foreclosePay = loanLinkage.buildPartPaymentRecord({
  id: 'lp-foreclose',
  userId: 'user-1',
  loanId: sampleLoan.id,
  date: '2026-03-05',
  amountPaise: afterEmiSummary.outstandingPaise,
  kind: 'Foreclosure',
  partPaymentMode: null,
  linkedTransactionId: 'tx-100',
});
const closedLoan = { ...sampleLoan, status: 'Closed' };

const undoForeclose = loanLinkage.unlinkPaymentByTransactionId({
  transactionId: 'tx-100',
  loans: [closedLoan],
  loanPayments: [paymentRow, foreclosePay],
  todayIso: '2026-03-05',
});
assert.equal(undoForeclose.removedPayment?.id, 'lp-foreclose');
assert.equal(undoForeclose.nextPayments.length, 1);
assert.equal(undoForeclose.updatedLoan?.status, 'Active', 'Closed loan must reopen when foreclosure tx is deleted');

// 3. Delete the remaining EMI transaction -> payment row removed and balance restored to 10L
const undoEmi = loanLinkage.unlinkPaymentByTransactionId({
  transactionId: 'tx-99',
  loans: [sampleLoan],
  loanPayments: undoForeclose.nextPayments,
  todayIso: '2026-03-05',
});
assert.equal(undoEmi.removedPayment?.id, 'lp-1');
assert.equal(undoEmi.nextPayments.length, 0);
const restoredSummary = loanCalc.calculateLoanSummary(sampleLoan, undoEmi.nextPayments, '2026-03-05');
assert.equal(restoredSummary.outstandingPaise, beforeSummary.outstandingPaise, 'Balance must restore exactly after undo');

// 4. Auto-mark due EMIs detection
const dueItems = loanLinkage.collectDueEmisForAutoMark({
  loans: [sampleLoan],
  loanPayments: [],
  globalAutoMarkEnabled: true,
  todayIso: '2026-02-05',
});
assert.equal(dueItems.length, 1);
assert.equal(dueItems[0].date, '2026-02-05');

console.log('ALL WEB LOAN LINKAGE TESTS PASSED!');
