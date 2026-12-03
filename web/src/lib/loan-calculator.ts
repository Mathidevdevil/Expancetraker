import type { Loan, LoanPayment, PartPaymentMode } from '@/types/database';

export interface AmortizationRow {
  installmentNumber: number;
  dueDate: string; // YYYY-MM-DD
  formattedDueDate: string; // "20 Nov 2026"
  openingBalancePaise: number;
  interestPaise: number;
  principalPaise: number;
  emiPaise: number;
  closingBalancePaise: number;
  isPaid: boolean;
  isNextDue: boolean;
  appliedRateBps: number;
}

export interface LoanSummary {
  calculatedEmiPaise: number;
  effectiveEmiPaise: number;
  outstandingPaise: number;
  principalPaidPaise: number;
  interestPaidPaise: number;
  totalInterestPayablePaise: number;
  totalPayablePaise: number;
  progressFraction: number;
  nextDueDate: string | null;
  nextDueAmountPaise: number;
  isOverdue: boolean;
  isClosed: boolean;
  loanFreeDate: string | null;
  paidInstallmentsCount: number;
  totalInstallmentsCount: number;
  schedule: AmortizationRow[];
}

export interface SimpleLoanSummary {
  totalAmountPaise: number;
  paidPaise: number;
  remainingPaise: number;
  progressFraction: number;
  isClosed: boolean;
}

export function calculateSimpleLoanSummary(
  loan: Pick<Loan, 'principal_paise' | 'status'>,
  payments: Pick<LoanPayment, 'amount_paise'>[]
): SimpleLoanSummary {
  const total = Math.max(0, Math.round(loan.principal_paise || 0));
  const rawPaid = payments.reduce((sum, p) => sum + Math.max(0, Math.round(p.amount_paise || 0)), 0);
  const statusClosed = loan.status === 'Closed';
  const isClosed = statusClosed || (total > 0 && rawPaid >= total);
  const remainingPaise = isClosed ? 0 : Math.max(0, total - rawPaid);
  const paidPaise = statusClosed && rawPaid < total ? total : Math.min(total, rawPaid);
  const progressFraction = total > 0 ? Math.max(0, Math.min(1, paidPaise / total)) : 0;
  return {
    totalAmountPaise: total,
    paidPaise,
    remainingPaise,
    progressFraction,
    isClosed,
  };
}

export interface PartPaymentPreview {
  newEmiPaise: number;
  newTotalMonths: number;
  monthsSaved: number;
  interestSavedPaise: number;
  newLoanFreeDate: string | null;
}

const MONTHS_SHORT = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

export function formatLoanDate(isoDate: string): string {
  const parts = isoDate.split('-').map(Number);
  if (parts.length !== 3 || parts.some(Number.isNaN)) return isoDate;
  const [y, m, d] = parts;
  const mon = MONTHS_SHORT[m - 1] || '';
  return `${String(d).padStart(2, '0')} ${mon} ${y}`;
}

export function formatLoanDateShort(isoDate: string): string {
  const parts = isoDate.split('-').map(Number);
  if (parts.length !== 3 || parts.some(Number.isNaN)) return isoDate;
  const [, m, d] = parts;
  const mon = MONTHS_SHORT[m - 1] || '';
  return `${String(d).padStart(2, '0')} ${mon}`;
}

export function formatInrPaise(paise: number, includeDecimals = false): string {
  const abs = Math.abs(Math.round(paise));
  const whole = includeDecimals ? Math.floor(abs / 100) : Math.round(abs / 100);
  const dec = abs % 100;
  const s = String(whole);
  const grouped =
    s.length <= 3
      ? s
      : `${s.slice(0, -3).replace(/\B(?=(\d{2})+(?!\d))/g, ',')},${s.slice(-3)}`;
  const sign = paise < 0 ? '-' : '';
  if (includeDecimals && dec !== 0) {
    return `${sign}₹${grouped}.${String(dec).padStart(2, '0')}`;
  }
  return `${sign}₹${grouped}`;
}

export function rupeesToPaise(rupees: number): number {
  if (!Number.isFinite(rupees) || rupees <= 0) return 0;
  return Math.round(rupees * 100);
}

export function paiseToRupees(paise: number): number {
  return Math.round(paise) / 100;
}

/**
 * Computes exact EMI in integer paise via reducing-balance formula.
 */
export function calculateEmiPaise(
  principalPaise: number,
  interestRateBps: number,
  tenureMonths: number
): number {
  const p = Math.round(principalPaise);
  const n = Math.round(tenureMonths);
  if (p <= 0 || n <= 0) return 0;
  if (interestRateBps <= 0) {
    return Math.max(1, Math.round(p / n));
  }
  const r = interestRateBps / 120000;
  const factor = Math.pow(1 + r, n);
  const denom = factor - 1;
  if (denom <= 0) return Math.max(1, Math.round(p / n));
  return Math.max(1, Math.round((p * r * factor) / denom));
}

export function dueDateForInstallment(
  startDateIso: string,
  emiDueDay: number,
  installmentIndex1Based: number
): string {
  const parts = startDateIso.split('-').map(Number);
  const startYear = parts[0] || new Date().getFullYear();
  const startMonth0 = (parts[1] || 1) - 1;
  const totalMonths = startYear * 12 + startMonth0 + installmentIndex1Based;
  const y = Math.floor(totalMonths / 12);
  const m0 = totalMonths % 12;
  const daysInMonth = new Date(y, m0 + 1, 0).getDate();
  const clampedDay = Math.min(Math.max(1, Math.min(31, emiDueDay)), daysInMonth);
  return `${y}-${String(m0 + 1).padStart(2, '0')}-${String(clampedDay).padStart(2, '0')}`;
}

function parseRateChanges(rawJson?: string | null): { effectiveDate: string; rateBps: number }[] {
  if (!rawJson) return [];
  try {
    const parsed = JSON.parse(rawJson);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((x) => typeof x?.effectiveDate === 'string' && typeof x?.rateBps === 'number')
      .sort((a, b) => a.effectiveDate.localeCompare(b.effectiveDate));
  } catch {
    return [];
  }
}

export function calculateLoanSummary(
  loan: Pick<
    Loan,
    | 'id'
    | 'principal_paise'
    | 'interest_rate_bps'
    | 'tenure_months'
    | 'start_date'
    | 'emi_amount_paise'
    | 'is_custom_emi'
    | 'emi_due_day'
    | 'status'
    | 'rate_changes_json'
  >,
  payments: LoanPayment[] = [],
  todayIso: string = new Date().toISOString().split('T')[0]
): LoanSummary {
  const calcEmi = calculateEmiPaise(
    loan.principal_paise,
    loan.interest_rate_bps,
    loan.tenure_months
  );
  const effectiveEmi =
    loan.is_custom_emi && loan.emi_amount_paise > 0 ? loan.emi_amount_paise : calcEmi;

  const buildRows = (forceClosed: boolean): AmortizationRow[] => {
    const sortedPayments = [...payments].sort((a, b) => a.date.localeCompare(b.date));
    let emiPaidRemaining = sortedPayments.filter((p) => p.kind === 'EMI').length;
    let remainingParts = sortedPayments.filter((p) => p.kind === 'Part-payment');
    const foreclosure = sortedPayments.find((p) => p.kind === 'Foreclosure');
    const rateChanges = parseRateChanges(loan.rate_changes_json);

    let remaining = Math.round(loan.principal_paise);
    let activeEmi = Math.max(1, Math.round(effectiveEmi));
    let activeRateBps = Math.max(0, Math.min(6000, Math.round(loan.interest_rate_bps)));

    const rows: AmortizationRow[] = [];
    const maxCap = Math.max(loan.tenure_months, 600);
    let prevPeriodEnd = loan.start_date;
    let nextMarked = false;

    for (let m = 1; remaining > 0 && m <= maxCap; m++) {
      const dueDateIso = dueDateForInstallment(loan.start_date, loan.emi_due_day, m);
      if (foreclosure && foreclosure.date <= dueDateIso) break;

      const applicableRates = rateChanges.filter((rc) => rc.effectiveDate <= dueDateIso);
      const latestRate = applicableRates[applicableRates.length - 1];
      if (latestRate && latestRate.rateBps !== activeRateBps) {
        activeRateBps = Math.max(0, Math.min(6000, Math.round(latestRate.rateBps)));
        if (!loan.is_custom_emi) {
          const remMonths = Math.max(1, loan.tenure_months - (m - 1));
          activeEmi = calculateEmiPaise(remaining, activeRateBps, remMonths);
        }
      }

      const dueParts = remainingParts.filter(
        (pp) => pp.date <= dueDateIso && (m === 1 || pp.date > prevPeriodEnd)
      );
      if (dueParts.length > 0) {
        const usedIds = new Set(dueParts.map((d) => d.id));
        remainingParts = remainingParts.filter((pp) => !usedIds.has(pp.id));
        for (const pp of dueParts) {
          const ded = Math.min(remaining, Math.round(pp.amount_paise));
          remaining -= ded;
          if (remaining <= 0) break;
          if (pp.part_payment_mode === 'reduce_emi') {
            const remMonths = Math.max(1, loan.tenure_months - (m - 1));
            activeEmi = calculateEmiPaise(remaining, activeRateBps, remMonths);
          }
        }
        if (remaining <= 0) break;
      }

      const opening = remaining;
      const interest =
        activeRateBps <= 0 ? 0 : Math.max(0, Math.round((opening * activeRateBps) / 120000));
      const hasFutureRateChange = rateChanges.some((rc) => rc.effectiveDate > dueDateIso);
      const isLastScheduled =
        m === loan.tenure_months &&
        !loan.is_custom_emi &&
        remainingParts.length === 0 &&
        !hasFutureRateChange;
      const canSettle = opening + interest <= activeEmi || isLastScheduled || m === maxCap;

      const principalPart = canSettle
        ? opening
        : Math.max(0, Math.min(opening, activeEmi - interest));
      const emiForMonth = interest + principalPart;
      const closing = Math.max(0, opening - principalPart);

      const isPaid = forceClosed ? true : emiPaidRemaining > 0 ? (emiPaidRemaining--, true) : false;
      const isNextDue = !isPaid && !nextMarked;
      if (isNextDue) nextMarked = true;

      rows.push({
        installmentNumber: m,
        dueDate: dueDateIso,
        formattedDueDate: formatLoanDate(dueDateIso),
        openingBalancePaise: opening,
        interestPaise: interest,
        principalPaise: principalPart,
        emiPaise: emiForMonth,
        closingBalancePaise: closing,
        isPaid,
        isNextDue,
        appliedRateBps: activeRateBps,
      });

      remaining = closing;
      prevPeriodEnd = dueDateIso;
    }

    return rows;
  };

  if (loan.status === 'Closed') {
    const schedule = buildRows(true);
    const totalInterest = schedule.reduce((s, r) => s + r.interestPaise, 0);
    const paidInterest = schedule.filter((r) => r.isPaid).reduce((s, r) => s + r.interestPaise, 0);
    const sortedPays = [...payments].sort((a, b) => b.date.localeCompare(a.date));
    return {
      calculatedEmiPaise: calcEmi,
      effectiveEmiPaise: effectiveEmi,
      outstandingPaise: 0,
      principalPaidPaise: loan.principal_paise,
      interestPaidPaise: payments.some((p) => p.kind === 'Foreclosure') ? totalInterest : paidInterest,
      totalInterestPayablePaise: totalInterest,
      totalPayablePaise: loan.principal_paise + totalInterest,
      progressFraction: 1,
      nextDueDate: null,
      nextDueAmountPaise: 0,
      isOverdue: false,
      isClosed: true,
      loanFreeDate: sortedPays[0]?.date || loan.start_date,
      paidInstallmentsCount: schedule.length,
      totalInstallmentsCount: schedule.length,
      schedule,
    };
  }

  const schedule = buildRows(false);
  const totalInterest = schedule.reduce((s, r) => s + r.interestPaise, 0);
  const paidRows = schedule.filter((r) => r.isPaid);
  const paidInterest = paidRows.reduce((s, r) => s + r.interestPaise, 0);
  const hasForeclosure = payments.some((p) => p.kind === 'Foreclosure');
  const totalPartPays = payments
    .filter((p) => p.kind === 'Part-payment')
    .reduce((s, p) => s + p.amount_paise, 0);

  let outstanding = 0;
  if (!hasForeclosure && schedule.length > 0) {
    if (paidRows.length > 0) {
      const lastPaid = paidRows[paidRows.length - 1];
      const trailingParts = payments
        .filter((p) => p.kind === 'Part-payment' && p.date > lastPaid.dueDate)
        .reduce((s, p) => s + p.amount_paise, 0);
      outstanding = Math.max(0, lastPaid.closingBalancePaise - trailingParts);
    } else {
      outstanding = Math.max(0, loan.principal_paise - totalPartPays);
    }
  }

  const principalPaid = Math.max(0, loan.principal_paise - outstanding);
  const nextRow = schedule.find((r) => !r.isPaid) || null;
  const nextDueDate = outstanding <= 0 ? null : nextRow?.dueDate ?? null;
  const isOverdue = Boolean(nextDueDate && nextDueDate < todayIso && outstanding > 0);
  const loanFreeDate = schedule[schedule.length - 1]?.dueDate || loan.start_date;
  const progressFraction =
    loan.principal_paise > 0
      ? Math.min(1, Math.max(0, principalPaid / loan.principal_paise))
      : 1;

  return {
    calculatedEmiPaise: calcEmi,
    effectiveEmiPaise: effectiveEmi,
    outstandingPaise: outstanding,
    principalPaidPaise: principalPaid,
    interestPaidPaise: paidInterest,
    totalInterestPayablePaise: totalInterest,
    totalPayablePaise: loan.principal_paise + totalInterest,
    progressFraction,
    nextDueDate,
    nextDueAmountPaise: outstanding <= 0 ? 0 : nextRow?.emiPaise ?? 0,
    isOverdue,
    isClosed: outstanding <= 0 || hasForeclosure,
    loanFreeDate,
    paidInstallmentsCount: paidRows.length,
    totalInstallmentsCount: schedule.length,
    schedule,
  };
}

export function previewPartPayment(
  loan: Parameters<typeof calculateLoanSummary>[0],
  existingPayments: LoanPayment[],
  partPaymentAmountPaise: number,
  partPaymentDate: string,
  mode: PartPaymentMode
): PartPaymentPreview {
  const baseline = calculateLoanSummary(loan, existingPayments);
  if (partPaymentAmountPaise <= 0 || baseline.outstandingPaise <= 0) {
    return {
      newEmiPaise: baseline.effectiveEmiPaise,
      newTotalMonths: baseline.schedule.length,
      monthsSaved: 0,
      interestSavedPaise: 0,
      newLoanFreeDate: baseline.loanFreeDate,
    };
  }
  const simPayments: LoanPayment[] = [
    ...existingPayments,
    {
      id: 'sim-pp',
      user_id: 'sim',
      loan_id: loan.id,
      date: partPaymentDate,
      amount_paise: partPaymentAmountPaise,
      kind: 'Part-payment',
      part_payment_mode: mode,
      linked_transaction_id: null,
      created_at: new Date().toISOString(),
    },
  ];
  const after = calculateLoanSummary(loan, simPayments);
  const nextUnpaid = after.schedule.find((r) => !r.isPaid);
  return {
    newEmiPaise: nextUnpaid?.emiPaise ?? after.effectiveEmiPaise,
    newTotalMonths: after.schedule.length,
    monthsSaved: Math.max(0, baseline.schedule.length - after.schedule.length),
    interestSavedPaise: Math.max(
      0,
      baseline.totalInterestPayablePaise - after.totalInterestPayablePaise
    ),
    newLoanFreeDate: after.loanFreeDate,
  };
}
