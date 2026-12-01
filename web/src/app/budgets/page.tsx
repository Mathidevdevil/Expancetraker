'use client';

import React, { useState, useMemo, useEffect } from 'react';
import { useFinance } from '@/context/finance-context';
import { formatCurrency } from '@/lib/utils';
import {
  computeMonthlyBudgets,
  getCurrentIstYearMonth,
  shiftYearMonth,
} from '@/lib/finance-math';
import type { BudgetEditScope } from '@/types/database';
import { CategoryIcon } from '@/components/category-icon';
import { Modal } from '@/components/ui/modal';
import {
  AlertTriangle,
  AlertCircle,
  CheckCircle2,
  PieChart,
  Plus,
  ChevronLeft,
  ChevronRight,
  Trash2,
  Edit2,
  Repeat,
} from 'lucide-react';

export default function BudgetsPage() {
  const {
    budgets,
    categories,
    transactions,
    currency,
    setCategoryBudget,
    ensureMonthBudgetsInitialized,
    deleteBudget,
  } = useFinance();

  const initialIst = useMemo(() => getCurrentIstYearMonth(), []);
  const [selectedPeriod, setSelectedPeriod] = useState<{ year: number; month: number }>(initialIst);
  const selectedMonth = selectedPeriod.month;
  const selectedYear = selectedPeriod.year;

  const [isModalOpen, setIsModalOpen] = useState(false);
  const [editingBudgetId, setEditingBudgetId] = useState<string | null>(null);
  const [selectedCatId, setSelectedCatId] = useState('');
  const [budgetAmount, setBudgetAmount] = useState('');
  const [repeatMonthly, setRepeatMonthly] = useState(true);
  const [editScope, setEditScope] = useState<BudgetEditScope>('single_month');
  const [isSaving, setIsSaving] = useState(false);

  // Auto-copy repeating monthly limits (with 0 spent) when opening a month with no budgets yet
  useEffect(() => {
    void ensureMonthBudgetsInitialized(selectedYear, selectedMonth);
  }, [selectedYear, selectedMonth, ensureMonthBudgetsInitialized]);

  // Calculate spending & remaining per category for selected IST calendar month/year
  const budgetStats = useMemo(() => {
    const agg = computeMonthlyBudgets(budgets, transactions, selectedYear, selectedMonth);

    const items = agg.items.map((row) => {
      const cat = categories.find((c) => c.id === row.budget.category_id);
      return {
        id: row.budget.id,
        category: cat,
        budget: row.limit,
        spent: row.spent,
        remaining: row.remaining,
        overAmount: row.overAmount,
        isOverBudget: row.isOverBudget,
        repeatMonthly: row.budget.repeat_monthly !== false,
        percent: row.percent,
        status: row.status,
      };
    });

    return {
      items,
      totalBudget: agg.totalLimit,
      totalSpent: agg.totalSpent,
      totalRemaining: agg.totalRemaining,
      totalOverAmount: agg.totalOverAmount,
      overallPercent: agg.overallPercent,
    };
  }, [budgets, categories, transactions, selectedMonth, selectedYear]);

  const availableCategories = useMemo(() => {
    const budgetedCatIds = new Set(budgetStats.items.map((item) => item.category?.id).filter(Boolean));
    return categories.filter((c) => c.type === 'expense' && !budgetedCatIds.has(c.id));
  }, [categories, budgetStats.items]);

  const handlePrevMonth = () => {
    setSelectedPeriod((prev) => shiftYearMonth(prev.year, prev.month, -1));
  };

  const handleNextMonth = () => {
    setSelectedPeriod((prev) => shiftYearMonth(prev.year, prev.month, 1));
  };

  const handleSaveBudget = async (e: React.FormEvent) => {
    e.preventDefault();
    if (isSaving) return;
    const amount = parseFloat(budgetAmount);
    if (!selectedCatId || !Number.isFinite(amount) || amount <= 0) return;

    setIsSaving(true);
    try {
      await setCategoryBudget(selectedCatId, selectedMonth, selectedYear, amount, {
        repeatMonthly,
        scope: editingBudgetId ? editScope : 'single_month',
        existingId: editingBudgetId,
      });
      setIsModalOpen(false);
      setEditingBudgetId(null);
      setSelectedCatId('');
      setBudgetAmount('');
      setRepeatMonthly(true);
      setEditScope('single_month');
    } finally {
      setIsSaving(false);
    }
  };

  const openAddModal = () => {
    setEditingBudgetId(null);
    setSelectedCatId(availableCategories[0]?.id || '');
    setBudgetAmount('');
    setRepeatMonthly(true);
    setEditScope('single_month');
    setIsModalOpen(true);
  };

  const openEditModal = (item: (typeof budgetStats.items)[number]) => {
    if (!item.category) return;
    setEditingBudgetId(item.id);
    setSelectedCatId(item.category.id);
    setBudgetAmount(String(item.budget));
    setRepeatMonthly(item.repeatMonthly);
    setEditScope('single_month');
    setIsModalOpen(true);
  };

  const monthName = new Date(selectedYear, selectedMonth - 1, 1).toLocaleString('default', {
    month: 'long',
    year: 'numeric',
  });
  const isTotalOver = budgetStats.totalOverAmount > 0;
  const overallColor =
    isTotalOver || budgetStats.overallPercent >= 100
      ? 'text-rose-500'
      : budgetStats.overallPercent >= 80
      ? 'text-amber-500'
      : 'text-emerald-500';

  const overallBg =
    isTotalOver || budgetStats.overallPercent >= 100
      ? 'bg-rose-500'
      : budgetStats.overallPercent >= 80
      ? 'bg-amber-500'
      : 'bg-emerald-500';

  return (
    <div className="space-y-6 animate-in fade-in duration-300 max-w-6xl mx-auto pb-16">
      {/* Header Row */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight text-foreground">
            Budgets
          </h1>
          <p className="text-sm text-muted-foreground mt-1">
            Category spending limits and threshold alerts
          </p>
        </div>

        {/* Month Selector & Add Target */}
        <div className="flex items-center gap-3">
          <div className="flex items-center bg-secondary/80 border border-border rounded-2xl p-1">
            <button
              type="button"
              aria-label="Previous month"
              onClick={handlePrevMonth}
              className="p-1.5 rounded-xl hover:bg-card text-muted-foreground hover:text-foreground transition-colors"
            >
              <ChevronLeft className="w-4 h-4" />
            </button>
            <span className="px-3 text-xs font-bold text-foreground min-w-[130px] text-center">
              {monthName}
            </span>
            <button
              type="button"
              aria-label="Next month"
              onClick={handleNextMonth}
              className="p-1.5 rounded-xl hover:bg-card text-muted-foreground hover:text-foreground transition-colors"
            >
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>

          <button
            onClick={openAddModal}
            className="px-4 py-2.5 rounded-2xl bg-primary hover:bg-primary/90 text-primary-foreground text-xs font-semibold flex items-center gap-2 shadow-sm transition-opacity"
          >
            <Plus className="w-4 h-4 stroke-[2.5]" />
            <span>Set Target</span>
          </button>
        </div>
      </div>

      {/* Overall Health Card */}
      <div className="p-7 rounded-3xl fintech-card space-y-4">
        <div className="flex items-center justify-between">
          <span className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
            Total Monthly Budget ({monthName})
          </span>
          <span className={`text-xs font-bold ${overallColor}`}>
            {budgetStats.overallPercent.toFixed(0)}% Used
          </span>
        </div>

        <div className="flex flex-col sm:flex-row sm:items-baseline sm:justify-between gap-2">
          <div className="text-3xl sm:text-4xl font-extrabold text-foreground tabular-nums">
            {formatCurrency(budgetStats.totalSpent, currency.symbol, false)}{' '}
            <span className="text-lg text-muted-foreground font-semibold">
              / {formatCurrency(budgetStats.totalBudget, currency.symbol, false)}
            </span>
          </div>
          <div className={`text-sm font-bold tabular-nums ${isTotalOver ? 'text-rose-500' : 'text-emerald-500'}`}>
            {isTotalOver
              ? `${formatCurrency(budgetStats.totalOverAmount, currency.symbol, false)} over`
              : `${formatCurrency(Math.max(budgetStats.totalRemaining, 0), currency.symbol, false)} remaining`}
          </div>
        </div>

        {/* Slim Progress Bar */}
        <div className="h-2.5 w-full rounded-full bg-secondary overflow-hidden">
          <div
            className={`h-full rounded-full transition-all duration-500 ${overallBg}`}
            style={{ width: `${Math.min(budgetStats.overallPercent, 100)}%` }}
          />
        </div>
      </div>

      {/* Category Budgets Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        {budgetStats.items.length === 0 ? (
          <div className="col-span-2 p-12 text-center rounded-3xl fintech-card text-muted-foreground text-sm">
            No category limits set for {monthName}. Click &ldquo;Set Target&rdquo; to add one.
          </div>
        ) : (
          budgetStats.items.map((item) => {
            const isOver = item.isOverBudget || item.status === 'exceeded';
            const isWarning = !isOver && item.status === 'warning';
            const barBg = isOver ? 'bg-rose-500' : isWarning ? 'bg-amber-500' : 'bg-emerald-500';
            const statusTextColor = isOver ? 'text-rose-500' : isWarning ? 'text-amber-500' : 'text-emerald-500';

            return (
              <div key={item.id} className="p-6 rounded-3xl fintech-card space-y-4">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <CategoryIcon
                      icon={item.category?.icon || 'Tag'}
                      color={item.category?.color || '#6366F1'}
                      size={40}
                    />
                    <div>
                      <h3 className="text-base font-bold text-foreground">
                        {item.category?.name}
                      </h3>
                      <p className="text-xs text-muted-foreground flex items-center gap-1.5">
                        <span>Limit: {formatCurrency(item.budget, currency.symbol, false)}</span>
                        <span>·</span>
                        <span className="inline-flex items-center gap-1">
                          <Repeat className="w-3 h-3" />
                          {item.repeatMonthly ? 'Repeats' : 'One month'}
                        </span>
                      </p>
                    </div>
                  </div>

                  <div className="flex items-center gap-2">
                    {isOver && (
                      <span className="px-2 py-0.5 rounded-lg text-[10px] font-bold bg-rose-500/10 text-rose-500 border border-rose-500/20">
                        Over Budget
                      </span>
                    )}
                    {isWarning && (
                      <span className="px-2 py-0.5 rounded-lg text-[10px] font-bold bg-amber-500/10 text-amber-500 border border-amber-500/20">
                        80%+ Warning
                      </span>
                    )}
                    <button
                      type="button"
                      aria-label="Edit budget"
                      onClick={() => openEditModal(item)}
                      className="p-1.5 rounded-lg text-muted-foreground hover:bg-primary/10 hover:text-primary transition-colors"
                      title="Edit Budget"
                    >
                      <Edit2 className="w-4 h-4" />
                    </button>
                    <button
                      type="button"
                      aria-label="Delete budget"
                      onClick={() => deleteBudget(item.id)}
                      className="p-1.5 rounded-lg text-muted-foreground hover:bg-rose-500/10 hover:text-rose-500 transition-colors"
                      title="Delete Budget"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>

                {/* Progress bar */}
                <div className="h-2 w-full rounded-full bg-secondary overflow-hidden">
                  <div
                    className={`h-full rounded-full transition-all duration-500 ${barBg}`}
                    style={{ width: `${Math.min(item.percent, 100)}%` }}
                  />
                </div>

                <div className="flex items-center justify-between text-xs gap-2">
                  <span className="text-muted-foreground">
                    Spent: <span className="font-semibold text-foreground">{formatCurrency(item.spent, currency.symbol, false)}</span>
                  </span>
                  <span className={`font-semibold tabular-nums ${item.isOverBudget ? 'text-rose-500' : 'text-foreground'}`}>
                    {item.isOverBudget
                      ? `${formatCurrency(item.overAmount, currency.symbol, false)} over`
                      : `${formatCurrency(Math.max(item.remaining, 0), currency.symbol, false)} left`}
                  </span>
                  <span className={`font-bold ${statusTextColor}`}>
                    {item.percent.toFixed(0)}%
                  </span>
                </div>
              </div>
            );
          })
        )}
      </div>

      {/* Set / Edit Budget Modal */}
      <Modal
        isOpen={isModalOpen}
        onClose={() => {
          setIsModalOpen(false);
          setEditingBudgetId(null);
        }}
        title={editingBudgetId ? 'Edit Category Budget Target' : 'Set Category Budget Target'}
      >
        <form onSubmit={handleSaveBudget} className="space-y-4">
          <div className="space-y-1.5">
            <label className="block text-xs font-bold text-muted-foreground uppercase tracking-wider">
              Category
            </label>
            <select
              value={selectedCatId}
              onChange={(e) => setSelectedCatId(e.target.value)}
              disabled={Boolean(editingBudgetId)}
              required
              className="w-full px-3.5 py-2.5 text-sm bg-secondary/60 border border-border rounded-xl focus:ring-1 focus:ring-primary focus:outline-none text-foreground disabled:opacity-70"
            >
              <option value="">Select an expense category...</option>
              {(editingBudgetId
                ? categories.filter((c) => c.id === selectedCatId)
                : availableCategories
              ).map((c) => (
                <option key={c.id} value={c.id} className="bg-card text-foreground">
                  {c.name}
                </option>
              ))}
            </select>
          </div>

          <div className="space-y-1.5">
            <label className="block text-xs font-bold text-muted-foreground uppercase tracking-wider">
              Monthly Limit ({currency.symbol}) — {monthName}
            </label>
            <input
              type="number"
              step="any"
              placeholder="e.g. 5000"
              required
              value={budgetAmount}
              onChange={(e) => setBudgetAmount(e.target.value)}
              className="w-full px-3.5 py-2.5 text-sm bg-secondary/60 border border-border rounded-xl focus:ring-1 focus:ring-primary focus:outline-none text-foreground"
            />
          </div>

          <label className="flex items-center justify-between p-3 rounded-xl bg-secondary/40 border border-border/60 cursor-pointer">
            <div>
              <span className="text-xs font-bold text-foreground block">Repeat every month</span>
              <span className="text-[11px] text-muted-foreground">
                Copy this limit when opening future months
              </span>
            </div>
            <input
              type="checkbox"
              checked={repeatMonthly}
              onChange={(e) => setRepeatMonthly(e.target.checked)}
              className="w-4 h-4 accent-primary"
            />
          </label>

          {editingBudgetId && (
            <div className="space-y-2 p-3 rounded-xl bg-secondary/30 border border-border/60">
              <span className="block text-xs font-bold text-muted-foreground uppercase tracking-wider">
                Apply to
              </span>
              <label className="flex items-center gap-2 text-xs text-foreground cursor-pointer">
                <input
                  type="radio"
                  name="budgetEditScope"
                  checked={editScope === 'single_month'}
                  onChange={() => setEditScope('single_month')}
                  className="accent-primary"
                />
                <span>This month only ({monthName})</span>
              </label>
              <label className="flex items-center gap-2 text-xs text-foreground cursor-pointer">
                <input
                  type="radio"
                  name="budgetEditScope"
                  checked={editScope === 'future_months'}
                  onChange={() => setEditScope('future_months')}
                  className="accent-primary"
                />
                <span>This month and all future months</span>
              </label>
            </div>
          )}

          <div className="flex items-center gap-3 pt-3">
            <button
              type="button"
              onClick={() => setIsModalOpen(false)}
              className="flex-1 py-2.5 px-4 rounded-xl bg-secondary text-foreground text-xs font-semibold"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={!selectedCatId || !budgetAmount || parseFloat(budgetAmount) <= 0}
              className="flex-1 py-2.5 px-4 rounded-xl bg-primary text-primary-foreground text-xs font-semibold shadow-sm disabled:opacity-50"
            >
              Save Target
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
