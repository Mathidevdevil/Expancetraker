'use client';

import React, { useMemo, useState } from 'react';
import { X, Plus, Trash2 } from 'lucide-react';
import type { Loan, LoanStatus, LoanType, PaymentMethod } from '@/types/database';
import {
  calculateLoanSummary,
  formatInrPaise,
  formatLoanDate,
  paiseToRupees,
  rupeesToPaise,
} from '@/lib/loan-calculator';

const LOAN_TYPES: LoanType[] = [
  'Home',
  'Car',
  'Personal',
  'Education',
  'Credit card EMI',
  'Gold',
  'Other',
];

const PAYMENT_METHODS: Array<{ id: PaymentMethod; label: string }> = [
  { id: 'bank_transfer', label: 'Bank Transfer' },
  { id: 'upi', label: 'UPI' },
  { id: 'card', label: 'Card' },
  { id: 'net_banking', label: 'Net Banking' },
  { id: 'cash', label: 'Cash' },
];

interface RateChangeItem {
  effectiveDate: string;
  rateBps: number;
}

interface LoanFormModalProps {
  initialLoan?: Loan | null;
  prefill?: {
    principalRupees?: string;
    ratePercent?: string;
    tenureMonths?: string;
  } | null;
  onClose: () => void;
  onSave: (
    data: Omit<Loan, 'id' | 'created_at' | 'updated_at' | 'user_id'> & { id?: string }
  ) => Promise<void> | void;
}

function parseRateChangesJson(json: string | null | undefined): RateChangeItem[] {
  if (!json) return [];
  try {
    const parsed = JSON.parse(json);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(
      (x): x is RateChangeItem =>
        typeof x?.effectiveDate === 'string' && typeof x?.rateBps === 'number'
    );
  } catch {
    return [];
  }
}

export function LoanFormModal({ initialLoan, prefill, onClose, onSave }: LoanFormModalProps) {
  const todayIso = new Date().toISOString().split('T')[0];

  const [name, setName] = useState(initialLoan?.name ?? '');
  const [lender, setLender] = useState(initialLoan?.lender ?? '');
  const [type, setType] = useState<LoanType>(initialLoan?.type ?? 'Home');
  const [principalText, setPrincipalText] = useState(
    initialLoan
      ? String(Math.round(paiseToRupees(initialLoan.principal_paise)))
      : prefill?.principalRupees ?? ''
  );
  const [rateText, setRateText] = useState(
    initialLoan
      ? (initialLoan.interest_rate_bps / 100).toFixed(2).replace(/\.?0+$/, '')
      : prefill?.ratePercent ?? '9'
  );
  const [tenureText, setTenureText] = useState(
    initialLoan ? String(initialLoan.tenure_months) : prefill?.tenureMonths ?? '60'
  );
  const [startDate, setStartDate] = useState(initialLoan?.start_date ?? todayIso);
  const [dueDayText, setDueDayText] = useState(
    String(initialLoan?.emi_due_day ?? Math.min(28, new Date().getDate()))
  );
  const [isCustomEmi, setIsCustomEmi] = useState(initialLoan?.is_custom_emi ?? false);
  const [customEmiText, setCustomEmiText] = useState(
    initialLoan?.is_custom_emi && initialLoan.emi_amount_paise > 0
      ? String(Math.round(paiseToRupees(initialLoan.emi_amount_paise)))
      : ''
  );
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>(
    initialLoan?.payment_method ?? 'bank_transfer'
  );
  const [status, setStatus] = useState<LoanStatus>(initialLoan?.status ?? 'Active');
  const [notes, setNotes] = useState(initialLoan?.notes ?? '');
  const [autoMarkPaid, setAutoMarkPaid] = useState(initialLoan?.auto_mark_paid ?? false);
  const [rateChanges, setRateChanges] = useState<RateChangeItem[]>(() =>
    parseRateChangesJson(initialLoan?.rate_changes_json)
  );
  const [newRcDate, setNewRcDate] = useState(todayIso);
  const [newRcRate, setNewRcRate] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const livePreview = useMemo(() => {
    const p = Number(principalText);
    const r = Number(rateText);
    const n = Number(tenureText);
    const due = Number(dueDayText) || 5;
    if (!Number.isFinite(p) || p <= 0 || !Number.isFinite(n) || n < 1 || n > 600) {
      return null;
    }
    const rBps = Math.max(0, Math.min(6000, Math.round((Number.isFinite(r) ? r : 0) * 100)));
    const customPaise = isCustomEmi ? rupeesToPaise(Number(customEmiText) || 0) : 0;
    return calculateLoanSummary(
      {
        id: initialLoan?.id ?? 'preview',
        principal_paise: rupeesToPaise(p),
        interest_rate_bps: rBps,
        tenure_months: Math.round(n),
        start_date: startDate || todayIso,
        emi_amount_paise: customPaise,
        is_custom_emi: isCustomEmi,
        emi_due_day: Math.max(1, Math.min(31, Math.round(due))),
        status,
        rate_changes_json: rateChanges.length ? JSON.stringify(rateChanges) : null,
      },
      []
    );
  }, [
    principalText,
    rateText,
    tenureText,
    dueDayText,
    isCustomEmi,
    customEmiText,
    startDate,
    status,
    rateChanges,
    initialLoan?.id,
    todayIso,
  ]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanName = name.trim();
    const cleanLender = lender.trim();
    const pVal = Number(principalText);
    const rVal = Number(rateText);
    const nVal = Number(tenureText);
    const dVal = Number(dueDayText);
    const cVal = Number(customEmiText);

    if (!cleanName) return setError('Enter a loan name');
    if (!cleanLender) return setError('Enter a lender name');
    if (!Number.isFinite(pVal) || pVal <= 0) return setError('Principal must be greater than 0');
    if (!Number.isFinite(rVal) || rVal < 0 || rVal > 60) {
      return setError('Interest rate must be between 0% and 60%');
    }
    if (!Number.isInteger(nVal) || nVal < 1 || nVal > 600) {
      return setError('Tenure must be between 1 and 600 months');
    }
    if (!Number.isInteger(dVal) || dVal < 1 || dVal > 31) {
      return setError('Due day must be between 1 and 31');
    }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(startDate)) {
      return setError('Enter a valid start date');
    }
    if (isCustomEmi && (!Number.isFinite(cVal) || cVal <= 0)) {
      return setError('Enter a valid custom EMI amount');
    }

    setError(null);
    setSubmitting(true);
    try {
      await onSave({
        id: initialLoan?.id,
        name: cleanName,
        lender: cleanLender,
        type,
        principal_paise: rupeesToPaise(pVal),
        interest_rate_bps: Math.round(rVal * 100),
        tenure_months: nVal,
        start_date: startDate,
        emi_amount_paise: isCustomEmi ? rupeesToPaise(cVal) : 0,
        is_custom_emi: isCustomEmi,
        emi_due_day: dVal,
        payment_method: paymentMethod,
        status,
        notes: notes.trim() || null,
        auto_mark_paid: autoMarkPaid,
        reminder_enabled: initialLoan?.reminder_enabled ?? false,
        rate_changes_json: rateChanges.length > 0 ? JSON.stringify(rateChanges) : null,
      });
      onClose();
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm"
      role="dialog"
      aria-modal="true"
      aria-label={initialLoan ? 'Edit Loan' : 'Add Loan'}
    >
      <div className="w-full max-w-2xl max-h-[90vh] overflow-y-auto rounded-3xl bg-card border border-border shadow-2xl p-6 sm:p-7 space-y-5">
        <div className="flex items-center justify-between">
          <div>
            <h2 className="text-xl font-extrabold text-foreground">
              {initialLoan ? 'Edit Loan' : 'Add Loan'}
            </h2>
            <p className="text-xs text-muted-foreground">
              Amounts are stored in exact paise with reducing-balance calculation
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="w-11 h-11 rounded-2xl bg-secondary/60 hover:bg-secondary flex items-center justify-center text-muted-foreground"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Live Calculation Summary */}
        {livePreview && (
          <div className="p-4 rounded-2xl bg-secondary/40 border border-accent/40 grid grid-cols-3 gap-3 text-center">
            <div>
              <p className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                Monthly EMI
              </p>
              <p className="text-lg font-extrabold text-accent tabular-nums">
                {formatInrPaise(livePreview.effectiveEmiPaise)}
              </p>
            </div>
            <div>
              <p className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                Total Interest
              </p>
              <p className="text-base font-bold text-foreground tabular-nums">
                {formatInrPaise(livePreview.totalInterestPayablePaise)}
              </p>
            </div>
            <div>
              <p className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                Total Payable
              </p>
              <p className="text-base font-bold text-foreground tabular-nums">
                {formatInrPaise(livePreview.totalPayablePaise)}
              </p>
            </div>
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
                Loan Name
              </label>
              <input
                type="text"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Home loan"
                className="w-full px-3.5 py-2.5 rounded-xl bg-secondary/40 border border-border text-sm text-foreground"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
                Lender
              </label>
              <input
                type="text"
                value={lender}
                onChange={(e) => setLender(e.target.value)}
                placeholder="HDFC Bank"
                className="w-full px-3.5 py-2.5 rounded-xl bg-secondary/40 border border-border text-sm text-foreground"
              />
            </div>
          </div>

          <div>
            <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
              Loan Type
            </label>
            <div className="flex flex-wrap gap-2">
              {LOAN_TYPES.map((t) => (
                <button
                  key={t}
                  type="button"
                  onClick={() => setType(t)}
                  className={`px-3.5 py-2 rounded-xl text-xs font-semibold border transition-all min-h-[40px] ${
                    type === t
                      ? 'bg-primary text-primary-foreground border-primary'
                      : 'bg-secondary/40 text-foreground border-border hover:bg-secondary/70'
                  }`}
                >
                  {t}
                </button>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
            <div>
              <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
                Principal (₹)
              </label>
              <input
                type="number"
                step="0.01"
                value={principalText}
                onChange={(e) => setPrincipalText(e.target.value)}
                placeholder="1000000"
                className="w-full px-3.5 py-2.5 rounded-xl bg-secondary/40 border border-border text-sm text-foreground tabular-nums"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
                Interest Rate (% p.a.)
              </label>
              <input
                type="number"
                step="0.01"
                value={rateText}
                onChange={(e) => setRateText(e.target.value)}
                placeholder="9"
                className="w-full px-3.5 py-2.5 rounded-xl bg-secondary/40 border border-border text-sm text-foreground tabular-nums"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
                Tenure (months)
              </label>
              <input
                type="number"
                value={tenureText}
                onChange={(e) => setTenureText(e.target.value)}
                placeholder="240"
                className="w-full px-3.5 py-2.5 rounded-xl bg-secondary/40 border border-border text-sm text-foreground tabular-nums"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
            <div>
              <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
                Start Date
              </label>
              <input
                type="date"
                value={startDate}
                onChange={(e) => setStartDate(e.target.value)}
                className="w-full px-3.5 py-2.5 rounded-xl bg-secondary/40 border border-border text-sm text-foreground"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
                EMI Due Day (1-31)
              </label>
              <input
                type="number"
                min={1}
                max={31}
                value={dueDayText}
                onChange={(e) => setDueDayText(e.target.value)}
                className="w-full px-3.5 py-2.5 rounded-xl bg-secondary/40 border border-border text-sm text-foreground tabular-nums"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
                Payment Method
              </label>
              <select
                value={paymentMethod}
                onChange={(e) => setPaymentMethod(e.target.value as PaymentMethod)}
                className="w-full px-3.5 py-2.5 rounded-xl bg-secondary/40 border border-border text-sm text-foreground"
              >
                {PAYMENT_METHODS.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.label}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="p-4 rounded-2xl bg-secondary/30 border border-border/60 space-y-3">
            <label className="flex items-center justify-between gap-3 cursor-pointer">
              <div>
                <p className="text-sm font-semibold text-foreground">Use custom bank EMI</p>
                <p className="text-xs text-muted-foreground">
                  Type the exact EMI if your bank rounds differently
                </p>
              </div>
              <input
                type="checkbox"
                checked={isCustomEmi}
                onChange={(e) => setIsCustomEmi(e.target.checked)}
                className="w-5 h-5 accent-primary"
              />
            </label>
            {isCustomEmi && (
              <input
                type="number"
                step="0.01"
                value={customEmiText}
                onChange={(e) => setCustomEmiText(e.target.value)}
                placeholder="Exact bank EMI (₹)"
                className="w-full px-3.5 py-2.5 rounded-xl bg-card border border-border text-sm text-foreground tabular-nums"
              />
            )}
          </div>

          {/* Floating Rate Changes */}
          <div className="p-4 rounded-2xl bg-secondary/30 border border-border/60 space-y-2.5">
            <p className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
              Floating Rate Changes (Optional)
            </p>
            {rateChanges.map((rc, idx) => (
              <div key={`${rc.effectiveDate}-${idx}`} className="flex items-center justify-between text-xs bg-card/60 px-3 py-2 rounded-xl">
                <span className="font-semibold text-foreground">
                  {formatLoanDate(rc.effectiveDate)} → {(rc.rateBps / 100).toFixed(2)}% p.a.
                </span>
                <button
                  type="button"
                  aria-label="Remove rate change"
                  onClick={() => setRateChanges((prev) => prev.filter((_, i) => i !== idx))}
                  className="text-expense p-1.5"
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>
            ))}
            <div className="flex flex-wrap items-center gap-2">
              <input
                type="date"
                value={newRcDate}
                onChange={(e) => setNewRcDate(e.target.value)}
                className="px-3 py-2 rounded-xl bg-card border border-border text-xs text-foreground"
              />
              <input
                type="number"
                step="0.05"
                value={newRcRate}
                onChange={(e) => setNewRcRate(e.target.value)}
                placeholder="New rate %"
                className="w-28 px-3 py-2 rounded-xl bg-card border border-border text-xs text-foreground"
              />
              <button
                type="button"
                onClick={() => {
                  const r = Number(newRcRate);
                  if (Number.isFinite(r) && r >= 0 && r <= 60 && newRcDate) {
                    setRateChanges((prev) =>
                      [...prev, { effectiveDate: newRcDate, rateBps: Math.round(r * 100) }].sort((a, b) =>
                        a.effectiveDate.localeCompare(b.effectiveDate)
                      )
                    );
                    setNewRcRate('');
                  }
                }}
                className="inline-flex items-center gap-1 px-3 py-2 rounded-xl bg-secondary hover:bg-secondary/80 text-xs font-semibold text-foreground"
              >
                <Plus className="w-3.5 h-3.5" /> Add rate change
              </button>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 items-center">
            <div>
              <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
                Status
              </label>
              <div className="flex gap-2">
                {(['Active', 'Closed'] as LoanStatus[]).map((s) => (
                  <button
                    key={s}
                    type="button"
                    onClick={() => setStatus(s)}
                    className={`px-4 py-2 rounded-xl text-xs font-semibold border min-h-[40px] ${
                      status === s
                        ? 'bg-primary text-primary-foreground border-primary'
                        : 'bg-secondary/40 text-foreground border-border'
                    }`}
                  >
                    {s}
                  </button>
                ))}
              </div>
            </div>
            <label className="flex items-center justify-between gap-3 p-3 rounded-2xl bg-secondary/30 border border-border/60 cursor-pointer">
              <span className="text-xs font-semibold text-foreground">Auto-mark this loan&apos;s EMI</span>
              <input
                type="checkbox"
                checked={autoMarkPaid}
                onChange={(e) => setAutoMarkPaid(e.target.checked)}
                className="w-5 h-5 accent-primary"
              />
            </label>
          </div>

          <div>
            <label className="block text-xs font-semibold text-muted-foreground mb-1.5">
              Notes (Optional)
            </label>
            <textarea
              rows={2}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="Account number or moratorium details..."
              className="w-full px-3.5 py-2.5 rounded-xl bg-secondary/40 border border-border text-sm text-foreground"
            />
          </div>

          {error && <p className="text-xs font-semibold text-expense">{error}</p>}

          <div className="flex justify-end gap-3 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="px-5 py-2.5 rounded-2xl bg-secondary text-foreground text-sm font-semibold min-h-[44px]"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-6 py-2.5 rounded-2xl bg-primary hover:opacity-95 text-primary-foreground text-sm font-bold min-h-[44px] shadow-sm"
            >
              {submitting ? 'Saving...' : initialLoan ? 'Update Loan' : 'Save Loan'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
