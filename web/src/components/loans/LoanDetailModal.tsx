'use client';

import React, { useMemo, useState } from 'react';
import { X, Edit3, Trash2, CheckCircle2, Plus } from 'lucide-react';
import type { Loan, LoanPayment } from '@/types/database';
import {
  calculateSimpleLoanSummary,
  formatInrPaise,
  formatLoanDate,
  paiseToRupees,
  rupeesToPaise,
} from '@/lib/loan-calculator';

interface LoanDetailModalProps {
  loan: Loan;
  payments: LoanPayment[];
  onClose: () => void;
  onEdit: () => void;
  onDelete: () => Promise<void> | void;
  onRecordPayment: (amountPaise: number, date: string) => Promise<void> | void;
  onMarkPaidOff: (remainingPaise: number, date: string) => Promise<void> | void;
  onDeletePayment: (paymentId: string) => Promise<void> | void;
}

export function LoanDetailModal({
  loan,
  payments,
  onClose,
  onEdit,
  onDelete,
  onRecordPayment,
  onMarkPaidOff,
  onDeletePayment,
}: LoanDetailModalProps) {
  const todayIso = new Date().toISOString().split('T')[0];
  const summary = useMemo(
    () => calculateSimpleLoanSummary(loan, payments),
    [loan, payments]
  );

  const [showPayBox, setShowPayBox] = useState(false);
  const [payAmount, setPayAmount] = useState(
    summary.remainingPaise > 0 ? String(Math.round(paiseToRupees(summary.remainingPaise))) : ''
  );
  const [payDate, setPayDate] = useState(todayIso);
  const [submitting, setSubmitting] = useState(false);
  const [confirmAction, setConfirmAction] = useState<'delete' | 'paidoff' | null>(null);

  const ringRadius = 42;
  const ringCircumference = 2 * Math.PI * ringRadius;
  const ringOffset = ringCircumference * (1 - Math.max(0, Math.min(1, summary.progressFraction)));
  const paidPct = Math.round(summary.progressFraction * 100);
  const cleanLender = (loan.lender || '').trim();

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/65 backdrop-blur-sm"
      role="dialog"
      aria-modal="true"
      aria-label={`${loan.name} details`}
    >
      <div className="w-full max-w-2xl max-h-[92vh] overflow-y-auto rounded-3xl bg-card border border-border shadow-2xl p-6 sm:p-7 space-y-6">
        {/* Header */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <div className="flex items-center gap-2.5">
              <h2 className="text-xl sm:text-2xl font-extrabold text-foreground">{loan.name}</h2>
              <span
                className={`px-2.5 py-0.5 rounded-full text-xs font-bold ${
                  summary.isClosed
                    ? 'bg-income/15 text-income'
                    : 'bg-primary/15 text-accent'
                }`}
              >
                {summary.isClosed ? 'Paid Off' : 'Active'}
              </span>
            </div>
            {cleanLender && (
              <p className="text-xs text-muted-foreground mt-0.5">{cleanLender}</p>
            )}
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onEdit}
              aria-label="Edit loan"
              className="w-11 h-11 rounded-2xl bg-secondary/60 hover:bg-secondary flex items-center justify-center text-accent"
            >
              <Edit3 className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={() => setConfirmAction('delete')}
              aria-label="Delete loan"
              className="w-11 h-11 rounded-2xl bg-expense/10 hover:bg-expense/20 flex items-center justify-center text-expense"
            >
              <Trash2 className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close"
              className="w-11 h-11 rounded-2xl bg-secondary/60 hover:bg-secondary flex items-center justify-center text-muted-foreground"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Summary + Progress Ring */}
        <div className="p-5 rounded-2xl bg-secondary/35 border border-border/70 flex flex-col sm:flex-row items-center gap-6">
          <div className="relative w-28 h-28 shrink-0 flex items-center justify-center">
            <svg className="w-28 h-28 -rotate-90" viewBox="0 0 100 100">
              <circle
                cx="50"
                cy="50"
                r={ringRadius}
                strokeWidth="9"
                className="stroke-secondary fill-none"
              />
              <circle
                cx="50"
                cy="50"
                r={ringRadius}
                strokeWidth="9"
                strokeLinecap="round"
                strokeDasharray={ringCircumference}
                strokeDashoffset={ringOffset}
                className={`${summary.isClosed ? 'stroke-income' : 'stroke-primary'} fill-none transition-all`}
              />
            </svg>
            <div className="absolute inset-0 flex flex-col items-center justify-center">
              <span className="text-lg font-extrabold text-foreground">{paidPct}%</span>
              <span className="text-[11px] text-muted-foreground">paid</span>
            </div>
          </div>

          <div className="flex-1 w-full space-y-3">
            <div>
              <p className="text-xs text-muted-foreground">Remaining</p>
              <p
                className={`text-2xl sm:text-3xl font-black tabular-nums ${
                  summary.isClosed ? 'text-income' : 'text-foreground'
                }`}
              >
                {formatInrPaise(summary.remainingPaise)}
              </p>
            </div>
            <div className="grid grid-cols-2 gap-3 text-xs">
              <div>
                <p className="text-muted-foreground">Total Loan</p>
                <p className="text-sm font-bold text-foreground tabular-nums">
                  {formatInrPaise(summary.totalAmountPaise)}
                </p>
              </div>
              <div>
                <p className="text-muted-foreground">Paid</p>
                <p className="text-sm font-bold text-income tabular-nums">
                  {formatInrPaise(summary.paidPaise)}
                </p>
              </div>
            </div>
            {loan.notes && (
              <p className="text-xs text-muted-foreground pt-2 border-t border-border/50">
                {loan.notes}
              </p>
            )}
          </div>
        </div>

        {/* Actions */}
        {!summary.isClosed && (
          <div className="flex flex-wrap gap-3">
            <button
              type="button"
              onClick={() => {
                setPayAmount(
                  summary.remainingPaise > 0
                    ? String(Math.round(paiseToRupees(summary.remainingPaise)))
                    : ''
                );
                setShowPayBox((v) => !v);
              }}
              className="flex-1 inline-flex items-center justify-center gap-2 px-4 py-3 rounded-2xl bg-primary text-primary-foreground font-bold text-sm min-h-[46px] hover:opacity-95"
            >
              <Plus className="w-4 h-4" />
              Record Payment
            </button>
            <button
              type="button"
              onClick={() => setConfirmAction('paidoff')}
              className="inline-flex items-center justify-center gap-2 px-4 py-3 rounded-2xl bg-secondary hover:bg-secondary/80 text-foreground font-semibold text-sm min-h-[46px] border border-border"
            >
              <CheckCircle2 className="w-4 h-4 text-income" />
              Mark Paid Off
            </button>
          </div>
        )}

        {/* Record Payment Inline Box */}
        {showPayBox && !summary.isClosed && (
          <div className="p-4 rounded-2xl bg-secondary/40 border border-border space-y-3">
            <h3 className="text-sm font-bold text-foreground">Record a payment</h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="text-[11px] text-muted-foreground block mb-1">
                  Amount Paid (₹)
                </label>
                <input
                  type="number"
                  min="1"
                  step="1"
                  value={payAmount}
                  onChange={(e) => setPayAmount(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl bg-card border border-border text-sm text-foreground"
                />
              </div>
              <div>
                <label className="text-[11px] text-muted-foreground block mb-1">Date</label>
                <input
                  type="date"
                  value={payDate}
                  onChange={(e) => setPayDate(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl bg-card border border-border text-sm text-foreground"
                />
              </div>
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowPayBox(false)}
                className="px-4 py-2 rounded-xl bg-secondary text-foreground text-xs font-semibold"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={submitting}
                onClick={async () => {
                  const amtPaise = rupeesToPaise(Number(payAmount) || 0);
                  if (amtPaise <= 0) return;
                  setSubmitting(true);
                  try {
                    await onRecordPayment(amtPaise, payDate || todayIso);
                    setShowPayBox(false);
                  } finally {
                    setSubmitting(false);
                  }
                }}
                className="px-4 py-2 rounded-xl bg-primary text-primary-foreground text-xs font-bold disabled:opacity-50"
              >
                {submitting ? 'Saving...' : 'Save Payment'}
              </button>
            </div>
          </div>
        )}

        {/* Confirmation Box */}
        {confirmAction && (
          <div className="p-4 rounded-2xl bg-secondary/50 border border-border space-y-3">
            <p className="text-sm font-bold text-foreground">
              {confirmAction === 'delete'
                ? `Delete "${loan.name}"?`
                : `Mark "${loan.name}" as paid off?`}
            </p>
            <p className="text-xs text-muted-foreground">
              {confirmAction === 'delete'
                ? 'Existing transactions will stay in your Activity history.'
                : `This records the remaining ${formatInrPaise(summary.remainingPaise)} and marks the loan as Paid Off.`}
            </p>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmAction(null)}
                className="px-4 py-2 rounded-xl bg-secondary text-foreground text-xs font-semibold"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={submitting}
                onClick={async () => {
                  setSubmitting(true);
                  try {
                    if (confirmAction === 'delete') {
                      await onDelete();
                    } else {
                      await onMarkPaidOff(summary.remainingPaise, todayIso);
                      setConfirmAction(null);
                    }
                  } finally {
                    setSubmitting(false);
                  }
                }}
                className={`px-4 py-2 rounded-xl text-xs font-bold ${
                  confirmAction === 'delete'
                    ? 'bg-expense text-white'
                    : 'bg-income text-white'
                }`}
              >
                {confirmAction === 'delete' ? 'Delete' : 'Mark Paid Off'}
              </button>
            </div>
          </div>
        )}

        {/* Payment History */}
        <div className="space-y-3">
          <h3 className="text-sm font-bold text-foreground">Payments</h3>
          {payments.length === 0 ? (
            <p className="text-xs text-muted-foreground py-2">No payments recorded yet.</p>
          ) : (
            <div className="divide-y divide-border/50 rounded-2xl border border-border/60 bg-secondary/20 px-4">
              {payments.map((pay) => (
                <div key={pay.id} className="py-3 flex items-center justify-between gap-3">
                  <div>
                    <p className="text-sm font-semibold text-foreground">
                      {formatLoanDate(pay.date)}
                    </p>
                    <p className="text-[11px] text-muted-foreground">Payment recorded</p>
                  </div>
                  <div className="flex items-center gap-3">
                    <span className="text-sm font-bold text-income tabular-nums">
                      {formatInrPaise(pay.amount_paise)}
                    </span>
                    <button
                      type="button"
                      onClick={() => onDeletePayment(pay.id)}
                      aria-label="Delete payment"
                      className="p-2 rounded-xl text-expense hover:bg-expense/15"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
