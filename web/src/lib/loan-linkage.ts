import type { Loan, LoanPayment, LoanPaymentKind, PartPaymentMode, PaymentMethod, Transaction } from '@/types/database';
import { calculateLoanSummary, calculateSimpleLoanSummary, paiseToRupees } from './loan-calculator';

export const LOANS_EMI_CATEGORY_ID = 'cat-loans-emi';

function normalizePaymentMethod(raw?: string | null): PaymentMethod {
  const s = (raw || '').toLowerCase();
  if (s === 'upi') return 'upi';
  if (s === 'cash') return 'cash';
  if (s === 'card' || s.includes('card')) return 'card';
  if (s === 'net_banking' || s.includes('net banking')) return 'net_banking';
  return 'bank_transfer';
}

export function buildLoanExpenseTxInput(params: {
  loan: Loan;
  amountPaise: number;
  date: string;
  paymentMethod?: string;
  kind: LoanPaymentKind;
}): Omit<Transaction, 'id' | 'created_at' | 'user_id'> {
  const { loan, amountPaise, date, paymentMethod, kind } = params;
  const label =
    kind === 'Foreclosure'
      ? `${loan.name} Foreclosure`
      : kind === 'Part-payment'
      ? `${loan.name} Loan payment`
      : `${loan.name} EMI`;
  const cleanLender = (loan.lender || '').trim();
  const noteText = cleanLender ? `${label} (${cleanLender})` : label;

  return {
    amount: Number(paiseToRupees(amountPaise).toFixed(2)),
    type: 'expense',
    category_id: LOANS_EMI_CATEGORY_ID,
    date,
    payment_method: normalizePaymentMethod(paymentMethod || loan.payment_method),
    trip_id: null,
    note: noteText,
  };
}

export function resolveLoanStatusAfterPayments(
  loan: Loan,
  paymentsForLoan: LoanPayment[],
  _todayIso?: string
): 'Active' | 'Closed' {
  const summary = calculateSimpleLoanSummary(
    { principal_paise: loan.principal_paise, status: 'Active' },
    paymentsForLoan
  );
  if (summary.remainingPaise <= 0) return 'Closed';
  return 'Active';
}

export function unlinkPaymentByTransactionId(params: {
  transactionId: string;
  loans: Loan[];
  loanPayments: LoanPayment[];
  todayIso?: string;
}): {
  removedPayment: LoanPayment | null;
  nextPayments: LoanPayment[];
  updatedLoan: Loan | null;
} {
  const { transactionId, loans, loanPayments, todayIso } = params;
  const linked = loanPayments.find((p) => p.linked_transaction_id === transactionId) || null;
  if (!linked) {
    return { removedPayment: null, nextPayments: loanPayments, updatedLoan: null };
  }

  const nextPayments = loanPayments.filter((p) => p.id !== linked.id);
  const loan = loans.find((l) => l.id === linked.loan_id);
  if (!loan) {
    return { removedPayment: linked, nextPayments, updatedLoan: null };
  }

  const remainingForLoan = nextPayments.filter((p) => p.loan_id === loan.id);
  const nextStatus = resolveLoanStatusAfterPayments(loan, remainingForLoan, todayIso);
  const updatedLoan =
    nextStatus !== loan.status
      ? { ...loan, status: nextStatus, updated_at: new Date().toISOString() }
      : null;

  return { removedPayment: linked, nextPayments, updatedLoan };
}

export function collectDueEmisForAutoMark(params: {
  loans: Loan[];
  loanPayments: LoanPayment[];
  globalAutoMarkEnabled: boolean;
  todayIso: string;
}): Array<{ loan: Loan; amountPaise: number; date: string }> {
  const { loans, loanPayments, globalAutoMarkEnabled, todayIso } = params;
  const results: Array<{ loan: Loan; amountPaise: number; date: string }> = [];

  for (const loan of loans) {
    if (loan.status === 'Closed') continue;
    if (!globalAutoMarkEnabled && !loan.auto_mark_paid) continue;
    const pays = loanPayments.filter((p) => p.loan_id === loan.id);
    const summary = calculateLoanSummary(loan, pays, todayIso);
    if (summary.nextDueDate && summary.nextDueDate <= todayIso && summary.nextDueAmountPaise > 0) {
      results.push({
        loan,
        amountPaise: summary.nextDueAmountPaise,
        date: summary.nextDueDate,
      });
    }
  }

  return results;
}

export function buildPartPaymentRecord(params: {
  id: string;
  userId: string;
  loanId: string;
  date: string;
  amountPaise: number;
  kind: LoanPaymentKind;
  partPaymentMode: PartPaymentMode | null;
  linkedTransactionId: string | null;
}): LoanPayment {
  return {
    id: params.id,
    user_id: params.userId,
    loan_id: params.loanId,
    date: params.date,
    amount_paise: params.amountPaise,
    kind: params.kind,
    part_payment_mode: params.partPaymentMode,
    linked_transaction_id: params.linkedTransactionId,
    created_at: new Date().toISOString(),
  };
}
