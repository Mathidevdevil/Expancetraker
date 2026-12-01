'use client';

import React, { useMemo, useState } from 'react';
import {
  X,
  Edit3,
  Trash2,
  CheckCircle2,
  Undo2,
  ArrowDownCircle,
  ShieldAlert,
} from 'lucide-react';
import type { Loan, LoanPayment, PartPaymentMode } from '@/types/database';
import {
  calculateLoanSummary,
  formatInrPaise,
  formatLoanDate,
  previewPartPayment,
  rupeesToPaise,
} from '@/lib/loan-calculator';

interface LoanDetailModalProps {
  loan: Loan;
  payments: LoanPayment[];
  onClose: () => void;
  onEdit: () => void;
  onDelete: () => Promise<void> | void;
  onMarkEmiPaid: (amountPaise: number, date: string) => Promise<void> | void;
  onAddPartPayment: (amountPaise: number, date: string, mode: PartPaymentMode) => Promise<void> | void;
  onForeclose: (amountPaise: number, date: string) => Promise<void> | void;
  onDeletePayment: (paymentId: string) => Promise<void> | void;
}

export function LoanDetailModal({
  loan,
  payments,
  onClose,
  onEdit,
  onDelete,
  onMarkEmiPaid,
  onAddPartPayment,
  onForeclose,
  onDeletePayment,
}: LoanDetailModalProps) {
  const todayIso = new Date().toISOString().split('T')[0];
  const summary = useMemo(() => calculateLoanSummary(loan, payments, todayIso), [loan, payments, todayIso]);

  const [showPartPayBox, setShowPartPayBox] = useState(false);
  const [ppAmount, setPpAmount] = useState('');
  const [ppDate, setPpDate] = useState(todayIso);
  const [ppMode, setPpMode] = useState<PartPaymentMode>('reduce_tenure');
  const [confirmAction, setConfirmAction] = useState<'delete' | 'foreclose' | null>(null);
  const [showAllRows, setShowAllRows] = useState(false);
  const [isMarkingEmi, setIsMarkingEmi] = useState(false);

  const ppPaise = rupeesToPaise(Number(ppAmount) || 0);
  const ppPreview = useMemo(() => {
    if (ppPaise <= 0) return null;
    return previewPartPayment(loan, payments, ppPaise, ppDate, ppMode);
  }, [loan, payments, ppPaise, ppDate, ppMode]);

  const visibleSchedule = useMemo(() => {
    if (showAllRows || summary.schedule.length <= 12) return summary.schedule;
    const nextIdx = Math.max(0, summary.schedule.findIndex((r) => r.isNextDue));
    const start = Math.max(0, nextIdx - 2);
    return summary.schedule.slice(start, start + 12);
  }, [summary.schedule, showAllRows]);

  const ringRadius = 42;
  const ringCircumference = 2 * Math.PI * ringRadius;
  const ringOffset = ringCircumference * (1 - Math.max(0, Math.min(1, summary.progressFraction)));
  const paidPct = Math.round(summary.progressFraction * 100);

  // Balance curve SVG points
  const chartPoints = useMemo(() => {
    const pts = summary.schedule.map((r) => r.closingBalancePaise);
    if (pts.length === 0) return '';
    const maxP = Math.max(1, loan.principal_paise);
    return pts
      .map((bal, i) => {
        const x = pts.length === 1 ? 300 : (i / (pts.length - 1)) * 300;
        const y = 90 - (bal / maxP) * 80;
        return `${x.toFixed(1)},${y.toFixed(1)}`;
      })
      .join(' ');
  }, [summary.schedule, loan.principal_paise]);

  const totalPayable = Math.max(1, loan.principal_paise + summary.totalInterestPayablePaise);
  const principalRatioPct = Math.round((loan.principal_paise / totalPayable) * 100);

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/65 backdrop-blur-sm"
      role="dialog"
      aria-modal="true"
      aria-label={`${loan.name} details`}
    >
      <div className="w-full max-w-4xl max-h-[92vh] overflow-y-auto rounded-3xl bg-card border border-border shadow-2xl p-6 sm:p-7 space-y-6">
        {/* Header */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <div className="flex items-center gap-2.5">
              <h2 className="text-xl sm:text-2xl font-extrabold text-foreground">{loan.name}</h2>
              <span
                className={`px-2.5 py-0.5 rounded-full text-xs font-bold ${
                  summary.isClosed
                    ? 'bg-emerald-500/15 text-emerald-500'
                    : summary.isOverdue
                    ? 'bg-rose-500/15 text-rose-500'
                    : 'bg-[#D4AF6A]/15 text-[#D4AF6A]'
                }`}
              >
                {summary.isClosed ? 'Closed' : summary.isOverdue ? 'Overdue' : 'Active'}
              </span>
            </div>
            <p className="text-xs text-muted-foreground mt-0.5">
              {loan.lender} · {loan.type} · {(loan.interest_rate_bps / 100).toFixed(2)}% p.a. · {loan.tenure_months} months
            </p>
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onEdit}
              aria-label="Edit loan"
              className="w-11 h-11 rounded-2xl bg-secondary/60 hover:bg-secondary flex items-center justify-center text-[#D4AF6A]"
            >
              <Edit3 className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={() => setConfirmAction('delete')}
              aria-label="Delete loan"
              className="w-11 h-11 rounded-2xl bg-rose-500/10 hover:bg-rose-500/20 flex items-center justify-center text-rose-500"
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
                strokeDasharray={ringCircumference}
                strokeDashoffset={ringOffset}
                strokeLinecap="round"
                className={`${summary.isClosed ? 'stroke-emerald-500' : 'stroke-[#D4AF6A]'} fill-none`}
              />
            </svg>
            <div className="absolute text-center">
              <div className="text-lg font-extrabold text-foreground tabular-nums">{paidPct}%</div>
              <div className="text-[10px] uppercase tracking-wider text-muted-foreground">Paid</div>
            </div>
          </div>

          <div className="flex-1 w-full grid grid-cols-2 sm:grid-cols-3 gap-4">
            <div>
              <p className="text-[11px] uppercase tracking-wider text-muted-foreground">Outstanding</p>
              <p className="text-lg font-extrabold text-foreground tabular-nums">
                {formatInrPaise(summary.outstandingPaise)}
              </p>
            </div>
            <div>
              <p className="text-[11px] uppercase tracking-wider text-muted-foreground">Monthly EMI</p>
              <p className="text-lg font-extrabold text-[#D4AF6A] tabular-nums">
                {formatInrPaise(summary.effectiveEmiPaise)}
              </p>
            </div>
            <div>
              <p className="text-[11px] uppercase tracking-wider text-muted-foreground">Loan-Free Date</p>
              <p className="text-sm font-bold text-foreground">
                {summary.loanFreeDate ? formatLoanDate(summary.loanFreeDate) : '-'}
              </p>
            </div>
            <div>
              <p className="text-[11px] uppercase tracking-wider text-muted-foreground">Principal Paid</p>
              <p className="text-sm font-bold text-emerald-500 tabular-nums">
                {formatInrPaise(summary.principalPaidPaise)}
              </p>
            </div>
            <div>
              <p className="text-[11px] uppercase tracking-wider text-muted-foreground">Interest Paid</p>
              <p className="text-sm font-bold text-foreground tabular-nums">
                {formatInrPaise(summary.interestPaidPaise)}
              </p>
            </div>
            <div>
              <p className="text-[11px] uppercase tracking-wider text-muted-foreground">Total Interest</p>
              <p className="text-sm font-bold text-rose-500 tabular-nums">
                {formatInrPaise(summary.totalInterestPayablePaise)}
              </p>
            </div>
          </div>
        </div>

        {/* Actions */}
        {!summary.isClosed && (
          <div className="flex flex-wrap gap-3">
            <button
              type="button"
              disabled={isMarkingEmi}
              onClick={async () => {
                if (isMarkingEmi) return;
                setIsMarkingEmi(true);
                try {
                  await onMarkEmiPaid(
                    summary.nextDueAmountPaise || summary.effectiveEmiPaise,
                    summary.nextDueDate || todayIso
                  );
                } finally {
                  setIsMarkingEmi(false);
                }
              }}
              className="px-5 py-2.5 rounded-2xl bg-[#D4AF6A] hover:opacity-95 text-[#2A0F1A] text-sm font-bold min-h-[44px] disabled:opacity-50"
            >
              {isMarkingEmi ? 'Recording...' : `Mark EMI Paid (${formatInrPaise(summary.nextDueAmountPaise || summary.effectiveEmiPaise)})`}
            </button>
            <button
              type="button"
              onClick={() => setShowPartPayBox((prev) => !prev)}
              className="inline-flex items-center gap-1.5 px-4 py-2.5 rounded-2xl bg-secondary hover:bg-secondary/80 text-foreground text-sm font-semibold min-h-[44px]"
            >
              <ArrowDownCircle className="w-4 h-4 text-[#D4AF6A]" />
              Add Part-payment
            </button>
            <button
              type="button"
              onClick={() => setConfirmAction('foreclose')}
              className="px-4 py-2.5 rounded-2xl border border-border hover:bg-secondary/50 text-foreground text-sm font-semibold min-h-[44px]"
            >
              Foreclose
            </button>
          </div>
        )}

        {/* Part-Payment Box */}
        {showPartPayBox && !summary.isClosed && (
          <div className="p-5 rounded-2xl bg-secondary/40 border border-[#D4AF6A]/40 space-y-4">
            <h3 className="text-sm font-bold text-foreground">Record Part-Payment</h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-semibold text-muted-foreground mb-1">
                  Amount (₹)
                </label>
                <input
                  type="number"
                  step="0.01"
                  value={ppAmount}
                  onChange={(e) => setPpAmount(e.target.value)}
                  placeholder="50000"
                  className="w-full px-3.5 py-2.5 rounded-xl bg-card border border-border text-sm text-foreground tabular-nums"
                />
              </div>
              <div>
                <label className="block text-xs font-semibold text-muted-foreground mb-1">
                  Date
                </label>
                <input
                  type="date"
                  value={ppDate}
                  onChange={(e) => setPpDate(e.target.value)}
                  className="w-full px-3.5 py-2.5 rounded-xl bg-card border border-border text-sm text-foreground"
                />
              </div>
            </div>
            <div className="flex flex-wrap gap-2">
              {(
                [
                  { id: 'reduce_tenure', label: 'Reduce Tenure' },
                  { id: 'reduce_emi', label: 'Reduce EMI' },
                ] as const
              ).map((m) => (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => setPpMode(m.id)}
                  className={`px-4 py-2 rounded-xl text-xs font-semibold border min-h-[40px] ${
                    ppMode === m.id
                      ? 'bg-[#D4AF6A] text-[#2A0F1A] border-[#D4AF6A]'
                      : 'bg-card text-foreground border-border'
                  }`}
                >
                  {m.label}
                </button>
              ))}
            </div>
            {ppPreview && (
              <div className="p-3.5 rounded-xl bg-emerald-500/10 border border-emerald-500/25 text-xs space-y-1">
                <p className="font-bold text-emerald-500">
                  Interest Saved: {formatInrPaise(ppPreview.interestSavedPaise)}
                </p>
                <p className="text-foreground">
                  {ppMode === 'reduce_tenure'
                    ? `Tenure reduced by ${ppPreview.monthsSaved} months (${ppPreview.newTotalMonths} total · Loan-free ${
                        ppPreview.newLoanFreeDate ? formatLoanDate(ppPreview.newLoanFreeDate) : '-'
                      })`
                    : `New monthly EMI: ${formatInrPaise(ppPreview.newEmiPaise)}`}
                </p>
              </div>
            )}
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowPartPayBox(false)}
                className="px-4 py-2 rounded-xl bg-card border border-border text-xs font-semibold text-foreground"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={ppPaise <= 0}
                onClick={async () => {
                  await onAddPartPayment(ppPaise, ppDate, ppMode);
                  setShowPartPayBox(false);
                  setPpAmount('');
                }}
                className="px-4 py-2 rounded-xl bg-[#D4AF6A] text-[#2A0F1A] text-xs font-bold disabled:opacity-50"
              >
                Confirm Part-payment
              </button>
            </div>
          </div>
        )}

        {/* Confirmation Dialogs */}
        {confirmAction === 'delete' && (
          <div className="p-4 rounded-2xl bg-rose-500/10 border border-rose-500/30 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="flex items-center gap-2.5 text-sm text-foreground">
              <ShieldAlert className="w-5 h-5 text-rose-500 shrink-0" />
              <span>Delete &quot;{loan.name}&quot;? Past linked transactions remain in your ledger.</span>
            </div>
            <div className="flex gap-2 shrink-0">
              <button
                type="button"
                onClick={() => setConfirmAction(null)}
                className="px-3.5 py-2 rounded-xl bg-card text-xs font-semibold text-foreground"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={onDelete}
                className="px-3.5 py-2 rounded-xl bg-rose-600 text-white text-xs font-bold"
              >
                Confirm Delete
              </button>
            </div>
          </div>
        )}

        {confirmAction === 'foreclose' && (
          <div className="p-4 rounded-2xl bg-[#D4AF6A]/10 border border-[#D4AF6A]/40 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <span className="text-sm text-foreground">
              Foreclose now with final payment of{' '}
              <strong>{formatInrPaise(summary.outstandingPaise)}</strong>?
            </span>
            <div className="flex gap-2 shrink-0">
              <button
                type="button"
                onClick={() => setConfirmAction(null)}
                className="px-3.5 py-2 rounded-xl bg-card text-xs font-semibold text-foreground"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={async () => {
                  await onForeclose(summary.outstandingPaise, todayIso);
                  setConfirmAction(null);
                }}
                className="px-3.5 py-2 rounded-xl bg-[#D4AF6A] text-[#2A0F1A] text-xs font-bold"
              >
                Confirm Foreclose
              </button>
            </div>
          </div>
        )}

        {/* Charts */}
        {summary.schedule.length > 0 && (
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div className="p-4 rounded-2xl bg-secondary/30 border border-border/60 space-y-2">
              <p className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
                Balance Over Time
              </p>
              <svg viewBox="0 0 300 100" className="w-full h-24 overflow-visible">
                <polyline
                  fill="none"
                  stroke="#D4AF6A"
                  strokeWidth="2.5"
                  points={`0,10 ${chartPoints}`}
                />
              </svg>
            </div>
            <div className="p-4 rounded-2xl bg-secondary/30 border border-border/60 space-y-3">
              <p className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
                Principal vs Total Interest
              </p>
              <div className="h-3.5 w-full rounded-full overflow-hidden flex bg-secondary">
                <div
                  className="bg-emerald-500 h-full"
                  style={{ width: `${principalRatioPct}%` }}
                />
                <div
                  className="bg-rose-500 h-full"
                  style={{ width: `${100 - principalRatioPct}%` }}
                />
              </div>
              <div className="flex justify-between text-xs">
                <span className="text-emerald-500 font-semibold">
                  Principal ({principalRatioPct}%): {formatInrPaise(loan.principal_paise)}
                </span>
                <span className="text-rose-500 font-semibold">
                  Interest ({100 - principalRatioPct}%): {formatInrPaise(summary.totalInterestPayablePaise)}
                </span>
              </div>
            </div>
          </div>
        )}

        {/* Payment History */}
        {payments.length > 0 && (
          <div className="space-y-2.5">
            <h3 className="text-sm font-bold text-foreground">Payment History ({payments.length})</h3>
            <div className="space-y-2">
              {payments.map((p) => (
                <div
                  key={p.id}
                  className="flex items-center justify-between px-4 py-2.5 rounded-2xl bg-secondary/30 border border-border/50 text-xs"
                >
                  <div>
                    <span className="font-bold text-foreground">{p.kind}</span>
                    {p.part_payment_mode && (
                      <span className="text-muted-foreground">
                        {' '}
                        · {p.part_payment_mode === 'reduce_emi' ? 'Reduce EMI' : 'Reduce Tenure'}
                      </span>
                    )}
                    <p className="text-muted-foreground">{formatLoanDate(p.date)}</p>
                  </div>
                  <div className="flex items-center gap-3">
                    <span className="font-bold text-emerald-500 tabular-nums">
                      {formatInrPaise(p.amount_paise)}
                    </span>
                    <button
                      type="button"
                      aria-label="Undo payment"
                      onClick={() => onDeletePayment(p.id)}
                      className="p-2 rounded-xl hover:bg-secondary text-muted-foreground"
                      title="Undo payment & remove linked transaction"
                    >
                      <Undo2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* Amortization Schedule Table */}
        <div className="space-y-2.5">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-foreground">
              Amortization Schedule ({summary.schedule.length} installments)
            </h3>
            {summary.schedule.length > 12 && (
              <button
                type="button"
                onClick={() => setShowAllRows((prev) => !prev)}
                className="text-xs font-bold text-[#D4AF6A] hover:underline"
              >
                {showAllRows ? 'Show compact window' : `Show all ${summary.schedule.length}`}
              </button>
            )}
          </div>
          <div className="overflow-x-auto rounded-2xl border border-border/70">
            <table className="w-full text-xs text-left">
              <thead className="bg-secondary/50 text-muted-foreground uppercase">
                <tr>
                  <th className="px-3 py-2.5">#</th>
                  <th className="px-3 py-2.5">Due Date</th>
                  <th className="px-3 py-2.5 text-right">Opening</th>
                  <th className="px-3 py-2.5 text-right">Interest</th>
                  <th className="px-3 py-2.5 text-right">Principal</th>
                  <th className="px-3 py-2.5 text-right">EMI</th>
                  <th className="px-3 py-2.5 text-right">Closing</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border/50 tabular-nums">
                {visibleSchedule.map((row) => (
                  <tr
                    key={row.installmentNumber}
                    className={
                      row.isNextDue
                        ? 'bg-[#D4AF6A]/15 font-semibold'
                        : row.isPaid
                        ? 'bg-emerald-500/5 text-muted-foreground'
                        : ''
                    }
                  >
                    <td className="px-3 py-2 flex items-center gap-1">
                      {row.isPaid && <CheckCircle2 className="w-3.5 h-3.5 text-emerald-500" />}
                      {row.installmentNumber}
                    </td>
                    <td className="px-3 py-2 whitespace-nowrap">{row.formattedDueDate}</td>
                    <td className="px-3 py-2 text-right">{formatInrPaise(row.openingBalancePaise)}</td>
                    <td className="px-3 py-2 text-right text-rose-500">{formatInrPaise(row.interestPaise)}</td>
                    <td className="px-3 py-2 text-right text-emerald-500">{formatInrPaise(row.principalPaise)}</td>
                    <td className="px-3 py-2 text-right font-bold">{formatInrPaise(row.emiPaise)}</td>
                    <td className="px-3 py-2 text-right">{formatInrPaise(row.closingBalancePaise)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  );
}
