'use client';

import React, { useMemo, useState } from 'react';
import Link from 'next/link';
import {
  Landmark,
  Plus,
  Calculator,
  ArrowLeft,
  CheckCircle2,
} from 'lucide-react';
import { useFinance } from '@/context/finance-context';
import type { Loan } from '@/types/database';
import {
  calculateLoanSummary,
  formatInrPaise,
  formatLoanDate,
  rupeesToPaise,
} from '@/lib/loan-calculator';
import { LoanFormModal } from '@/components/loans/LoanFormModal';
import { LoanDetailModal } from '@/components/loans/LoanDetailModal';
import { EmiCalculatorView } from '@/components/loans/EmiCalculatorView';

const CHART_PALETTE = ['#9C4259', '#D4AF6A', '#B9AD9A', '#D98BA0', '#8FB39A', '#8A6A52'];

export default function LoansPage() {
  const {
    loans,
    loanPayments,
    transactions,
    upsertLoan,
    deleteLoan,
    markEmiPaid,
    addPartPayment,
    forecloseLoan,
    deleteLoanPayment,
  } = useFinance();

  const [tab, setTab] = useState<'loans' | 'calculator'>('loans');
  const [isAddOpen, setIsAddOpen] = useState(false);
  const [editingLoan, setEditingLoan] = useState<Loan | null>(null);
  const [prefillCalc, setPrefillCalc] = useState<{
    principalRupees?: string;
    ratePercent?: string;
    tenureMonths?: string;
  } | null>(null);
  const [selectedLoanId, setSelectedLoanId] = useState<string | null>(null);

  const todayIso = new Date().toISOString().split('T')[0];
  const currentMonthPrefix = todayIso.slice(0, 7);
  const horizonDate = useMemo(() => {
    const d = new Date();
    d.setDate(d.getDate() + 30);
    return d.toISOString().split('T')[0];
  }, []);

  const loanItems = useMemo(() => {
    return loans
      .map((loan) => {
        const pays = loanPayments
          .filter((p) => p.loan_id === loan.id)
          .sort((a, b) => b.date.localeCompare(a.date));
        const summary = calculateLoanSummary(loan, pays, todayIso);
        return { loan, payments: pays, summary };
      })
      .sort((a, b) => {
        if (a.summary.isClosed !== b.summary.isClosed) {
          return a.summary.isClosed ? 1 : -1;
        }
        return (a.summary.nextDueDate || '9999-99-99').localeCompare(
          b.summary.nextDueDate || '9999-99-99'
        );
      });
  }, [loans, loanPayments, todayIso]);

  const activeItems = useMemo(
    () => loanItems.filter((item) => !item.summary.isClosed),
    [loanItems]
  );

  const totalOutstandingPaise = useMemo(
    () => activeItems.reduce((sum, item) => sum + item.summary.outstandingPaise, 0),
    [activeItems]
  );

  const totalMonthlyEmiPaise = useMemo(
    () => activeItems.reduce((sum, item) => sum + item.summary.effectiveEmiPaise, 0),
    [activeItems]
  );

  const monthlyIncomePaise = useMemo(() => {
    const rupees = transactions
      .filter((t) => t.type === 'income' && t.date.startsWith(currentMonthPrefix))
      .reduce((sum, t) => sum + Number(t.amount || 0), 0);
    return rupeesToPaise(rupees);
  }, [transactions, currentMonthPrefix]);

  const emiIncomeRatioLabel = useMemo(() => {
    if (monthlyIncomePaise <= 0) return 'EMI is - of this month’s income';
    const pct = (totalMonthlyEmiPaise / monthlyIncomePaise) * 100;
    return `EMI is ${pct.toFixed(1)}% of this month’s income`;
  }, [totalMonthlyEmiPaise, monthlyIncomePaise]);

  const upcomingEmis = useMemo(() => {
    return activeItems
      .filter(
        (item) =>
          item.summary.nextDueDate &&
          item.summary.nextDueDate <= horizonDate &&
          item.summary.nextDueAmountPaise > 0
      )
      .map((item) => ({
        loan: item.loan,
        dueDate: item.summary.nextDueDate as string,
        amountPaise: item.summary.nextDueAmountPaise,
        isOverdue: item.summary.isOverdue,
      }))
      .sort((a, b) => a.dueDate.localeCompare(b.dueDate));
  }, [activeItems, horizonDate]);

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
              EMI & Loans
            </h1>
            <p className="text-sm text-muted-foreground">
              {activeItems.length} active {activeItems.length === 1 ? 'loan' : 'loans'} · Reducing-balance schedules
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2.5">
          <div className="inline-flex rounded-2xl bg-secondary/50 p-1 border border-border/60">
            <button
              type="button"
              onClick={() => setTab('loans')}
              className={`px-4 py-2 rounded-xl text-xs font-bold transition-all min-h-[38px] ${
                tab === 'loans' ? 'bg-[#D4AF6A] text-[#2A0F1A]' : 'text-muted-foreground hover:text-foreground'
              }`}
            >
              My Loans
            </button>
            <button
              type="button"
              onClick={() => setTab('calculator')}
              className={`inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-bold transition-all min-h-[38px] ${
                tab === 'calculator'
                  ? 'bg-[#D4AF6A] text-[#2A0F1A]'
                  : 'text-muted-foreground hover:text-foreground'
              }`}
            >
              <Calculator className="w-3.5 h-3.5" />
              EMI Calculator
            </button>
          </div>

          <button
            type="button"
            onClick={() => {
              setEditingLoan(null);
              setPrefillCalc(null);
              setIsAddOpen(true);
            }}
            className="inline-flex items-center gap-2 px-4 py-2.5 rounded-2xl bg-[#D4AF6A] hover:opacity-95 text-[#2A0F1A] text-sm font-bold min-h-[44px] shadow-sm"
          >
            <Plus className="w-4 h-4" />
            Add loan
          </button>
        </div>
      </div>

      {tab === 'calculator' ? (
        <EmiCalculatorView
          onSaveAsLoan={(prefill) => {
            setEditingLoan(null);
            setPrefillCalc(prefill);
            setIsAddOpen(true);
          }}
        />
      ) : (
        <>
          {/* Hero Glass Card */}
          <div className="p-6 sm:p-7 rounded-3xl fintech-card space-y-5">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div>
                <p className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
                  Total Outstanding Principal
                </p>
                <p className="text-3xl sm:text-4xl font-black text-foreground tabular-nums mt-1">
                  {formatInrPaise(totalOutstandingPaise)}
                </p>
              </div>
              <div className="flex gap-8">
                <div>
                  <p className="text-xs text-muted-foreground">Monthly EMI</p>
                  <p className="text-xl font-extrabold text-[#D4AF6A] tabular-nums">
                    {formatInrPaise(totalMonthlyEmiPaise)}
                  </p>
                </div>
                <div>
                  <p className="text-xs text-muted-foreground">Active Loans</p>
                  <p className="text-xl font-extrabold text-foreground tabular-nums">
                    {activeItems.length}
                  </p>
                </div>
              </div>
            </div>

            <div className="px-4 py-2.5 rounded-2xl bg-secondary/45 border border-border/50 inline-flex items-center gap-2 text-xs font-semibold text-foreground">
              <span>{emiIncomeRatioLabel}</span>
            </div>
          </div>

          {/* Outstanding by Loan Bar + Upcoming EMIs */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            {activeItems.length > 0 && totalOutstandingPaise > 0 && (
              <div className="lg:col-span-5 p-6 rounded-3xl fintech-card space-y-4">
                <h2 className="text-base font-bold text-foreground">Outstanding by Loan</h2>
                <div className="h-3.5 w-full rounded-full overflow-hidden flex bg-secondary">
                  {activeItems.map((item, idx) => {
                    const widthPct = (item.summary.outstandingPaise / totalOutstandingPaise) * 100;
                    return (
                      <div
                        key={item.loan.id}
                        style={{
                          width: `${Math.max(2, widthPct)}%`,
                          backgroundColor: CHART_PALETTE[idx % CHART_PALETTE.length],
                        }}
                      />
                    );
                  })}
                </div>
                <div className="space-y-2">
                  {activeItems.map((item, idx) => {
                    const pct = Math.round(
                      (item.summary.outstandingPaise / totalOutstandingPaise) * 100
                    );
                    return (
                      <div key={item.loan.id} className="flex items-center justify-between text-xs">
                        <div className="flex items-center gap-2 min-w-0">
                          <span
                            className="w-2.5 h-2.5 rounded-full shrink-0"
                            style={{ backgroundColor: CHART_PALETTE[idx % CHART_PALETTE.length] }}
                          />
                          <span className="font-semibold text-foreground truncate">{item.loan.name}</span>
                        </div>
                        <span className="text-muted-foreground tabular-nums shrink-0">
                          {formatInrPaise(item.summary.outstandingPaise)} ({pct}%)
                        </span>
                      </div>
                    );
                  })}
                </div>
              </div>
            )}

            <div
              className={`${
                activeItems.length > 0 && totalOutstandingPaise > 0
                  ? 'lg:col-span-7'
                  : 'lg:col-span-12'
              } p-6 rounded-3xl fintech-card space-y-4`}
            >
              <h2 className="text-base font-bold text-foreground">
                Upcoming EMIs (Next 30 Days)
              </h2>
              {upcomingEmis.length === 0 ? (
                <p className="text-xs text-muted-foreground py-4">
                  No EMIs due in the next 30 days.
                </p>
              ) : (
                <div className="divide-y divide-border/50">
                  {upcomingEmis.map((u) => (
                    <div
                      key={u.loan.id}
                      className="py-3 flex flex-wrap items-center justify-between gap-3"
                    >
                      <button
                        type="button"
                        onClick={() => setSelectedLoanId(u.loan.id)}
                        className="text-left min-w-0"
                      >
                        <div className="flex items-center gap-2">
                          <span className="text-sm font-bold text-foreground">{u.loan.name}</span>
                          {u.isOverdue && (
                            <span className="px-2 py-0.5 rounded-lg bg-rose-500/15 text-rose-500 text-[11px] font-bold">
                              Overdue
                            </span>
                          )}
                        </div>
                        <p
                          className={`text-xs ${
                            u.isOverdue ? 'text-rose-500 font-semibold' : 'text-muted-foreground'
                          }`}
                        >
                          Due {formatLoanDate(u.dueDate)}
                        </p>
                      </button>

                      <div className="flex items-center gap-3">
                        <span className="text-sm font-extrabold text-foreground tabular-nums">
                          {formatInrPaise(u.amountPaise)}
                        </span>
                        <button
                          type="button"
                          onClick={() =>
                            markEmiPaid(u.loan, u.amountPaise, u.dueDate, u.loan.payment_method)
                          }
                          className="inline-flex items-center gap-1 px-3.5 py-2 rounded-xl bg-[#D4AF6A]/15 hover:bg-[#D4AF6A]/25 text-[#D4AF6A] text-xs font-bold min-h-[40px]"
                        >
                          <CheckCircle2 className="w-3.5 h-3.5" />
                          Mark Paid
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>

          {/* Loans List */}
          {loanItems.length === 0 ? (
            <div className="p-10 rounded-3xl fintech-card text-center space-y-3">
              <div className="w-12 h-12 rounded-2xl bg-[#D4AF6A]/15 text-[#D4AF6A] flex items-center justify-center mx-auto">
                <Landmark className="w-6 h-6" />
              </div>
              <h3 className="text-lg font-bold text-foreground">No loans added yet</h3>
              <p className="text-xs text-muted-foreground max-w-md mx-auto">
                Add your active loans to track reducing-balance schedules, upcoming due dates, part-payments, and interest saved.
              </p>
              <button
                type="button"
                onClick={() => {
                  setEditingLoan(null);
                  setPrefillCalc(null);
                  setIsAddOpen(true);
                }}
                className="inline-flex items-center gap-1.5 px-5 py-2.5 rounded-2xl bg-[#D4AF6A] text-[#2A0F1A] text-sm font-bold min-h-[44px]"
              >
                <Plus className="w-4 h-4" />
                Add your first loan
              </button>
            </div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
              {loanItems.map(({ loan, summary }) => {
                const pct = Math.round(summary.progressFraction * 100);
                return (
                  <button
                    key={loan.id}
                    type="button"
                    onClick={() => setSelectedLoanId(loan.id)}
                    className="text-left p-6 rounded-3xl fintech-card fintech-card-hover space-y-4 transition-all"
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="flex items-center gap-3 min-w-0">
                        <div className="w-11 h-11 rounded-2xl bg-[#D4AF6A]/15 text-[#D4AF6A] flex items-center justify-center shrink-0">
                          <Landmark className="w-5 h-5" />
                        </div>
                        <div className="min-w-0">
                          <h3 className="text-base font-bold text-foreground truncate">{loan.name}</h3>
                          <p className="text-xs text-muted-foreground truncate">
                            {loan.lender} · {loan.type}
                          </p>
                        </div>
                      </div>
                      <span
                        className={`px-2.5 py-1 rounded-xl text-[11px] font-bold shrink-0 ${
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

                    <div className="grid grid-cols-3 gap-2 text-xs">
                      <div>
                        <p className="text-muted-foreground">Outstanding</p>
                        <p className="text-sm font-bold text-foreground tabular-nums">
                          {formatInrPaise(summary.outstandingPaise)}
                        </p>
                      </div>
                      <div>
                        <p className="text-muted-foreground">EMI</p>
                        <p className="text-sm font-bold text-[#D4AF6A] tabular-nums">
                          {formatInrPaise(summary.effectiveEmiPaise)}
                        </p>
                      </div>
                      <div className="text-right">
                        <p className="text-muted-foreground">
                          {summary.isClosed ? 'Closed' : 'Next Due'}
                        </p>
                        <p
                          className={`text-sm font-semibold ${
                            summary.isOverdue ? 'text-rose-500' : 'text-foreground'
                          }`}
                        >
                          {(summary.isClosed ? summary.loanFreeDate : summary.nextDueDate)
                            ? formatLoanDate(
                                (summary.isClosed ? summary.loanFreeDate : summary.nextDueDate) as string
                              )
                            : '-'}
                        </p>
                      </div>
                    </div>

                    <div className="space-y-1.5">
                      <div className="h-2 w-full rounded-full bg-secondary overflow-hidden">
                        <div
                          className={`h-full rounded-full ${
                            summary.isClosed ? 'bg-emerald-500' : 'bg-[#D4AF6A]'
                          }`}
                          style={{ width: `${Math.min(100, Math.max(0, pct))}%` }}
                        />
                      </div>
                      <div className="flex justify-between text-[11px] text-muted-foreground tabular-nums">
                        <span>{pct}% principal repaid</span>
                        <span>
                          {formatInrPaise(summary.principalPaidPaise)} /{' '}
                          {formatInrPaise(loan.principal_paise)}
                        </span>
                      </div>
                    </div>
                  </button>
                );
              })}
            </div>
          )}
        </>
      )}

      {isAddOpen && (
        <LoanFormModal
          initialLoan={editingLoan}
          prefill={prefillCalc}
          onClose={() => {
            setIsAddOpen(false);
            setEditingLoan(null);
            setPrefillCalc(null);
          }}
          onSave={async (data) => {
            await upsertLoan(data);
            setTab('loans');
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
          onMarkEmiPaid={async (amtPaise, date) => {
            await markEmiPaid(selectedItem.loan, amtPaise, date, selectedItem.loan.payment_method);
          }}
          onAddPartPayment={async (amtPaise, date, mode) => {
            await addPartPayment(selectedItem.loan, amtPaise, date, mode, selectedItem.loan.payment_method);
          }}
          onForeclose={async (amtPaise, date) => {
            await forecloseLoan(selectedItem.loan, amtPaise, date, selectedItem.loan.payment_method);
          }}
          onDeletePayment={async (paymentId) => {
            await deleteLoanPayment(paymentId, selectedItem.loan.id);
          }}
        />
      )}
    </div>
  );
}
