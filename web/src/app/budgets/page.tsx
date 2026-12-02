'use client';

import React, { useState, useMemo, useEffect, useRef } from 'react';
import { useFinance } from '@/context/finance-context';
import { formatCurrency } from '@/lib/utils';
import {
  computeBudgetPlannerSummary,
  computeMonthIncomeTotal,
  computeMonthlyBudgets,
  computeThreeMonthAverageBudgets,
  copyLastMonthBudgetRows,
  formatMonthStart,
  fromPaise,
  getCurrentIstYearMonth,
  MAX_MONTHLY_BUDGET_PAISE,
  parseBudgetAmountPaise,
  resolveBudgetMonthStart,
  sanitizeBudgetAmountInput,
  shiftYearMonth,
  splitRemainingEvenly,
  toPaise,
} from '@/lib/finance-math';
import type { BudgetEditScope, Category } from '@/types/database';
import { CategoryIcon } from '@/components/category-icon';
import { Modal } from '@/components/ui/modal';
import {
  AlertTriangle,
  ArrowLeft,
  ChevronLeft,
  ChevronRight,
  Copy,
  Edit2,
  Plus,
  Repeat,
  Split,
  Trash2,
  TrendingUp,
} from 'lucide-react';

const PREFERRED_EXPENSE_CATEGORY_ORDER = [
  'cat-bills',
  'cat-groc',
  'cat-food',
  'cat-shop',
  'cat-trans',
  'cat-edu',
  'cat-ent',
  'cat-health',
  'cat-loans-emi',
  'cat-travel',
  'cat-other-exp',
];

function formatEditableNumber(amount: number): string {
  if (!Number.isFinite(amount) || amount <= 0) return '';
  const paise = toPaise(amount);
  return paise % 100 === 0 ? String(paise / 100) : (paise / 100).toFixed(2);
}

function formatEditableFromPaise(paise: number): string {
  if (!Number.isFinite(paise) || paise <= 0) return '';
  return paise % 100 === 0 ? String(paise / 100) : (paise / 100).toFixed(2);
}

interface PlannerRowMeta {
  categoryId: string;
  name: string;
  icon: string;
  color?: string;
  isCategoryRemoved: boolean;
}

export default function BudgetsPage() {
  const {
    budgets,
    monthlyBudgetPlans,
    categories,
    transactions,
    currency,
    saveMonthlyBudgetPlanAndAllocations,
    ensureMonthBudgetsInitialized,
    deleteBudget,
  } = useFinance();

  const initialIst = useMemo(() => getCurrentIstYearMonth(), []);
  const [selectedPeriod, setSelectedPeriod] = useState<{ year: number; month: number }>(initialIst);
  const selectedMonth = selectedPeriod.month;
  const selectedYear = selectedPeriod.year;

  // Unified Add / Edit Budget Planner state
  const [isPlannerOpen, setIsPlannerOpen] = useState(false);
  const [plannerPeriod, setPlannerPeriod] = useState<{ year: number; month: number }>(initialIst);
  const [totalText, setTotalText] = useState('');
  const [amountByCat, setAmountByCat] = useState<Record<string, string>>({});
  const [repeatByCat, setRepeatByCat] = useState<Record<string, boolean>>({});
  const [avgHintText, setAvgHintText] = useState<string | null>(null);
  const [isScopeModalOpen, setIsScopeModalOpen] = useState(false);
  const [isSaving, setIsSaving] = useState(false);
  const [isPlannerDirty, setIsPlannerDirty] = useState(false);
  const [focusCategoryId, setFocusCategoryId] = useState<string | null>(null);
  const categoriesListRef = useRef<HTMLDivElement | null>(null);

  // Auto-copy repeating monthly limits & plan total when opening an unconfigured month
  useEffect(() => {
    void ensureMonthBudgetsInitialized(selectedYear, selectedMonth);
  }, [selectedYear, selectedMonth, ensureMonthBudgetsInitialized]);

  useEffect(() => {
    if (isPlannerOpen) {
      void ensureMonthBudgetsInitialized(plannerPeriod.year, plannerPeriod.month);
    }
  }, [isPlannerOpen, plannerPeriod.year, plannerPeriod.month, ensureMonthBudgetsInitialized]);

  const txCategoryFallbackName = useMemo(() => {
    const map = new Map<string, string>();
    for (const tx of transactions) {
      if (tx.category?.id && tx.category.name && !map.has(tx.category.id)) {
        map.set(tx.category.id, tx.category.name);
      }
    }
    return map;
  }, [transactions]);

  const selectedMonthStart = formatMonthStart(selectedYear, selectedMonth);
  const selectedPlan = useMemo(
    () => monthlyBudgetPlans.find((p) => p.month === selectedMonthStart) || null,
    [monthlyBudgetPlans, selectedMonthStart]
  );

  // Reactive monthly summary & category cards
  const budgetStats = useMemo(() => {
    const agg = computeMonthlyBudgets(
      budgets,
      transactions,
      selectedYear,
      selectedMonth,
      selectedPlan?.total_amount ?? null
    );

    const items = agg.items.map((row) => {
      const cat = categories.find((c) => c.id === row.budget.category_id) || null;
      const isCategoryRemoved = !cat;
      const displayName =
        cat?.name || row.budget.category?.name || txCategoryFallbackName.get(row.budget.category_id) || 'Category';
      return {
        id: row.budget.id,
        categoryId: row.budget.category_id,
        category: cat,
        displayName,
        isCategoryRemoved,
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
      planTotal: agg.planTotal,
      assignedTotal: agg.assignedTotal,
      unassigned: agg.unassigned,
      totalSpentAllExpenses: agg.totalSpentAllExpenses,
      spentOutsideBudgeted: agg.spentOutsideBudgeted,
      planRemaining: agg.planRemaining,
      planOverAmount: agg.planOverAmount,
      planPercent: agg.planPercent,
      hasExistingData: Boolean(selectedPlan) || items.length > 0,
    };
  }, [budgets, categories, transactions, selectedMonth, selectedYear, selectedPlan, txCategoryFallbackName]);

  // Build ordered planner rows for plannerPeriod
  const plannerMonthStart = formatMonthStart(plannerPeriod.year, plannerPeriod.month);
  const plannerRowsMeta = useMemo<PlannerRowMeta[]>(() => {
    const monthBudgets = budgets.filter((b) => resolveBudgetMonthStart(b) === plannerMonthStart);
    const expenseCats = [...categories]
      .filter((c) => c.type === 'expense')
      .sort((a: Category, b: Category) => {
        const idxA = PREFERRED_EXPENSE_CATEGORY_ORDER.indexOf(a.id);
        const idxB = PREFERRED_EXPENSE_CATEGORY_ORDER.indexOf(b.id);
        if (idxA >= 0 && idxB >= 0) return idxA - idxB;
        if (idxA >= 0) return -1;
        if (idxB >= 0) return 1;
        return a.name.localeCompare(b.name);
      });

    const seen = new Set<string>();
    const list: PlannerRowMeta[] = [];
    for (const c of expenseCats) {
      seen.add(c.id);
      list.push({
        categoryId: c.id,
        name: c.name,
        icon: c.icon,
        color: c.color,
        isCategoryRemoved: false,
      });
    }
    for (const b of monthBudgets) {
      if (!seen.has(b.category_id)) {
        seen.add(b.category_id);
        list.push({
          categoryId: b.category_id,
          name: b.category?.name || txCategoryFallbackName.get(b.category_id) || 'Category',
          icon: 'Tag',
          isCategoryRemoved: true,
        });
      }
    }
    return list;
  }, [categories, budgets, plannerMonthStart, txCategoryFallbackName]);

  // Populate planner form whenever opened or plannerPeriod changes
  const populatePlannerForPeriod = (year: number, month: number) => {
    const ms = formatMonthStart(year, month);
    const plan = monthlyBudgetPlans.find((p) => p.month === ms);
    const monthBudgets = budgets.filter((b) => resolveBudgetMonthStart(b) === ms);
    const mapByCat = new Map(monthBudgets.map((b) => [b.category_id, b]));
    const sumLimits = monthBudgets.reduce((acc, b) => acc + Number(b.amount || 0), 0);

    const nextTotal =
      plan && Number(plan.total_amount) > 0
        ? formatEditableNumber(Number(plan.total_amount))
        : sumLimits > 0
        ? formatEditableNumber(sumLimits)
        : '';

    const nextAmts: Record<string, string> = {};
    const nextRepeats: Record<string, boolean> = {};
    for (const c of categories.filter((cat) => cat.type === 'expense')) {
      const existing = mapByCat.get(c.id);
      nextAmts[c.id] = existing ? formatEditableNumber(Number(existing.amount)) : '';
      nextRepeats[c.id] = existing ? existing.repeat_monthly !== false : true;
    }
    for (const b of monthBudgets) {
      if (!(b.category_id in nextAmts)) {
        nextAmts[b.category_id] = formatEditableNumber(Number(b.amount));
        nextRepeats[b.category_id] = b.repeat_monthly !== false;
      }
    }

    setTotalText(nextTotal);
    setAmountByCat(nextAmts);
    setRepeatByCat(nextRepeats);
    setAvgHintText(null);
  };

  const openPlanner = (targetFocusCatId: string | null = null) => {
    setPlannerPeriod({ year: selectedYear, month: selectedMonth });
    populatePlannerForPeriod(selectedYear, selectedMonth);
    setIsPlannerDirty(false);
    setFocusCategoryId(targetFocusCatId);
    setIsPlannerOpen(true);
  };

  const switchPlannerMonth = (delta: number) => {
    const next = shiftYearMonth(plannerPeriod.year, plannerPeriod.month, delta);
    setPlannerPeriod(next);
    populatePlannerForPeriod(next.year, next.month);
    setIsPlannerDirty(false);
    setFocusCategoryId(null);
  };

  useEffect(() => {
    if (!isPlannerOpen || isPlannerDirty) return;
    populatePlannerForPeriod(plannerPeriod.year, plannerPeriod.month);
    // Keep clean initial form in sync if async recurring/plan data finishes loading before user edits
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isPlannerOpen, isPlannerDirty, plannerPeriod.year, plannerPeriod.month, budgets, monthlyBudgetPlans]);

  useEffect(() => {
    if (!isPlannerOpen || !focusCategoryId) return;
    const el = document.querySelector(`[data-testid="planner-cat-${focusCategoryId}"]`);
    if (el) {
      el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
  }, [isPlannerOpen, focusCategoryId]);

  const monthName = new Date(selectedYear, selectedMonth - 1, 1).toLocaleString('default', {
    month: 'long',
    year: 'numeric',
  });
  const plannerMonthName = new Date(plannerPeriod.year, plannerPeriod.month - 1, 1).toLocaleString('default', {
    month: 'long',
    year: 'numeric',
  });

  // Live planner computations
  const plannerIncome = useMemo(
    () => computeMonthIncomeTotal(transactions, plannerPeriod.year, plannerPeriod.month),
    [transactions, plannerPeriod.year, plannerPeriod.month]
  );

  const plannerTotalPaise = parseBudgetAmountPaise(totalText);
  const plannerDrafts = useMemo(
    () =>
      plannerRowsMeta.map((row) => ({
        categoryId: row.categoryId,
        amountPaise: parseBudgetAmountPaise(amountByCat[row.categoryId] || ''),
        repeatMonthly: repeatByCat[row.categoryId] !== false,
      })),
    [plannerRowsMeta, amountByCat, repeatByCat]
  );
  const plannerSummary = useMemo(
    () => computeBudgetPlannerSummary(plannerTotalPaise, plannerDrafts),
    [plannerTotalPaise, plannerDrafts]
  );

  const plannerHasExistingData = useMemo(() => {
    return (
      monthlyBudgetPlans.some((p) => p.month === plannerMonthStart) ||
      budgets.some((b) => resolveBudgetMonthStart(b) === plannerMonthStart)
    );
  }, [monthlyBudgetPlans, budgets, plannerMonthStart]);

  const executeSavePlan = async (scope: BudgetEditScope) => {
    if (!plannerSummary.canSave || isSaving) return;
    setIsSaving(true);
    try {
      await saveMonthlyBudgetPlanAndAllocations({
        year: plannerPeriod.year,
        month: plannerPeriod.month,
        totalPaise: plannerSummary.totalPaise,
        rows: plannerDrafts,
        scope,
      });
      setSelectedPeriod({ year: plannerPeriod.year, month: plannerPeriod.month });
      setIsScopeModalOpen(false);
      setIsPlannerOpen(false);
    } finally {
      setIsSaving(false);
    }
  };

  const handleSaveClick = (e: React.FormEvent) => {
    e.preventDefault();
    if (!plannerSummary.canSave || isSaving) return;
    if (plannerHasExistingData) {
      setIsScopeModalOpen(true);
    } else {
      void executeSavePlan('single_month');
    }
  };

  // Renders the unified Top-to-Bottom Add / Edit Budget flow
  if (isPlannerOpen) {
    const emptyCatIds = plannerDrafts.filter((d) => d.amountPaise <= 0).map((d) => d.categoryId);
    const canSplitRemaining = plannerSummary.leftToAssignPaise > 0 && emptyCatIds.length > 0;
    const barTotalPaise = Math.max(plannerSummary.totalPaise, plannerSummary.assignedPaise, 1);

    const statusText =
      plannerSummary.status === 'fully_assigned'
        ? 'Fully assigned'
        : plannerSummary.status === 'over_total'
        ? `${formatCurrency(fromPaise(plannerSummary.overTotalPaise), currency.symbol, false)} over the total`
        : formatCurrency(fromPaise(Math.max(plannerSummary.leftToAssignPaise, 0)), currency.symbol, false);

    return (
      <>
      <form onSubmit={handleSaveClick} className="space-y-5 max-w-4xl mx-auto pb-24" data-testid="budget-planner-screen">
        {/* Top Bar & Month Switcher */}
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setIsPlannerOpen(false)}
              className="p-2.5 rounded-2xl bg-secondary/80 border border-border text-muted-foreground hover:text-foreground transition-colors"
              aria-label="Back to Budgets"
            >
              <ArrowLeft className="w-4 h-4" />
            </button>
            <div>
              <h1 className="text-xl sm:text-2xl font-extrabold text-foreground">
                {plannerHasExistingData ? 'Edit Monthly Budget' : 'Create Monthly Budget'}
              </h1>
              <p className="text-xs text-muted-foreground">
                Set one monthly total, then divide it across categories
              </p>
            </div>
          </div>

          <div className="flex items-center bg-secondary/80 border border-border rounded-2xl p-1 self-start sm:self-auto">
            <button
              type="button"
              aria-label="Previous month in planner"
              onClick={() => switchPlannerMonth(-1)}
              className="p-1.5 rounded-xl hover:bg-card text-muted-foreground hover:text-foreground transition-colors"
            >
              <ChevronLeft className="w-4 h-4" />
            </button>
            <span className="px-3 text-xs font-bold text-foreground min-w-[130px] text-center" data-testid="planner-month-label">
              {plannerMonthName}
            </span>
            <button
              type="button"
              aria-label="Next month in planner"
              onClick={() => switchPlannerMonth(1)}
              className="p-1.5 rounded-xl hover:bg-card text-muted-foreground hover:text-foreground transition-colors"
            >
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>
        </div>

        {/* Step 1: Monthly Budget Total */}
        <div className="p-6 rounded-3xl fintech-card space-y-3" data-testid="step1-monthly-budget">
          <span className="text-[11px] font-bold uppercase tracking-wider text-accent block">
            Step 1 · Monthly budget
          </span>
          <label htmlFor="planner-total-input" className="block text-sm font-bold text-foreground">
            How much do you plan to spend this month?
          </label>
          <div className="relative">
            <span className="absolute left-4 top-1/2 -translate-y-1/2 text-base font-bold text-accent">
              {currency.symbol}
            </span>
            <input
              id="planner-total-input"
              data-testid="planner-total-input"
              type="text"
              inputMode="decimal"
              placeholder="e.g. 31000"
              value={totalText}
              onChange={(e) => {
                setIsPlannerDirty(true);
                setTotalText(sanitizeBudgetAmountInput(e.target.value));
              }}
              className="w-full pl-9 pr-4 py-3 text-lg font-extrabold bg-secondary/60 border border-border rounded-2xl focus:ring-2 focus:ring-accent focus:outline-none text-foreground tabular-nums"
            />
          </div>
          {plannerTotalPaise > MAX_MONTHLY_BUDGET_PAISE && (
            <p className="text-xs font-semibold text-expense">
              Maximum monthly budget allowed is {currency.symbol}1,00,00,000
            </p>
          )}
          {plannerIncome > 0 && (
            <div className="flex flex-wrap items-center justify-between gap-2 pt-1" data-testid="planner-income-hint">
              <span className="text-xs text-muted-foreground">
                Your income this month:{' '}
                <strong className="text-foreground">
                  {formatCurrency(plannerIncome, currency.symbol, false)}
                </strong>
              </span>
              <button
                type="button"
                data-testid="use-income-btn"
                onClick={() => {
                  setIsPlannerDirty(true);
                  setTotalText(formatEditableNumber(plannerIncome));
                }}
                className="px-3 py-1.5 rounded-xl bg-primary/15 text-accent hover:bg-primary/25 text-xs font-bold transition-colors"
              >
                Use my income
              </button>
            </div>
          )}
        </div>

        {/* Sticky Live Summary Card */}
        <div
          className="sticky top-3 z-20 p-5 rounded-3xl fintech-card backdrop-blur-xl shadow-lg space-y-3"
          data-testid="planner-sticky-summary"
        >
          <div className="grid grid-cols-3 gap-3 items-end">
            <div>
              <span className="text-[11px] font-semibold text-muted-foreground block">Total budget</span>
              <span className="text-base sm:text-lg font-extrabold text-foreground tabular-nums" data-testid="summary-total-val">
                {formatCurrency(fromPaise(plannerSummary.totalPaise), currency.symbol, false)}
              </span>
            </div>
            <div className="text-center">
              <span className="text-[11px] font-semibold text-muted-foreground block">
                Assigned to categories
              </span>
              <span className="text-base sm:text-lg font-bold text-foreground tabular-nums" data-testid="summary-assigned-val">
                {formatCurrency(fromPaise(plannerSummary.assignedPaise), currency.symbol, false)}
              </span>
            </div>
            <div className="text-right">
              <span className="text-[11px] font-semibold text-muted-foreground block">Left to assign</span>
              <span
                data-testid="planner-left-status"
                className={`text-sm sm:text-base font-extrabold tabular-nums ${
                  plannerSummary.status === 'over_total' ? 'text-expense' : 'text-income'
                }`}
              >
                {statusText}
              </span>
            </div>
          </div>

          {/* Segmented Allocation Bar */}
          <div
            className="h-3 w-full rounded-full bg-secondary overflow-hidden flex gap-px"
            data-testid="planner-segmented-bar"
          >
            {plannerDrafts.map((draft, idx) => {
              if (draft.amountPaise <= 0) return null;
              const pctWidth = (draft.amountPaise / barTotalPaise) * 100;
              const rowMeta = plannerRowsMeta[idx];
              const sliceStyle =
                plannerSummary.status === 'over_total'
                  ? { width: `${pctWidth}%` }
                  : {
                      width: `${pctWidth}%`,
                      backgroundColor: rowMeta?.color || 'rgb(var(--c-primary))',
                    };
              return (
                <div
                  key={draft.categoryId}
                  title={`${rowMeta?.name}: ${formatCurrency(fromPaise(draft.amountPaise), currency.symbol, false)}`}
                  style={sliceStyle}
                  className={plannerSummary.status === 'over_total' ? 'h-full bg-expense transition-all' : 'h-full transition-all'}
                />
              );
            })}
            {plannerSummary.leftToAssignPaise > 0 && (
              <div
                title={`Left to assign: ${formatCurrency(fromPaise(plannerSummary.leftToAssignPaise), currency.symbol, false)}`}
                style={{ width: `${(plannerSummary.leftToAssignPaise / barTotalPaise) * 100}%` }}
                className="h-full bg-transparent"
              />
            )}
          </div>
          {plannerSummary.leftToAssignPaise > 0 && plannerSummary.totalPaise > 0 && (
            <p className="text-[11px] text-muted-foreground">
              Empty part = Left to assign ({formatCurrency(fromPaise(plannerSummary.leftToAssignPaise), currency.symbol, false)})
            </p>
          )}
          {plannerSummary.status === 'over_total' && (
            <div
              data-testid="planner-over-banner"
              className="p-3 rounded-2xl bg-expense/10 border border-expense/35 flex flex-col sm:flex-row sm:items-center justify-between gap-2.5"
            >
              <span className="text-xs font-bold text-expense">
                {formatCurrency(fromPaise(plannerSummary.overTotalPaise), currency.symbol, false)} over the total. Choose how to resolve before saving:
              </span>
              <div className="flex items-center gap-2 shrink-0">
                <button
                  type="button"
                  data-testid="increase-total-btn"
                  onClick={() => {
                    setIsPlannerDirty(true);
                    setTotalText(formatEditableFromPaise(plannerSummary.assignedPaise));
                  }}
                  className="px-3 py-1.5 rounded-xl bg-card border border-border text-xs font-bold text-foreground hover:border-accent"
                >
                  Increase total to {formatCurrency(fromPaise(plannerSummary.assignedPaise), currency.symbol, false)}
                </button>
                <button
                  type="button"
                  data-testid="fix-amounts-btn"
                  onClick={() => categoriesListRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' })}
                  className="px-3 py-1.5 rounded-xl bg-secondary text-xs font-bold text-accent"
                >
                  Fix amounts
                </button>
              </div>
            </div>
          )}
        </div>

        {/* Helpers */}
        <div className="space-y-2">
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              data-testid="helper-copy-last-month"
              onClick={() => {
                const copied = copyLastMonthBudgetRows(budgets, plannerPeriod.year, plannerPeriod.month);
                const nextAmts: Record<string, string> = {};
                const nextRepeats: Record<string, boolean> = { ...repeatByCat };
                for (const row of plannerRowsMeta) {
                  const found = copied.get(row.categoryId);
                  nextAmts[row.categoryId] = found ? formatEditableNumber(found.amount) : '';
                  if (found) nextRepeats[row.categoryId] = found.repeatMonthly;
                }
                setAmountByCat(nextAmts);
                setRepeatByCat(nextRepeats);
                setIsPlannerDirty(true);
                setAvgHintText(copied.size === 0 ? 'No budgets found in previous month' : null);
              }}
              className="px-3.5 py-2 rounded-xl bg-secondary/80 border border-border hover:border-accent/50 text-xs font-semibold text-foreground inline-flex items-center gap-1.5 transition-colors"
            >
              <Copy className="w-3.5 h-3.5 text-accent" />
              <span>Copy last month</span>
            </button>

            <button
              type="button"
              data-testid="helper-use-average"
              onClick={() => {
                const avg = computeThreeMonthAverageBudgets(
                  transactions,
                  plannerRowsMeta.map((r) => r.categoryId),
                  plannerPeriod.year,
                  plannerPeriod.month
                );
                const nextAmts: Record<string, string> = {};
                for (const row of plannerRowsMeta) {
                  const v = avg.limitsByCategory.get(row.categoryId);
                  nextAmts[row.categoryId] = v ? formatEditableNumber(v) : '';
                }
                setAmountByCat(nextAmts);
                setIsPlannerDirty(true);
                setAvgHintText(
                  avg.totalAmount > 0
                    ? `3-month average total: ${formatCurrency(avg.totalAmount, currency.symbol, false)}`
                    : 'No prior 3-month spending data found'
                );
              }}
              className="px-3.5 py-2 rounded-xl bg-secondary/80 border border-border hover:border-accent/50 text-xs font-semibold text-foreground inline-flex items-center gap-1.5 transition-colors"
            >
              <TrendingUp className="w-3.5 h-3.5 text-accent" />
              <span>Use my average spending</span>
            </button>

            <button
              type="button"
              data-testid="helper-split-evenly"
              disabled={!canSplitRemaining}
              onClick={() => {
                const split = splitRemainingEvenly(plannerSummary.leftToAssignPaise, emptyCatIds);
                setAmountByCat((prev) => {
                  const next = { ...prev };
                  split.forEach((amt, catId) => {
                    next[catId] = formatEditableNumber(amt);
                  });
                  return next;
                });
                setIsPlannerDirty(true);
              }}
              className="px-3.5 py-2 rounded-xl bg-secondary/80 border border-border hover:border-accent/50 text-xs font-semibold text-accent inline-flex items-center gap-1.5 transition-colors disabled:opacity-45"
            >
              <Split className="w-3.5 h-3.5" />
              <span>Split evenly the remaining amount</span>
            </button>
          </div>
          {avgHintText && (
            <p className="text-xs font-semibold text-accent" data-testid="helper-avg-total">
              {avgHintText}
            </p>
          )}
        </div>

        {/* Step 2: Category Rows */}
        <div ref={categoriesListRef} className="space-y-3" data-testid="step2-categories">
          <span className="text-[11px] font-bold uppercase tracking-wider text-accent block">
            Step 2 · Divide it into categories
          </span>

          <div className="space-y-2.5">
            {plannerRowsMeta.map((row) => {
              const rawVal = amountByCat[row.categoryId] || '';
              const catPaise = parseBudgetAmountPaise(rawVal);
              const pctOfTotal =
                plannerSummary.totalPaise > 0 && catPaise > 0
                  ? Math.round((catPaise / plannerSummary.totalPaise) * 100)
                  : 0;
              const isOverRow = plannerSummary.totalPaise > 0 && catPaise > plannerSummary.totalPaise;
              const isRepeat = repeatByCat[row.categoryId] !== false;

              return (
                <div
                  key={row.categoryId}
                  data-testid={`planner-cat-${row.categoryId}`}
                  className="p-4 rounded-2xl fintech-card flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <CategoryIcon icon={row.icon} color={row.color} size={38} />
                    <div className="min-w-0">
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className="text-sm font-bold text-foreground truncate">{row.name}</span>
                        {row.isCategoryRemoved && (
                          <span className="px-2 py-0.5 rounded-md text-[10px] font-semibold bg-warning/15 text-warning border border-warning/30">
                            Category removed
                          </span>
                        )}
                      </div>
                      <span className="text-xs text-muted-foreground tabular-nums">{pctOfTotal}% of total</span>
                    </div>
                  </div>

                  <div className="flex items-center justify-between sm:justify-end gap-4">
                    <label className="inline-flex items-center gap-2 cursor-pointer text-xs text-muted-foreground">
                      <input
                        type="checkbox"
                        data-testid={`planner-cat-repeat-${row.categoryId}`}
                        checked={isRepeat}
                        onChange={(e) => {
                          setIsPlannerDirty(true);
                          setRepeatByCat((prev) => ({
                            ...prev,
                            [row.categoryId]: e.target.checked,
                          }));
                        }}
                        className="w-4 h-4 accent-primary"
                      />
                      <span>Repeat every month</span>
                    </label>

                    <div className="relative w-32">
                      <span className="absolute left-3 top-1/2 -translate-y-1/2 text-xs text-muted-foreground">
                        {currency.symbol}
                      </span>
                      <input
                        type="text"
                        inputMode="decimal"
                        data-testid={`planner-cat-input-${row.categoryId}`}
                        placeholder="0"
                        value={rawVal}
                        onChange={(e) => {
                          setIsPlannerDirty(true);
                          setAmountByCat((prev) => ({
                            ...prev,
                            [row.categoryId]: sanitizeBudgetAmountInput(e.target.value),
                          }));
                        }}
                        className={`w-full pl-7 pr-3 py-2 text-sm font-bold rounded-xl bg-secondary/60 border focus:outline-none text-right tabular-nums text-foreground ${
                          isOverRow ? 'border-expense ring-1 ring-expense' : 'border-border focus:ring-1 focus:ring-accent'
                        }`}
                      />
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        </div>

        {/* Pinned Save Footer */}
        <div className="sticky bottom-3 z-20 p-4 rounded-3xl fintech-card backdrop-blur-xl shadow-lg">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setIsPlannerOpen(false)}
              className="px-5 py-3 rounded-2xl bg-secondary text-foreground text-xs font-semibold"
            >
              Cancel
            </button>
            <button
              type="submit"
              data-testid="save-budget-btn"
              disabled={!plannerSummary.canSave || isSaving}
              className="flex-1 py-3 px-5 rounded-2xl bg-primary hover:bg-primary/90 text-primary-foreground text-sm font-bold shadow-sm disabled:opacity-45 transition-opacity"
            >
              {isSaving ? 'Saving...' : 'Save budget'}
            </button>
          </div>
        </div>
      </form>

      {/* Apply Scope Prompt when editing existing month */}
      <Modal
        isOpen={isScopeModalOpen}
        onClose={() => setIsScopeModalOpen(false)}
        title="Apply budget changes to"
      >
        <div className="space-y-4">
          <p className="text-xs text-muted-foreground">
            Choose whether to save this plan for {plannerMonthName} only or also update repeating limits in future months.
          </p>
          <div className="space-y-2.5">
            <button
              type="button"
              data-testid="apply-single-month-btn"
              onClick={() => void executeSavePlan('single_month')}
              className="w-full py-3 px-4 rounded-xl bg-primary text-primary-foreground text-xs font-bold"
            >
              This month only ({plannerMonthName})
            </button>
            <button
              type="button"
              data-testid="apply-future-months-btn"
              onClick={() => void executeSavePlan('future_months')}
              className="w-full py-3 px-4 rounded-xl bg-secondary border border-border text-accent text-xs font-bold hover:border-accent"
            >
              This month and all future months
            </button>
            <button
              type="button"
              onClick={() => setIsScopeModalOpen(false)}
              className="w-full py-2.5 px-4 rounded-xl text-muted-foreground text-xs font-semibold"
            >
              Cancel
            </button>
          </div>
        </div>
      </Modal>
      </>
    );
  }

  const isTotalOver = budgetStats.planOverAmount > 0;
  const overallColor =
    isTotalOver || budgetStats.planPercent >= 100
      ? 'text-expense'
      : budgetStats.planPercent >= 80
      ? 'text-warning'
      : 'text-income';
  const overallBg =
    isTotalOver || budgetStats.planPercent >= 100
      ? 'bg-expense'
      : budgetStats.planPercent >= 80
      ? 'bg-warning'
      : 'bg-income';

  return (
    <div className="space-y-6 animate-in fade-in duration-300 max-w-6xl mx-auto pb-16">
      {/* Header Row */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight text-foreground">
            Budgets
          </h1>
          <p className="text-sm text-muted-foreground mt-1">
            Monthly budget plan, category limits & threshold alerts
          </p>
        </div>

        <div className="flex items-center gap-3">
          <div className="flex items-center bg-secondary/80 border border-border rounded-2xl p-1">
            <button
              type="button"
              aria-label="Previous month"
              onClick={() => setSelectedPeriod((prev) => shiftYearMonth(prev.year, prev.month, -1))}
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
              onClick={() => setSelectedPeriod((prev) => shiftYearMonth(prev.year, prev.month, 1))}
              className="p-1.5 rounded-xl hover:bg-card text-muted-foreground hover:text-foreground transition-colors"
            >
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>

          <button
            type="button"
            data-testid="open-budget-planner-btn"
            onClick={() => openPlanner(null)}
            className="px-4 py-2.5 rounded-2xl bg-primary hover:bg-primary/90 text-primary-foreground text-xs font-semibold flex items-center gap-2 shadow-sm transition-opacity"
          >
            {budgetStats.hasExistingData ? (
              <Edit2 className="w-3.5 h-3.5" />
            ) : (
              <Plus className="w-4 h-4 stroke-[2.5]" />
            )}
            <span>{budgetStats.hasExistingData ? 'Edit budget' : 'Set budget'}</span>
          </button>
        </div>
      </div>

      {/* Top Monthly Summary Card */}
      <div className="p-7 rounded-3xl fintech-card space-y-4" data-testid="budgets-summary-card">
        <div className="flex items-center justify-between flex-wrap gap-2">
          <span className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
            Monthly Budget Summary ({monthName})
          </span>
          <div className="flex items-center gap-2">
            {budgetStats.unassigned > 0 && (
              <span
                data-testid="summary-unassigned-badge"
                className="px-2.5 py-0.5 rounded-lg text-xs font-semibold bg-secondary text-accent border border-border"
              >
                Unassigned {formatCurrency(budgetStats.unassigned, currency.symbol, false)}
              </span>
            )}
            <span className={`text-xs font-bold ${overallColor}`}>
              {budgetStats.planPercent.toFixed(0)}% Used
            </span>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 items-baseline">
          <div>
            <span className="text-xs text-muted-foreground block">Total budget</span>
            <span className="text-2xl sm:text-3xl font-extrabold text-foreground tabular-nums" data-testid="card-plan-total">
              {formatCurrency(budgetStats.planTotal, currency.symbol, false)}
            </span>
          </div>
          <div>
            <span className="text-xs text-muted-foreground block">Spent so far</span>
            <span className="text-2xl sm:text-3xl font-extrabold text-foreground tabular-nums" data-testid="card-total-spent">
              {formatCurrency(budgetStats.totalSpentAllExpenses, currency.symbol, false)}
            </span>
          </div>
          <div className="sm:text-right">
            <span className="text-xs text-muted-foreground block">
              {isTotalOver ? 'Over by' : 'Remaining'}
            </span>
            <span
              data-testid="card-total-remaining"
              className={`text-2xl sm:text-3xl font-extrabold tabular-nums ${isTotalOver ? 'text-expense' : 'text-income'}`}
            >
              {isTotalOver
                ? formatCurrency(budgetStats.planOverAmount, currency.symbol, false)
                : formatCurrency(Math.max(budgetStats.planRemaining, 0), currency.symbol, false)}
            </span>
          </div>
        </div>

        <div className="h-2.5 w-full rounded-full bg-secondary overflow-hidden">
          <div
            className={`h-full rounded-full transition-all duration-500 ${overallBg}`}
            style={{ width: `${Math.min(budgetStats.planPercent, 100)}%` }}
          />
        </div>

        {budgetStats.spentOutsideBudgeted > 0 && (
          <div
            data-testid="card-spent-outside"
            className="px-3.5 py-2 rounded-xl bg-warning/10 border border-warning/30 text-xs font-semibold text-warning inline-flex items-center gap-2"
          >
            <AlertTriangle className="w-4 h-4 shrink-0" />
            <span>
              Spent outside budgeted categories:{' '}
              {formatCurrency(budgetStats.spentOutsideBudgeted, currency.symbol, false)}
            </span>
          </div>
        )}
      </div>

      {/* Category Budgets Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        {budgetStats.items.length === 0 ? (
          <div className="col-span-2 p-12 text-center rounded-3xl fintech-card text-muted-foreground text-sm">
            No category limits set for {monthName}. Click &ldquo;Set budget&rdquo; to plan and divide your month.
          </div>
        ) : (
          budgetStats.items.map((item) => {
            const isOver = item.isOverBudget || item.status === 'exceeded';
            const isWarning = !isOver && item.status === 'warning';
            const barBg = isOver ? 'bg-expense' : isWarning ? 'bg-warning' : 'bg-income';
            const statusTextColor = isOver ? 'text-expense' : isWarning ? 'text-warning' : 'text-income';

            return (
              <div key={item.id} className="p-6 rounded-3xl fintech-card space-y-4">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-3 min-w-0">
                    <CategoryIcon
                      icon={item.category?.icon || 'Tag'}
                      color={item.category?.color}
                      size={40}
                    />
                    <div className="min-w-0">
                      <div className="flex items-center gap-2 flex-wrap">
                        <h3 className="text-base font-bold text-foreground truncate">{item.displayName}</h3>
                        {item.isCategoryRemoved && (
                          <span className="px-2 py-0.5 rounded-md text-[10px] font-semibold bg-warning/15 text-warning border border-warning/30">
                            Category removed
                          </span>
                        )}
                      </div>
                      <p className="text-xs text-muted-foreground inline-flex items-center gap-1">
                        <Repeat className="w-3 h-3" />
                        {item.repeatMonthly ? 'Repeats every month' : 'This month only'}
                      </p>
                    </div>
                  </div>

                  <div className="flex items-center gap-1.5 shrink-0">
                    <span className={`text-xs font-bold mr-1 ${statusTextColor}`}>
                      {item.percent.toFixed(0)}%
                    </span>
                    <button
                      type="button"
                      aria-label="Edit budget"
                      onClick={() => openPlanner(item.categoryId)}
                      className="p-1.5 rounded-lg text-muted-foreground hover:bg-primary/10 hover:text-accent transition-colors"
                      title="Edit Budget"
                    >
                      <Edit2 className="w-4 h-4" />
                    </button>
                    <button
                      type="button"
                      aria-label="Delete budget"
                      onClick={() => void deleteBudget(item.id)}
                      className="p-1.5 rounded-lg text-muted-foreground hover:bg-expense/10 hover:text-expense transition-colors"
                      title="Delete Budget"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>

                <div className="h-2 w-full rounded-full bg-secondary overflow-hidden">
                  <div
                    className={`h-full rounded-full transition-all duration-500 ${barBg}`}
                    style={{ width: `${Math.min(item.percent, 100)}%` }}
                  />
                </div>

                {/* Three clearly labelled metrics: Limit | Spent | Left or Over by */}
                <div className="grid grid-cols-3 gap-2 text-xs pt-1">
                  <div>
                    <span className="text-muted-foreground block">Limit</span>
                    <span className="font-bold text-foreground tabular-nums">
                      {formatCurrency(item.budget, currency.symbol, false)}
                    </span>
                  </div>
                  <div className="text-center">
                    <span className="text-muted-foreground block">Spent</span>
                    <span className="font-bold text-foreground tabular-nums">
                      {formatCurrency(item.spent, currency.symbol, false)}
                    </span>
                  </div>
                  <div className="text-right">
                    <span className={`block ${item.isOverBudget ? 'text-expense' : 'text-muted-foreground'}`}>
                      {item.isOverBudget ? 'Over by' : 'Left'}
                    </span>
                    <span className={`font-bold tabular-nums ${item.isOverBudget ? 'text-expense' : 'text-income'}`}>
                      {item.isOverBudget
                        ? formatCurrency(item.overAmount, currency.symbol, false)
                        : formatCurrency(Math.max(item.remaining, 0), currency.symbol, false)}
                    </span>
                  </div>
                </div>
              </div>
            );
          })
        )}
      </div>
    </div>
  );
}
