'use client';

import React, { useMemo, useState } from 'react';
import Link from 'next/link';
import { Landmark, Plus, ArrowLeft } from 'lucide-react';
import { useFinance } from '@/context/finance-context';
import type { Loan } from '@/types/database';
import { calculateSimpleLoanSummary, formatInrPaise } from '@/lib/loan-calculator';
import { LoanFormModal } from '@/components/loans/LoanFormModal';
import { LoanDetailModal } from '@/components/loans/LoanDetailModal';
import { useSpendwiseTheme } from '@/components/theme-provider';

export default function LoansPage() {
  const { chartColors } = useSpendwiseTheme();
  const {
    loans,
    loanPayments,
    upsertLoan,
    deleteLoan,
    addPartPayment,
    forecloseLoan,
    deleteLoanPayment,
  } = useFinance();

  const [isAddOpen, setIsAddOpen] = useState(false);
  const [editingLoan, setEditingLoan] = useState<Loan | null>(null);
  const [selectedLoanId, setSelectedLoanId] = useState<string | null>(null);

  const loanItems = useMemo(() => {
    return loans
      .map((loan) => {
        const pays = loanPayments
          .filter((p) => p.loan_id === loan.id)
          .sort((a, b) => b.date.localeCompare(a.date));
        const summary = calculateSimpleLoanSummary(loan, pays);
        return { loan, payments: pays, summary };
      })
      .sort((a, b) => {
        if (a.summary.isClosed !== b.summary.isClosed) {
          return a.summary.isClosed ? 1 : -1;
        }
        return b.summary.remainingPaise - a.summary.remainingPaise;
      });
  }, [loans, loanPayments]);

  const activeItems = useMemo(
    () => loanItems.filter((item) => !item.summary.isClosed),
    [loanItems]
  );

  const totalLoanAmountPaise = useMemo(
    () => loanItems.reduce((sum, item) => sum + item.summary.totalAmountPaise, 0),
    [loanItems]
  );

  const totalPaidPaise = useMemo(
    () => loanItems.reduce((sum, item) => sum + item.summary.paidPaise, 0),
    [loanItems]
  );

  const totalRemainingPaise = useMemo(
    () => activeItems.reduce((sum, item) => sum + item.summary.remainingPaise, 0),
    [activeItems]
  );

  const selectedItem = loanItems.find((i) => i.loan.id === selectedLoanId) || null;

  return (
    <div className="space-y-7 max-w-6xl mx-auto">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <Link
            href="/"
            aria-label="Back to Overview"
            className="w-11 h-11 rounded-2xl bg-secondary/60 hover:bg-secondary flex items-center justify-center text-foreground"
          >
            <ArrowLeft className="w-5 h-5" />
          </Link>
          <div>
            <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight text-foreground">
              Loans
            </h1>
            <p className="text-sm text-muted-foreground">
              {activeItems.length} active {activeItems.length === 1 ? 'loan' : 'loans'}
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={() => {
            setEditingLoan(null);
            setIsAddOpen(true);
          }}
          className="inline-flex items-center gap-2 px-4 py-2.5 rounded-2xl bg-primary hover:opacity-95 text-primary-foreground text-sm font-bold min-h-[44px] shadow-sm"
        >
          <Plus className="w-4 h-4" />
          Add loan
        </button>
      </div>

      {/* Hero Summary Card */}
      <div className="p-6 sm:p-7 rounded-3xl fintech-card space-y-5">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div>
            <p className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
              Total Loan Remaining
            </p>
            <p className="text-3xl sm:text-4xl font-black text-foreground tabular-nums mt-1">
              {formatInrPaise(totalRemainingPaise)}
            </p>
          </div>
          <div className="flex gap-8">
            <div>
              <p className="text-xs text-muted-foreground">Total Loan</p>
              <p className="text-xl font-extrabold text-foreground tabular-nums">
                {formatInrPaise(totalLoanAmountPaise)}
              </p>
            </div>
            <div>
              <p className="text-xs text-muted-foreground">Total Paid</p>
              <p className="text-xl font-extrabold text-income tabular-nums">
                {formatInrPaise(totalPaidPaise)}
              </p>
            </div>
          </div>
        </div>
      </div>

      {/* Remaining by Loan Bar */}
      {activeItems.length > 0 && totalRemainingPaise > 0 && (
        <div className="p-6 rounded-3xl fintech-card space-y-4">
          <h2 className="text-base font-bold text-foreground">Remaining by Loan</h2>
          <div className="h-3.5 w-full rounded-full overflow-hidden flex bg-secondary">
            {activeItems
              .filter((i) => i.summary.remainingPaise > 0)
              .map((item, idx) => {
                const widthPct = (item.summary.remainingPaise / totalRemainingPaise) * 100;
                return (
                  <div
                    key={item.loan.id}
                    style={{
                      width: `${Math.max(2, widthPct)}%`,
                      backgroundColor: chartColors[idx % chartColors.length],
                    }}
                  />
                );
              })}
          </div>
          <div className="space-y-2">
            {activeItems
              .filter((i) => i.summary.remainingPaise > 0)
              .map((item, idx) => {
                const pct = Math.round(
                  (item.summary.remainingPaise / totalRemainingPaise) * 100
                );
                return (
                  <div key={item.loan.id} className="flex items-center justify-between text-xs">
                    <div className="flex items-center gap-2 min-w-0">
                      <span
                        className="w-2.5 h-2.5 rounded-full shrink-0"
                        style={{ backgroundColor: chartColors[idx % chartColors.length] }}
                      />
                      <span className="font-semibold text-foreground truncate">{item.loan.name}</span>
                    </div>
                    <span className="text-muted-foreground tabular-nums shrink-0">
                      {formatInrPaise(item.summary.remainingPaise)} ({pct}%)
                    </span>
                  </div>
                );
              })}
          </div>
        </div>
      )}

      {/* Loans List */}
      {loanItems.length === 0 ? (
        <div className="p-10 rounded-3xl fintech-card text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-primary/15 text-accent flex items-center justify-center mx-auto">
            <Landmark className="w-6 h-6" />
          </div>
          <h3 className="text-lg font-bold text-foreground">No loans added yet</h3>
          <p className="text-xs text-muted-foreground max-w-md mx-auto">
            Add your loans to track how much loan is remaining and record payments.
          </p>
          <button
            type="button"
            onClick={() => {
              setEditingLoan(null);
              setIsAddOpen(true);
            }}
            className="inline-flex items-center gap-1.5 px-5 py-2.5 rounded-2xl bg-primary text-primary-foreground text-sm font-bold min-h-[44px]"
          >
            <Plus className="w-4 h-4" />
            Add your first loan
          </button>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
          {loanItems.map(({ loan, summary }) => {
            const pct = Math.round(summary.progressFraction * 100);
            const cleanLender = (loan.lender || '').trim();
            return (
              <button
                key={loan.id}
                type="button"
                onClick={() => setSelectedLoanId(loan.id)}
                className="text-left p-6 rounded-3xl fintech-card fintech-card-hover space-y-4 transition-all"
              >
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-center gap-3 min-w-0">
                    <div className="w-11 h-11 rounded-2xl bg-primary/15 text-accent flex items-center justify-center shrink-0">
                      <Landmark className="w-5 h-5" />
                    </div>
                    <div className="min-w-0">
                      <h3 className="text-base font-bold text-foreground truncate">{loan.name}</h3>
                      {cleanLender && (
                        <p className="text-xs text-muted-foreground truncate">{cleanLender}</p>
                      )}
                    </div>
                  </div>
                  <span
                    className={`px-2.5 py-1 rounded-xl text-[11px] font-bold shrink-0 ${
                      summary.isClosed
                        ? 'bg-income/15 text-income'
                        : 'bg-primary/15 text-accent'
                    }`}
                  >
                    {summary.isClosed ? 'Paid Off' : 'Active'}
                  </span>
                </div>

                <div className="grid grid-cols-3 gap-2 text-xs">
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
                  <div className="text-right">
                    <p className="text-muted-foreground">Remaining</p>
                    <p
                      className={`text-sm font-bold tabular-nums ${
                        summary.isClosed ? 'text-income' : 'text-accent'
                      }`}
                    >
                      {formatInrPaise(summary.remainingPaise)}
                    </p>
                  </div>
                </div>

                <div className="space-y-1.5">
                  <div className="h-2 w-full rounded-full bg-secondary overflow-hidden">
                    <div
                      className={`h-full rounded-full ${
                        summary.isClosed ? 'bg-income' : 'bg-primary'
                      }`}
                      style={{ width: `${Math.min(100, Math.max(0, pct))}%` }}
                    />
                  </div>
                  <div className="flex justify-between text-[11px] text-muted-foreground tabular-nums">
                    <span>{pct}% paid</span>
                    <span>
                      {formatInrPaise(summary.paidPaise)} / {formatInrPaise(summary.totalAmountPaise)}
                    </span>
                  </div>
                </div>
              </button>
            );
          })}
        </div>
      )}

      {isAddOpen && (
        <LoanFormModal
          initialLoan={editingLoan}
          onClose={() => {
            setIsAddOpen(false);
            setEditingLoan(null);
          }}
          onSave={async (data) => {
            await upsertLoan(data);
          }}
        />
      )}

      {selectedItem && (
        <LoanDetailModal
          loan={selectedItem.loan}
          payments={selectedItem.payments}
          onClose={() => setSelectedLoanId(null)}
          onEdit={() => {
            setEditingLoan(selectedItem.loan);
            setSelectedLoanId(null);
            setIsAddOpen(true);
          }}
          onDelete={async () => {
            await deleteLoan(selectedItem.loan.id);
            setSelectedLoanId(null);
          }}
          onRecordPayment={async (amtPaise, date) => {
            await addPartPayment(
              selectedItem.loan,
              amtPaise,
              date,
              'reduce_tenure',
              selectedItem.loan.payment_method
            );
          }}
          onMarkPaidOff={async (remainingPaise, date) => {
            await forecloseLoan(
              selectedItem.loan,
              remainingPaise,
              date,
              selectedItem.loan.payment_method
            );
          }}
          onDeletePayment={async (paymentId) => {
            await deleteLoanPayment(paymentId, selectedItem.loan.id);
          }}
        />
      )}
    </div>
  );
}
