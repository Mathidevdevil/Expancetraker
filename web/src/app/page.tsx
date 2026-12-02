'use client';

import React, { useMemo, useState } from 'react';
import Link from 'next/link';
import { useFinance } from '@/context/finance-context';
import { useSpendwiseTheme } from '@/components/theme-provider';
import { formatCurrency, formatFriendlyDate, formatDate } from '@/lib/utils';
import {
  computeDashboardSummary,
  computeMonthlyBudgets,
  getCurrentIstYearMonth,
} from '@/lib/finance-math';
import { calculateLoanSummary, formatInrPaise, formatLoanDateShort } from '@/lib/loan-calculator';
import { CategoryIcon } from '@/components/category-icon';
import { EditProfileModal } from '@/components/edit-profile-modal';
import { QuickAddModal } from '@/components/quick-add-modal';
import { VoiceEntryModal, VoiceMicTrigger } from '@/components/voice-entry-modal';
import type { Transaction } from '@/types/database';
import {
  TrendingUp,
  TrendingDown,
  ArrowRight,
  Plane,
  Receipt,
  Plus,
  ShieldCheck,
  Calendar,
  Wallet,
  Landmark,
  ChevronRight,
  Edit2,
  PieChart,
} from 'lucide-react';

export default function DashboardPage() {
  const { transactions, categories, budgets, trips, loans, loanPayments, currency, userProfile } = useFinance();
  const { chartColors } = useSpendwiseTheme();
  const [isEditProfileOpen, setIsEditProfileOpen] = useState(false);
  const [isVoiceOpen, setIsVoiceOpen] = useState(false);
  const [isManualQuickAddOpen, setIsManualQuickAddOpen] = useState(false);
  const [editingTx, setEditingTx] = useState<Transaction | null>(null);

  const { year: currentYear, month: currentMonth } = useMemo(() => getCurrentIstYearMonth(), []);
  const currentDate = useMemo(() => new Date(currentYear, currentMonth - 1, 1), [currentYear, currentMonth]);

  // Statistics calculation (exact integer paise, IST calendar-date safe)
  const {
    totalBalance,
    monthlyIncome,
    monthlyExpense,
    categorySpending,
    budgetSummary,
    budgetAlerts,
    groupedTransactions,
  } = useMemo(() => {
    const summary = computeDashboardSummary(
      transactions,
      categories,
      currentYear,
      currentMonth
    );

    const budgetAgg = computeMonthlyBudgets(
      budgets,
      transactions,
      currentYear,
      currentMonth
    );

    const alerts = budgetAgg.items
      .filter((item) => item.status !== 'normal' || item.isOverBudget)
      .map((item) => {
        const cat = categories.find((c) => c.id === item.budget.category_id);
        return {
          id: item.budget.id,
          categoryName: cat?.name || 'Category',
          percent: item.percent,
          overAmount: item.overAmount,
          isOver: item.isOverBudget || item.status === 'exceeded',
        };
      });

    // Group recent transactions by friendly date
    const recent = transactions.slice(0, 10);
    const groups: { [date: string]: typeof recent } = {};
    recent.forEach((tx) => {
      const header = formatFriendlyDate(tx.date);
      if (!groups[header]) groups[header] = [];
      groups[header].push(tx);
    });

    return {
      totalBalance: summary.totalBalance,
      monthlyIncome: summary.monthlyIncome,
      monthlyExpense: summary.monthlyExpense,
      categorySpending: summary.categorySpending,
      budgetSummary: budgetAgg,
      budgetAlerts: alerts,
      groupedTransactions: groups,
    };
  }, [transactions, categories, budgets, currentMonth, currentYear]);

  // Greeting based on time
  const greeting = useMemo(() => {
    const hour = new Date().getHours();
    if (hour < 12) return 'Good morning';
    if (hour < 17) return 'Good afternoon';
    return 'Good evening';
  }, []);

  // Net flow this month
  const netSavings = monthlyIncome - monthlyExpense;
  const isPositiveNet = netSavings >= 0;

  return (
    <div className="space-y-8 animate-in fade-in duration-300 max-w-6xl mx-auto pb-16">
      {/* 1. Header Row */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <p className="text-sm font-medium text-muted-foreground">
            {greeting}, {userProfile.name} 👋
          </p>
          <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight text-foreground">
            Financial Overview
          </h1>
        </div>

        <div className="flex items-center gap-3">
          <VoiceMicTrigger
            onClick={() => setIsVoiceOpen(true)}
            label="Add transaction by voice"
          />

          <div className="px-3.5 py-1.5 rounded-full bg-secondary/80 border border-border text-xs font-semibold text-muted-foreground flex items-center gap-2">
            <ShieldCheck className="w-4 h-4 text-income" />
            <span>Supabase RLS Active</span>
          </div>

          <button
            onClick={() => setIsEditProfileOpen(true)}
            className="w-10 h-10 rounded-2xl bg-primary/15 hover:bg-primary/25 border border-primary/30 text-primary flex items-center justify-center font-bold text-sm shadow-sm transition-all hover:scale-105 active:scale-95"
            title="Edit Profile"
          >
            {userProfile.initials}
          </button>
        </div>
      </div>

      {/* First Login Empty Welcome Banner */}
      {transactions.length === 0 && (
        <div className="p-5 sm:p-6 rounded-3xl bg-secondary/40 border border-border/70 flex flex-col sm:flex-row items-center justify-between gap-4">
          <div className="flex items-center gap-4">
            <div className="w-12 h-12 rounded-2xl bg-primary/10 text-primary flex items-center justify-center shrink-0">
              <Wallet className="w-6 h-6" />
            </div>
            <div>
              <h3 className="text-sm sm:text-base font-bold text-foreground">
                Welcome to Spendwise!
              </h3>
              <p className="text-xs text-muted-foreground">
                Your workspace is empty and ready. Use the <strong>+ Quick Add</strong> button in the navigation bar to log your first income or expense.
              </p>
            </div>
          </div>
        </div>
      )}

      {/* 2. Modern 2026 Hero Balance Card */}
      <div className="p-7 sm:p-8 rounded-3xl fintech-card bg-gradient-to-b from-card to-secondary/30 relative overflow-hidden">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-6">
          <div className="space-y-3">
            <span className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
              Total Net Balance
            </span>
            <div className="text-4xl sm:text-5xl font-black tracking-tight text-foreground tabular-nums">
              {formatCurrency(totalBalance, currency.symbol)}
            </div>

            {/* Monthly Trend Indicator Pill */}
            <div className="flex items-center gap-2 pt-1">
              <span
                className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-xl text-xs font-bold ${
                  isPositiveNet
                    ? 'bg-income/10 text-income border border-income/25'
                    : 'bg-expense/10 text-expense border border-expense/25'
                }`}
              >
                {isPositiveNet ? (
                  <TrendingUp className="w-3.5 h-3.5 stroke-[2.5]" />
                ) : (
                  <TrendingDown className="w-3.5 h-3.5 stroke-[2.5]" />
                )}
                <span>
                  {isPositiveNet ? '+' : ''}
                  {formatCurrency(netSavings, currency.symbol, false)} this month
                </span>
              </span>
              <span className="text-xs text-muted-foreground">
                ({currentDate.toLocaleString('default', { month: 'short' })} flow)
              </span>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <Link
              href="/transactions"
              className="px-5 py-3 rounded-2xl bg-primary text-primary-foreground font-semibold text-sm hover:opacity-90 transition-opacity flex items-center gap-2 shadow-sm"
            >
              <span>View All Transactions</span>
              <ArrowRight className="w-4 h-4" />
            </Link>
          </div>
        </div>
      </div>

      {/* 3. Compact Stat Cards with Mini Sparklines (Income & Expense) */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-5">
        {/* Monthly Inflow */}
        <div className="p-6 rounded-3xl fintech-card fintech-card-hover space-y-4">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
              Monthly Inflow
            </span>
            <span className="w-2.5 h-2.5 rounded-full bg-income" />
          </div>
          <div className="text-2xl sm:text-3xl font-bold text-income tabular-nums">
            +{formatCurrency(monthlyIncome, currency.symbol)}
          </div>
          {/* Smooth SVG Sparkline */}
          <div className="h-8 w-full pt-1">
            <svg viewBox="0 0 100 25" className="w-full h-full stroke-income fill-none" preserveAspectRatio="none">
              <path
                d="M0,20 Q15,18 25,22 T50,12 T75,8 T100,2"
                strokeWidth="2.5"
                strokeLinecap="round"
              />
            </svg>
          </div>
        </div>

        {/* Monthly Outflow */}
        <div className="p-6 rounded-3xl fintech-card fintech-card-hover space-y-4">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
              Monthly Outflow
            </span>
            <span className="w-2.5 h-2.5 rounded-full bg-expense" />
          </div>
          <div className="text-2xl sm:text-3xl font-bold text-expense tabular-nums">
            {monthlyExpense > 0 ? '-' : ''}
            {formatCurrency(monthlyExpense, currency.symbol)}
          </div>
          {/* Smooth SVG Sparkline */}
          <div className="h-8 w-full pt-1">
            <svg viewBox="0 0 100 25" className="w-full h-full stroke-expense fill-none" preserveAspectRatio="none">
              <path
                d="M0,5 Q20,10 35,6 T65,18 T85,15 T100,23"
                strokeWidth="2.5"
                strokeLinecap="round"
              />
            </svg>
          </div>
        </div>
      </div>

      {/* 3b. Loans & EMI Summary Card (only rendered when at least 1 loan exists) */}
      {loans.length > 0 && (() => {
        const summaries = loans.map((l) =>
          calculateLoanSummary(
            l,
            loanPayments.filter((p) => p.loan_id === l.id)
          )
        );
        const activeSummaries = summaries.filter((s) => !s.isClosed);
        const totalOutstandingPaise = activeSummaries.reduce((sum, s) => sum + s.outstandingPaise, 0);
        const totalEmiPaise = activeSummaries.reduce((sum, s) => sum + s.effectiveEmiPaise, 0);
        const nextDueDates = activeSummaries
          .map((s) => s.nextDueDate)
          .filter((d): d is string => Boolean(d))
          .sort();
        const nextDueFormatted = nextDueDates[0] ? formatLoanDateShort(nextDueDates[0]) : 'Settled';
        return (
          <Link
            href="/loans"
            data-testid="overview-loans-card"
            className="block p-5 sm:p-6 rounded-3xl fintech-card fintech-card-hover transition-all"
          >
            <div className="flex items-center justify-between gap-4">
              <div className="flex items-center gap-3.5 min-w-0">
                <div className="w-11 h-11 rounded-2xl bg-primary/15 text-accent flex items-center justify-center shrink-0">
                  <Landmark className="w-5 h-5" />
                </div>
                <div className="min-w-0">
                  <p className="text-xs font-bold uppercase tracking-wider text-accent">
                    Loans & EMI
                  </p>
                  <p className="text-sm font-semibold text-foreground truncate">
                    Loans & EMI: {formatInrPaise(totalOutstandingPaise)} outstanding · {formatInrPaise(totalEmiPaise)} EMI this month · next due {nextDueFormatted}
                  </p>
                </div>
              </div>
              <ChevronRight className="w-5 h-5 text-muted-foreground shrink-0" />
            </div>
          </Link>
        );
      })()}

      {/* 3c. Current IST Month Budget Summary & Alerts (only rendered when current month has budgets) */}
      {budgetSummary.items.length > 0 && (() => {
        const isOver = budgetSummary.totalOverAmount > 0;
        const pct = budgetSummary.overallPercent;
        const barColor = isOver || pct >= 100 ? 'bg-expense' : pct >= 80 ? 'bg-warning' : 'bg-income';
        const statusColor = isOver || pct >= 100 ? 'text-expense' : pct >= 80 ? 'text-warning' : 'text-income';

        return (
          <Link
            href="/budgets"
            data-testid="overview-budgets-card"
            className="block p-5 sm:p-6 rounded-3xl fintech-card fintech-card-hover transition-all space-y-3"
          >
            <div className="flex items-center justify-between gap-4">
              <div className="flex items-center gap-3 min-w-0">
                <div className="w-10 h-10 rounded-2xl bg-primary/15 text-accent flex items-center justify-center shrink-0">
                  <PieChart className="w-5 h-5" />
                </div>
                <div className="min-w-0">
                  <p className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
                    This Month&apos;s Budget
                  </p>
                  <p className="text-sm font-semibold text-foreground truncate tabular-nums">
                    {formatCurrency(budgetSummary.totalSpent, currency.symbol, false)} spent of {formatCurrency(budgetSummary.totalLimit, currency.symbol, false)}
                  </p>
                </div>
              </div>
              <span className={`text-sm font-bold shrink-0 tabular-nums ${statusColor}`}>
                {isOver
                  ? `${formatCurrency(budgetSummary.totalOverAmount, currency.symbol, false)} over`
                  : `${formatCurrency(Math.max(budgetSummary.totalRemaining, 0), currency.symbol, false)} left`}
              </span>
            </div>

            <div className="h-2 w-full rounded-full bg-secondary overflow-hidden">
              <div
                className={`h-full rounded-full transition-all duration-500 ${barColor}`}
                style={{ width: `${Math.min(pct, 100)}%` }}
              />
            </div>

            {budgetAlerts.length > 0 && (
              <div className="flex flex-wrap gap-2 pt-1">
                {budgetAlerts.slice(0, 3).map((alert) => (
                  <span
                    key={alert.id}
                    className={`px-2.5 py-1 rounded-xl text-[11px] font-bold border ${
                      alert.isOver
                        ? 'bg-expense/10 text-expense border-expense/25'
                        : 'bg-warning/10 text-warning border-warning/25'
                    }`}
                  >
                    {alert.categoryName}:{' '}
                    {alert.isOver
                      ? `${formatCurrency(alert.overAmount, currency.symbol, false)} over`
                      : `${alert.percent.toFixed(0)}% used`}
                  </span>
                ))}
              </div>
            )}
          </Link>
        );
      })()}

      {/* 4. Category Spending Donut & Upcoming Trip */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Category Breakdown (7 cols) */}
        <div className="lg:col-span-7 p-6 rounded-3xl fintech-card space-y-5">
          <div className="flex items-center justify-between">
            <h2 className="text-base font-bold text-foreground">
              Spending by Category
            </h2>
            <Link
              href="/budgets"
              className="text-xs font-semibold text-primary hover:underline"
            >
              Manage Budgets
            </Link>
          </div>

          {categorySpending.length === 0 ? (
            <div className="py-12 text-center text-sm text-muted-foreground">
              No expenses recorded this month
            </div>
          ) : (
            <div className="space-y-4">
              {/* Donut representation & bars */}
              <div className="space-y-3">
                {categorySpending.slice(0, 5).map((cat, idx) => {
                  const seriesColor = chartColors[idx % chartColors.length];
                  return (
                  <div key={cat.id} className="space-y-1.5">
                    <div className="flex items-center justify-between text-xs">
                      <div className="flex items-center gap-2 font-medium text-foreground">
                        <span
                          className="w-2.5 h-2.5 rounded-full shrink-0"
                          style={{ backgroundColor: seriesColor }}
                        />
                        <span>{cat.name}</span>
                      </div>
                      <div className="text-muted-foreground font-semibold">
                        {formatCurrency(cat.amount, currency.symbol, false)}{' '}
                        <span className="text-[11px] font-normal text-muted-foreground/80">
                          ({cat.percentage.toFixed(0)}%)
                        </span>
                      </div>
                    </div>
                    {/* Slim progress bar */}
                    <div className="h-2 w-full rounded-full bg-secondary overflow-hidden">
                      <div
                        className="h-full rounded-full transition-all duration-500"
                        style={{
                          width: `${Math.min(cat.percentage, 100)}%`,
                          backgroundColor: seriesColor,
                        }}
                      />
                    </div>
                  </div>
                  );
                })}
              </div>
            </div>
          )}
        </div>

        {/* Upcoming Travel Plans (5 cols) */}
        <div className="lg:col-span-5 p-6 rounded-3xl fintech-card flex flex-col justify-between space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <Plane className="w-4 h-4 text-cyan-500" />
              <h2 className="text-base font-bold text-foreground">
                Upcoming Travel
              </h2>
            </div>
            <Link
              href="/trips"
              className="text-xs font-semibold text-primary hover:underline"
            >
              All Trips
            </Link>
          </div>

          {trips.length === 0 ? (
            <div className="py-10 text-center text-sm text-muted-foreground">
              No upcoming travel plans scheduled
            </div>
          ) : (
            <div className="p-4 rounded-2xl bg-secondary/50 border border-border/50 space-y-3">
              <div className="flex items-center justify-between">
                <span className="font-bold text-foreground text-base">
                  {trips[0].destination}
                </span>
                <span className="px-2.5 py-0.5 rounded-lg text-xs font-semibold bg-cyan-500/10 text-cyan-500 border border-cyan-500/20">
                  {trips[0].start_date}
                </span>
              </div>
              <p className="text-xs text-muted-foreground">
                {trips[0].notes || 'Personal vacation'}
              </p>
              <div className="flex items-center justify-between text-xs font-medium pt-2 border-t border-border">
                <span className="text-muted-foreground">Target Budget</span>
                <span className="font-bold text-foreground">
                  {formatCurrency(trips[0].budget, currency.symbol, false)}
                </span>
              </div>
            </div>
          )}

          <div className="pt-2">
            <Link
              href="/trips"
              className="w-full py-2.5 px-4 rounded-2xl bg-secondary hover:bg-secondary/80 text-foreground font-semibold text-xs flex items-center justify-center gap-2 transition-colors border border-border"
            >
              <span>Open Travel OS</span>
              <ArrowRight className="w-3.5 h-3.5" />
            </Link>
          </div>
        </div>
      </div>

      {/* 5. Recent Activity List Grouped by Date */}
      <div className="p-6 rounded-3xl fintech-card space-y-5">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Receipt className="w-4 h-4 text-primary" />
            <h2 className="text-base font-bold text-foreground">
              Recent Activity
            </h2>
          </div>
          <Link
            href="/transactions"
            className="text-xs font-semibold text-primary hover:underline"
          >
            View History
          </Link>
        </div>

        {Object.keys(groupedTransactions).length === 0 ? (
          <div className="py-12 text-center text-sm text-muted-foreground">
            No recent activity recorded
          </div>
        ) : (
          <div className="space-y-6">
            {Object.entries(groupedTransactions).map(([dateGroup, txList]) => (
              <div key={dateGroup} className="space-y-2">
                <div className="text-[11px] font-bold uppercase tracking-wider text-muted-foreground px-1">
                  {dateGroup}
                </div>
                <div className="space-y-1.5">
                  {txList.map((tx) => {
                    const cat = categories.find((c) => c.id === tx.category_id);
                    const isIncome = tx.type === 'income';

                    return (
                      <div
                        key={tx.id}
                        onClick={() => {
                          setIsManualQuickAddOpen(false);
                          setEditingTx(tx);
                        }}
                        role="button"
                        tabIndex={0}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' || e.key === ' ') {
                            e.preventDefault();
                            setIsManualQuickAddOpen(false);
                            setEditingTx(tx);
                          }
                        }}
                        className="p-3.5 rounded-2xl bg-secondary/30 hover:bg-secondary/60 transition-colors flex items-center justify-between border border-border/40 cursor-pointer"
                      >
                        <div className="flex items-center gap-3.5">
                          <CategoryIcon
                            icon={cat?.icon || 'Tag'}
                            color={cat?.color}
                            size={40}
                          />
                          <div>
                            <p className="text-sm font-semibold text-foreground">
                              {tx.note || cat?.name || 'Transaction'}
                            </p>
                            <p className="text-xs text-muted-foreground">
                              {cat?.name || 'General'} • {tx.payment_method}
                            </p>
                          </div>
                        </div>

                        <div className="flex items-center gap-2.5">
                          <div
                            className={`text-sm font-bold tabular-nums ${
                              isIncome ? 'text-income' : 'text-foreground'
                            }`}
                          >
                            {isIncome ? '+' : '-'}
                            {formatCurrency(tx.amount, currency.symbol)}
                          </div>
                          <Edit2 className="w-3.5 h-3.5 text-muted-foreground shrink-0" />
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      <EditProfileModal
        isOpen={isEditProfileOpen}
        onClose={() => setIsEditProfileOpen(false)}
      />

      <VoiceEntryModal
        isOpen={isVoiceOpen}
        onClose={() => setIsVoiceOpen(false)}
        onSwitchToManual={() => setIsManualQuickAddOpen(true)}
      />

      <QuickAddModal
        key={editingTx?.id || (isManualQuickAddOpen ? 'new' : 'closed')}
        isOpen={isManualQuickAddOpen || Boolean(editingTx)}
        onClose={() => {
          setIsManualQuickAddOpen(false);
          setEditingTx(null);
        }}
        editingTransaction={editingTx}
      />
    </div>
  );
}
