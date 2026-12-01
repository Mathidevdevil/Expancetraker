import type { Category, Transaction } from '@/types/database';

export interface YearMonthParts {
  year: number;
  month: number; // 1-12
  day: number;
}

/**
 * Parses leading YYYY-MM-DD (ignoring time/timezone suffixes) as calendar year/month/day
 * so JS Date UTC midnight shifts never move 1st-of-month items to the previous month.
 */
export function parseIsoDateParts(rawDate: string | null | undefined): YearMonthParts | null {
  if (!rawDate) return null;
  const trimmed = String(rawDate).trim();
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(trimmed);
  if (match) {
    const year = Number(match[1]);
    const month = Number(match[2]);
    const day = Number(match[3]);
    if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
      return { year, month, day };
    }
  }
  const fallback = new Date(trimmed);
  if (Number.isNaN(fallback.getTime())) return null;
  return {
    year: fallback.getFullYear(),
    month: fallback.getMonth() + 1,
    day: fallback.getDate(),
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
