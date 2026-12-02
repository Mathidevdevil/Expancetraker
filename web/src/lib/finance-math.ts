import type { Budget, BudgetAlertLog, Category, MonthlyBudgetPlan, Transaction } from '@/types/database';

export interface YearMonthParts {
  year: number;
  month: number; // 1-12
  day: number;
}

const IST_OFFSET_MS = 5.5 * 60 * 60 * 1000;
const ISO_TZ_SUFFIX_REGEX = /T.*([Zz]|[+-]\d{2}:?\d{2})$/;

export function getCurrentIstYearMonth(now: Date = new Date()): { year: number; month: number } {
  const ist = new Date(now.getTime() + IST_OFFSET_MS);
  return {
    year: ist.getUTCFullYear(),
    month: ist.getUTCMonth() + 1,
  };
}

export function formatMonthStart(year: number, month: number): string {
  return `${year}-${String(month).padStart(2, '0')}-01`;
}

export function shiftYearMonth(year: number, month: number, deltaMonths: number): { year: number; month: number } {
  const zeroBased = year * 12 + (month - 1) + deltaMonths;
  const nextYear = Math.floor(zeroBased / 12);
  const nextMonth = ((zeroBased % 12) + 12) % 12 + 1;
  return { year: nextYear, month: nextMonth };
}

export function resolveBudgetMonthStart(budget: Pick<Budget, 'year' | 'month' | 'month_start'>): string {
  if (budget.month_start && /^\d{4}-\d{2}-\d{2}/.test(budget.month_start)) {
    const m = /^(\d{4})-(\d{2})/.exec(budget.month_start.trim());
    if (m) return `${m[1]}-${m[2]}-01`;
  }
  const safeMonth = Math.min(12, Math.max(1, budget.month || 1));
  return formatMonthStart(budget.year, safeMonth);
}

/**
 * Parses a transaction date or ISO timestamp into calendar year/month/day in IST (Asia/Kolkata, UTC+05:30).
 * - Date-only strings ("YYYY-MM-DD") are treated directly as IST calendar dates.
 * - Full ISO timestamps with timezone offset or 'Z' are converted to UTC+05:30 before extracting calendar date.
 */
export function parseIsoDateParts(rawDate: string | null | undefined): YearMonthParts | null {
  if (!rawDate) return null;
  const trimmed = String(rawDate).trim();
  if (ISO_TZ_SUFFIX_REGEX.test(trimmed)) {
    const ms = Date.parse(trimmed);
    if (!Number.isNaN(ms)) {
      const ist = new Date(ms + IST_OFFSET_MS);
      return {
        year: ist.getUTCFullYear(),
        month: ist.getUTCMonth() + 1,
        day: ist.getUTCDate(),
      };
    }
  }
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(trimmed);
  if (match) {
    const year = Number(match[1]);
    const month = Number(match[2]);
    const day = Number(match[3]);
    if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
      return { year, month, day };
    }
  }
  const fallbackMs = Date.parse(trimmed);
  if (Number.isNaN(fallbackMs)) return null;
  const ist = new Date(fallbackMs + IST_OFFSET_MS);
  return {
    year: ist.getUTCFullYear(),
    month: ist.getUTCMonth() + 1,
    day: ist.getUTCDate(),
  };
}

export function normalizeTransactionType(
  rawType: string | null | undefined
): 'income' | 'expense' | null {
  if (!rawType) return null;
  const norm = String(rawType).trim().toLowerCase();
  if (norm === 'income') return 'income';
  if (norm === 'expense') return 'expense';
  return null;
}

export function toPaise(amount: number): number {
  if (!Number.isFinite(amount) || amount <= 0) return 0;
  return Math.round(amount * 100);
}

export function fromPaise(paise: number): number {
  return Math.round(paise) / 100;
}

/**
 * Deduplicates items by `id`, keeping first appearance order while preserving the latest object data.
 */
export function deduplicateById<T extends { id: string }>(items: T[]): T[] {
  const seen = new Map<string, number>();
  const out: T[] = [];
  for (const item of items) {
    if (!item?.id) continue;
    const existingIdx = seen.get(item.id);
    if (existingIdx === undefined) {
      seen.set(item.id, out.length);
      out.push(item);
    } else {
      out[existingIdx] = item;
    }
  }
  return out;
}

export interface PeriodTotals {
  income: number;
  expense: number;
  net: number;
}

/**
 * Computes exact income, expense, and net totals in integer paise across deduplicated transactions.
 */
export function computeTotals(transactions: Transaction[]): PeriodTotals {
  const uniqueTxs = deduplicateById(transactions);
  let incomePaise = 0;
  let expensePaise = 0;

  for (const tx of uniqueTxs) {
    const type = normalizeTransactionType(tx.type);
    const paise = toPaise(Number(tx.amount));
    if (!type || paise <= 0) continue;
    if (type === 'income') incomePaise += paise;
    else expensePaise += paise;
  }

  return {
    income: fromPaise(incomePaise),
    expense: fromPaise(expensePaise),
    net: fromPaise(incomePaise - expensePaise),
  };
}

export function computeDashboardSummary(
  transactions: Transaction[],
  categories: Category[],
  targetYear: number,
  targetMonth: number
) {
  const uniqueTxs = deduplicateById(transactions);
  let totalIncomePaise = 0;
  let totalExpensePaise = 0;
  let monthIncomePaise = 0;
  let monthExpensePaise = 0;
  const spendingPaiseMap = new Map<string, number>();

  for (const tx of uniqueTxs) {
    const type = normalizeTransactionType(tx.type);
    const paise = toPaise(Number(tx.amount));
    if (!type || paise <= 0) continue;

    if (type === 'income') totalIncomePaise += paise;
    else totalExpensePaise += paise;

    const parts = parseIsoDateParts(tx.date);
    if (parts && parts.year === targetYear && parts.month === targetMonth) {
      if (type === 'income') {
        monthIncomePaise += paise;
      } else {
        monthExpensePaise += paise;
        if (tx.category_id) {
          spendingPaiseMap.set(
            tx.category_id,
            (spendingPaiseMap.get(tx.category_id) || 0) + paise
          );
        }
      }
    }
  }

  const categorySpending = Array.from(spendingPaiseMap.entries())
    .map(([catId, catPaise]) => {
      const cat = categories.find((c) => c.id === catId);
      const amount = fromPaise(catPaise);
      return {
        id: catId,
        name: cat?.name || 'Uncategorized',
        color: cat?.color || '#6366F1',
        icon: cat?.icon || 'Tag',
        amount,
        percentage: monthExpensePaise > 0 ? (catPaise / monthExpensePaise) * 100 : 0,
      };
    })
    .sort((a, b) => b.amount - a.amount);

  return {
    totalBalance: fromPaise(totalIncomePaise - totalExpensePaise),
    monthlyIncome: fromPaise(monthIncomePaise),
    monthlyExpense: fromPaise(monthExpensePaise),
    categorySpending,
  };
}

export function computeMonthlyFlow6Months(
  transactions: Transaction[],
  now: Date = new Date()
) {
  const uniqueTxs = deduplicateById(transactions);
  const map = new Map<
    string,
    { monthKey: string; label: string; incomePaise: number; expensePaise: number }
  >();

  for (let i = 5; i >= 0; i--) {
    const d = new Date(now.getFullYear(), now.getMonth() - i, 1);
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
    const label = d.toLocaleString('default', { month: 'short' });
    map.set(key, { monthKey: key, label, incomePaise: 0, expensePaise: 0 });
  }

  for (const tx of uniqueTxs) {
    const type = normalizeTransactionType(tx.type);
    const paise = toPaise(Number(tx.amount));
    if (!type || paise <= 0) continue;

    const parts = parseIsoDateParts(tx.date);
    if (!parts) continue;
    const key = `${parts.year}-${String(parts.month).padStart(2, '0')}`;
    const bucket = map.get(key);
    if (!bucket) continue;

    if (type === 'income') bucket.incomePaise += paise;
    else bucket.expensePaise += paise;
  }

  return Array.from(map.values()).map((entry) => ({
    monthKey: entry.monthKey,
    label: entry.label,
    income: fromPaise(entry.incomePaise),
    expense: fromPaise(entry.expensePaise),
  }));
}

export function computeBudgetSpendingByCategory(
  transactions: Transaction[],
  targetYear: number,
  targetMonth: number
): Map<string, number> {
  const uniqueTxs = deduplicateById(transactions);
  const paiseMap = new Map<string, number>();

  for (const tx of uniqueTxs) {
    const resolvedCatId = tx.category?.id || tx.category_id;
    if (normalizeTransactionType(tx.type) !== 'expense' || !resolvedCatId) continue;
    const paise = toPaise(Number(tx.amount));
    if (paise <= 0) continue;
    const parts = parseIsoDateParts(tx.date);
    if (parts && parts.year === targetYear && parts.month === targetMonth) {
      paiseMap.set(resolvedCatId, (paiseMap.get(resolvedCatId) || 0) + paise);
    }
  }

  const out = new Map<string, number>();
  paiseMap.forEach((p, catId) => out.set(catId, fromPaise(p)));
  return out;
}

export interface MonthlyBudgetItemComputation {
  budget: Budget;
  monthStart: string;
  limit: number;
  spent: number;
  remaining: number; // limit - spent (negative if over)
  overAmount: number; // > 0 when spent > limit
  percent: number;
  status: 'normal' | 'warning' | 'exceeded';
  isOverBudget: boolean;
}

export interface MonthlyBudgetsAggregate {
  monthStart: string;
  items: MonthlyBudgetItemComputation[];
  totalLimit: number;
  totalSpent: number;
  totalRemaining: number;
  totalOverAmount: number;
  overallPercent: number;
  planTotal: number;
  assignedTotal: number;
  unassigned: number;
  totalSpentAllExpenses: number;
  spentOutsideBudgeted: number;
  planRemaining: number;
  planOverAmount: number;
  planPercent: number;
}

export const MAX_MONTHLY_BUDGET_RUPEES = 10_000_000;
export const MAX_MONTHLY_BUDGET_PAISE = 1_000_000_000;

export type BudgetPlannerStatus = 'empty' | 'partly_assigned' | 'fully_assigned' | 'over_total';

export interface BudgetPlannerRowDraft {
  categoryId: string;
  amountPaise: number;
  repeatMonthly?: boolean;
}

export interface BudgetPlannerSummary {
  totalPaise: number;
  assignedPaise: number;
  leftToAssignPaise: number;
  overTotalPaise: number;
  assignedCount: number;
  status: BudgetPlannerStatus;
  canSave: boolean;
  isTotalValid: boolean;
  hasCategoryOverLimit: boolean;
}

export function sanitizeBudgetAmountInput(raw: string): string {
  const cleaned = String(raw || '').replace(/,/g, '').replace(/₹/g, '').replace(/-/g, '').trim();
  let out = '';
  let seenDot = false;
  let decimalsAfterDot = 0;
  for (const ch of cleaned) {
    if (ch >= '0' && ch <= '9') {
      if (seenDot) {
        if (decimalsAfterDot < 2) {
          out += ch;
          decimalsAfterDot += 1;
        }
      } else {
        out += ch;
      }
    } else if (ch === '.' && !seenDot) {
      seenDot = true;
      if (out.length === 0) out += '0';
      out += '.';
    }
  }
  return out;
}

export function parseBudgetAmountPaise(raw: string): number {
  const sanitized = sanitizeBudgetAmountInput(raw);
  if (!sanitized) return 0;
  const num = Number(sanitized);
  if (!Number.isFinite(num) || num <= 0) return 0;
  return toPaise(num);
}

export function computeMonthIncomeTotal(
  transactions: Transaction[],
  targetYear: number,
  targetMonth: number
): number {
  let paiseSum = 0;
  for (const tx of deduplicateById(transactions)) {
    if (normalizeTransactionType(tx.type) !== 'income') continue;
    const paise = toPaise(Number(tx.amount));
    if (paise <= 0) continue;
    const parts = parseIsoDateParts(tx.date);
    if (parts && parts.year === targetYear && parts.month === targetMonth) {
      paiseSum += paise;
    }
  }
  return fromPaise(paiseSum);
}

export function computeMonthAllExpensesPaise(
  transactions: Transaction[],
  targetYear: number,
  targetMonth: number
): number {
  let paiseSum = 0;
  for (const tx of deduplicateById(transactions)) {
    if (normalizeTransactionType(tx.type) !== 'expense') continue;
    const paise = toPaise(Number(tx.amount));
    if (paise <= 0) continue;
    const parts = parseIsoDateParts(tx.date);
    if (parts && parts.year === targetYear && parts.month === targetMonth) {
      paiseSum += paise;
    }
  }
  return paiseSum;
}

export function computeMonthlyBudgets(
  budgets: Budget[],
  transactions: Transaction[],
  targetYear: number,
  targetMonth: number,
  explicitPlanTotal?: number | null
): MonthlyBudgetsAggregate {
  const monthStart = formatMonthStart(targetYear, targetMonth);
  const dedupedBudgets = new Map<string, Budget>();
  for (const b of deduplicateById(budgets)) {
    if (resolveBudgetMonthStart(b) === monthStart) {
      dedupedBudgets.set(b.category_id, b);
    }
  }

  const spentMap = computeBudgetSpendingByCategory(transactions, targetYear, targetMonth);
  const allExpensesPaise = computeMonthAllExpensesPaise(transactions, targetYear, targetMonth);

  let totalLimitPaise = 0;
  let totalSpentPaise = 0;

  const items: MonthlyBudgetItemComputation[] = Array.from(dedupedBudgets.values()).map((b) => {
    const limitPaise = toPaise(Number(b.amount));
    const spentPaise = toPaise(spentMap.get(b.category_id) || 0);
    const remainingPaise = limitPaise - spentPaise;
    const overPaise = spentPaise > limitPaise ? spentPaise - limitPaise : 0;
    const percent = limitPaise > 0 ? (spentPaise / limitPaise) * 100 : 0;
    const isOverBudget = spentPaise > limitPaise;
    const status: 'normal' | 'warning' | 'exceeded' =
      percent >= 100 ? 'exceeded' : percent >= 80 ? 'warning' : 'normal';

    totalLimitPaise += limitPaise;
    totalSpentPaise += spentPaise;

    return {
      budget: {
        ...b,
        month_start: monthStart,
        repeat_monthly: b.repeat_monthly !== false,
      },
      monthStart,
      limit: fromPaise(limitPaise),
      spent: fromPaise(spentPaise),
      remaining: fromPaise(remainingPaise),
      overAmount: fromPaise(overPaise),
      percent,
      status,
      isOverBudget,
    };
  });

  const totalRemainingPaise = totalLimitPaise - totalSpentPaise;
  const totalOverPaise = totalSpentPaise > totalLimitPaise ? totalSpentPaise - totalLimitPaise : 0;
  const overallPercent = totalLimitPaise > 0 ? (totalSpentPaise / totalLimitPaise) * 100 : 0;

  const explicitPlanPaise = explicitPlanTotal && explicitPlanTotal > 0 ? toPaise(explicitPlanTotal) : 0;
  const planTotalPaise = explicitPlanPaise > 0 ? explicitPlanPaise : totalLimitPaise;
  const unassignedPaise = planTotalPaise > totalLimitPaise ? planTotalPaise - totalLimitPaise : 0;
  const spentOutsidePaise = allExpensesPaise > totalSpentPaise ? allExpensesPaise - totalSpentPaise : 0;
  const planRemainingPaise = planTotalPaise - allExpensesPaise;
  const planOverPaise = allExpensesPaise > planTotalPaise ? allExpensesPaise - planTotalPaise : 0;
  const planPercent = planTotalPaise > 0 ? (allExpensesPaise / planTotalPaise) * 100 : 0;

  return {
    monthStart,
    items,
    totalLimit: fromPaise(totalLimitPaise),
    totalSpent: fromPaise(totalSpentPaise),
    totalRemaining: fromPaise(totalRemainingPaise),
    totalOverAmount: fromPaise(totalOverPaise),
    overallPercent,
    planTotal: fromPaise(planTotalPaise),
    assignedTotal: fromPaise(totalLimitPaise),
    unassigned: fromPaise(unassignedPaise),
    totalSpentAllExpenses: fromPaise(allExpensesPaise),
    spentOutsideBudgeted: fromPaise(spentOutsidePaise),
    planRemaining: fromPaise(planRemainingPaise),
    planOverAmount: fromPaise(planOverPaise),
    planPercent,
  };
}

export function computeBudgetPlannerSummary(
  totalPaise: number,
  rows: BudgetPlannerRowDraft[]
): BudgetPlannerSummary {
  let assignedPaise = 0;
  let assignedCount = 0;
  let hasCategoryOverLimit = false;
  for (const row of rows) {
    if (row.amountPaise > 0) {
      assignedPaise += row.amountPaise;
      assignedCount += 1;
      if (totalPaise > 0 && row.amountPaise > totalPaise) {
        hasCategoryOverLimit = true;
      }
    }
  }
  const isTotalValid = totalPaise > 0 && totalPaise <= MAX_MONTHLY_BUDGET_PAISE;
  const leftToAssignPaise = totalPaise - assignedPaise;
  const overTotalPaise = leftToAssignPaise < 0 ? -leftToAssignPaise : 0;
  const status: BudgetPlannerStatus =
    !isTotalValid || assignedCount === 0
      ? 'empty'
      : leftToAssignPaise < 0
      ? 'over_total'
      : leftToAssignPaise === 0
      ? 'fully_assigned'
      : 'partly_assigned';

  const canSave = isTotalValid && assignedCount > 0 && leftToAssignPaise >= 0;
  return {
    totalPaise,
    assignedPaise,
    leftToAssignPaise,
    overTotalPaise,
    assignedCount,
    status,
    canSave,
    isTotalValid,
    hasCategoryOverLimit,
  };
}

export function copyLastMonthBudgetRows(
  allBudgets: Budget[],
  targetYear: number,
  targetMonth: number
): Map<string, { amount: number; repeatMonthly: boolean }> {
  const prev = shiftYearMonth(targetYear, targetMonth, -1);
  const prevStart = formatMonthStart(prev.year, prev.month);
  const out = new Map<string, { amount: number; repeatMonthly: boolean }>();
  for (const b of deduplicateById(allBudgets)) {
    if (resolveBudgetMonthStart(b) === prevStart && Number(b.amount) > 0) {
      out.set(b.category_id, {
        amount: Number(b.amount),
        repeatMonthly: b.repeat_monthly !== false,
      });
    }
  }
  return out;
}

export function computeThreeMonthAverageBudgets(
  transactions: Transaction[],
  categoryIds: string[],
  targetYear: number,
  targetMonth: number
): { limitsByCategory: Map<string, number>; totalAmount: number } {
  const priorKeys = new Set<string>();
  for (let i = 1; i <= 3; i++) {
    const p = shiftYearMonth(targetYear, targetMonth, -i);
    priorKeys.add(`${p.year}-${String(p.month).padStart(2, '0')}`);
  }

  const catSet = new Set(categoryIds);
  const sumPaiseByCat = new Map<string, number>();
  for (const tx of deduplicateById(transactions)) {
    if (normalizeTransactionType(tx.type) !== 'expense') continue;
    const catId = tx.category?.id || tx.category_id;
    if (!catId || !catSet.has(catId)) continue;
    const paise = toPaise(Number(tx.amount));
    if (paise <= 0) continue;
    const parts = parseIsoDateParts(tx.date);
    if (!parts) continue;
    const key = `${parts.year}-${String(parts.month).padStart(2, '0')}`;
    if (!priorKeys.has(key)) continue;
    sumPaiseByCat.set(catId, (sumPaiseByCat.get(catId) || 0) + paise);
  }

  const limitsByCategory = new Map<string, number>();
  let totalPaise = 0;
  for (const catId of categoryIds) {
    const sumPaise = sumPaiseByCat.get(catId) || 0;
    if (sumPaise <= 0) continue;
    const avgPaise = sumPaise / 3;
    const rounded100Paise = Math.floor((avgPaise + 5000) / 10000) * 10000;
    if (rounded100Paise > 0) {
      limitsByCategory.set(catId, fromPaise(rounded100Paise));
      totalPaise += rounded100Paise;
    }
  }

  return {
    limitsByCategory,
    totalAmount: fromPaise(totalPaise),
  };
}

export function splitRemainingEvenly(
  leftToAssignPaise: number,
  emptyCategoryIds: string[]
): Map<string, number> {
  const out = new Map<string, number>();
  if (leftToAssignPaise <= 0 || emptyCategoryIds.length === 0) return out;
  const count = emptyCategoryIds.length;
  if (leftToAssignPaise % 100 === 0) {
    const totalRupees = leftToAssignPaise / 100;
    const base = Math.floor(totalRupees / count);
    const rem = totalRupees % count;
    emptyCategoryIds.forEach((catId, idx) => {
      out.set(catId, base + (idx < rem ? 1 : 0));
    });
  } else {
    const base = Math.floor(leftToAssignPaise / count);
    const rem = leftToAssignPaise % count;
    emptyCategoryIds.forEach((catId, idx) => {
      out.set(catId, fromPaise(base + (idx < rem ? 1 : 0)));
    });
  }
  return out;
}

export function planLegacyMonthlyBudgetPlans(
  existingBudgets: Budget[],
  existingPlans: MonthlyBudgetPlan[],
  userId: string,
  createId: () => string = () =>
    typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `plan-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
  createdAt: string = new Date().toISOString()
): MonthlyBudgetPlan[] {
  const uniqueBudgets = deduplicateById(existingBudgets);
  if (uniqueBudgets.length === 0) return [];
  const existingMonths = new Set(existingPlans.map((p) => p.month));
  const sumPaiseByMonth = new Map<string, number>();
  let fallbackUserId = userId;

  for (const b of uniqueBudgets) {
    const ms = resolveBudgetMonthStart(b);
    if (!fallbackUserId && b.user_id) fallbackUserId = b.user_id;
    const p = toPaise(Number(b.amount));
    if (p > 0) {
      sumPaiseByMonth.set(ms, (sumPaiseByMonth.get(ms) || 0) + p);
    }
  }

  const additions: MonthlyBudgetPlan[] = [];
  sumPaiseByMonth.forEach((sumPaise, monthStart) => {
    if (!existingMonths.has(monthStart) && sumPaise > 0) {
      additions.push({
        id: createId(),
        user_id: fallbackUserId,
        month: monthStart,
        total_amount: fromPaise(Math.min(sumPaise, MAX_MONTHLY_BUDGET_PAISE)),
        created_at: createdAt,
        updated_at: createdAt,
      });
    }
  });
  return additions;
}

/**
 * Copies repeating category limits (never spent amounts) from the latest earlier month
 * when targetYear/targetMonth has no budgets configured yet.
 */
export function planRecurringMonthBudgets(
  allBudgets: Budget[],
  targetYear: number,
  targetMonth: number,
  userId: string,
  createId: () => string = () =>
    typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `budget-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
  createdAt: string = new Date().toISOString()
): Budget[] {
  const targetStart = formatMonthStart(targetYear, targetMonth);
  const uniqueBudgets = deduplicateById(allBudgets);
  if (uniqueBudgets.some((b) => resolveBudgetMonthStart(b) === targetStart)) {
    return [];
  }

  const priorBudgets = uniqueBudgets.filter((b) => resolveBudgetMonthStart(b) < targetStart);
  if (priorBudgets.length === 0) return [];

  let latestPriorStart = '';
  for (const b of priorBudgets) {
    const ms = resolveBudgetMonthStart(b);
    if (ms > latestPriorStart) latestPriorStart = ms;
  }

  const seenCats = new Set<string>();
  const copies: Budget[] = [];
  for (const src of priorBudgets) {
    if (resolveBudgetMonthStart(src) !== latestPriorStart) continue;
    if (src.repeat_monthly === false) continue;
    if (seenCats.has(src.category_id)) continue;
    seenCats.add(src.category_id);
    copies.push({
      id: createId(),
      user_id: userId || src.user_id,
      category_id: src.category_id,
      month: targetMonth,
      year: targetYear,
      month_start: targetStart,
      repeat_monthly: true,
      amount: src.amount,
      created_at: createdAt,
      updated_at: createdAt,
    });
  }
  return copies;
}

/**
 * Migrates existing budgets without month_start/future copies into current IST month + next 11 months.
 * Non-destructive: keeps all existing budgets untouched and adds only missing future months.
 */
export function planLegacyBudgets12Months(
  existingBudgets: Budget[],
  currentIst: { year: number; month: number } = getCurrentIstYearMonth(),
  userId: string,
  createId: () => string = () =>
    typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `budget-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
  createdAt: string = new Date().toISOString()
): Budget[] {
  const unique = deduplicateById(existingBudgets);
  if (unique.length === 0) return [];

  const existingKeys = new Set(unique.map((b) => `${b.category_id}|${resolveBudgetMonthStart(b)}`));
  const latestByCat = new Map<string, Budget>();
  for (const b of unique) {
    const prev = latestByCat.get(b.category_id);
    if (!prev || resolveBudgetMonthStart(b) >= resolveBudgetMonthStart(prev)) {
      latestByCat.set(b.category_id, b);
    }
  }

  const additions: Budget[] = [];
  latestByCat.forEach((src, catId) => {
    for (let offset = 0; offset < 12; offset++) {
      const ym = shiftYearMonth(currentIst.year, currentIst.month, offset);
      const ms = formatMonthStart(ym.year, ym.month);
      const key = `${catId}|${ms}`;
      if (!existingKeys.has(key)) {
        existingKeys.add(key);
        additions.push({
          id: createId(),
          user_id: userId || src.user_id,
          category_id: catId,
          month: ym.month,
          year: ym.year,
          month_start: ms,
          repeat_monthly: src.repeat_monthly !== false,
          amount: src.amount,
          created_at: createdAt,
          updated_at: createdAt,
        });
      }
    }
  });
  return additions;
}

export interface PendingBudgetThresholdAlert {
  categoryId: string;
  monthStart: string;
  threshold: 80 | 100;
  percent: number;
  spent: number;
  limit: number;
}

export function evaluateNewBudgetAlerts(
  budgets: Budget[],
  transactions: Transaction[],
  existingLogs: BudgetAlertLog[],
  targetYear: number,
  targetMonth: number
): PendingBudgetThresholdAlert[] {
  const monthStart = formatMonthStart(targetYear, targetMonth);
  const agg = computeMonthlyBudgets(budgets, transactions, targetYear, targetMonth);
  const alreadySent = new Set(
    existingLogs
      .filter((l) => l.month_start === monthStart)
      .map((l) => `${l.category_id}|${l.threshold}`)
  );

  const out: PendingBudgetThresholdAlert[] = [];
  for (const item of agg.items) {
    if (item.limit <= 0) continue;
    const catId = item.budget.category_id;
    if (item.status === 'exceeded') {
      if (!alreadySent.has(`${catId}|100`)) {
        out.push({
          categoryId: catId,
          monthStart,
          threshold: 100,
          percent: item.percent,
          spent: item.spent,
          limit: item.limit,
        });
      }
    } else if (item.status === 'warning') {
      if (!alreadySent.has(`${catId}|80`)) {
        out.push({
          categoryId: catId,
          monthStart,
          threshold: 80,
          percent: item.percent,
          spent: item.spent,
          limit: item.limit,
        });
      }
    }
  }
  return out;
}

export function applyBudgetEditScope(params: {
  allBudgets: Budget[];
  categoryId: string;
  targetYear: number;
  targetMonth: number;
  newAmount: number;
  repeatMonthly: boolean;
  scope: 'single_month' | 'future_months';
  userId: string;
  existingId?: string | null;
  nowIso?: string;
}): Budget[] {
  const {
    allBudgets,
    categoryId,
    targetYear,
    targetMonth,
    newAmount,
    repeatMonthly,
    scope,
    userId,
    existingId,
    nowIso = new Date().toISOString(),
  } = params;

  const targetStart = formatMonthStart(targetYear, targetMonth);
  const existingTarget = deduplicateById(allBudgets).find(
    (b) => b.category_id === categoryId && resolveBudgetMonthStart(b) === targetStart
  );
  const targetBudget: Budget = {
    id:
      existingId ||
      existingTarget?.id ||
      (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
        ? crypto.randomUUID()
        : `budget-${Date.now()}`),
    user_id: existingTarget?.user_id || userId,
    category_id: categoryId,
    month: targetMonth,
    year: targetYear,
    month_start: targetStart,
    repeat_monthly: repeatMonthly,
    amount: newAmount,
    created_at: existingTarget?.created_at || nowIso,
    updated_at: nowIso,
  };

  if (scope === 'single_month') {
    return [targetBudget];
  }

  const futureUpdates = deduplicateById(allBudgets)
    .filter((b) => b.category_id === categoryId && resolveBudgetMonthStart(b) > targetStart)
    .map((future) => ({
      ...future,
      month_start: resolveBudgetMonthStart(future),
      repeat_monthly: repeatMonthly,
      amount: newAmount,
      updated_at: nowIso,
    }));

  return [targetBudget, ...futureUpdates];
}
