'use client';

import React, { createContext, useContext, useEffect, useState, useMemo, useCallback } from 'react';
import {
  Category,
  Transaction,
  Budget,
  BudgetAlertLog,
  BudgetEditScope,
  MonthlyBudgetPlan,
  Trip,
  Loan,
  LoanPayment,
  PartPaymentMode,
  CurrencyCode,
  CURRENCIES,
  CurrencyConfig,
} from '@/types/database';
import type { VoiceLanguage } from '@/lib/voice-parser';
import {
  buildLoanExpenseTxInput,
  buildPartPaymentRecord,
  collectDueEmisForAutoMark,
  resolveLoanStatusAfterPayments,
  unlinkPaymentByTransactionId,
} from '@/lib/loan-linkage';
import {
  applyBudgetEditScope,
  computeBudgetPlannerSummary,
  deduplicateById,
  evaluateNewBudgetAlerts,
  formatMonthStart,
  fromPaise,
  getCurrentIstYearMonth,
  MAX_MONTHLY_BUDGET_PAISE,
  planLegacyBudgets12Months,
  planLegacyMonthlyBudgetPlans,
  planRecurringMonthBudgets,
  resolveBudgetMonthStart,
  toPaise,
  type BudgetPlannerRowDraft,
} from '@/lib/finance-math';
import { DEFAULT_CATEGORIES, INITIAL_TRANSACTIONS, INITIAL_BUDGETS, INITIAL_TRIPS } from '@/lib/supabase/mock-data';
import { sanitizeCsvCell } from '@/lib/security';
import { createClient, isSupabaseConfigured } from '@/lib/supabase/client';

export interface UserProfile {
  name: string;
  email: string;
  initials: string;
  bio?: string;
}

const DEFAULT_USER_PROFILE: UserProfile = {
  name: 'Spendwise User',
  email: '',
  initials: 'SU',
  bio: 'Personal Finance & Travel Budgeter',
};

interface FinanceContextType {
  transactions: Transaction[];
  categories: Category[];
  budgets: Budget[];
  trips: Trip[];
  currency: CurrencyConfig;
  setCurrencyCode: (code: CurrencyCode) => void;
  voiceLanguage: VoiceLanguage;
  setVoiceLanguage: (lang: VoiceLanguage) => void;
  userProfile: UserProfile;
  updateUserProfile: (profile: Partial<UserProfile>) => Promise<void>;
  user: any | null;
  isLoggedIn: boolean;
  login: (email: string, name?: string) => void;
  logout: () => Promise<void>;
  isSupabaseLive: boolean;
  isRealtimeConnected: boolean;
  isLoading: boolean;
  // Transactions
  addTransaction: (tx: Omit<Transaction, 'id' | 'created_at' | 'user_id'>) => Promise<Transaction>;
  updateTransaction: (id: string, tx: Partial<Transaction>) => Promise<void>;
  deleteTransaction: (id: string) => Promise<void>;
  // Categories
  addCategory: (cat: Omit<Category, 'id' | 'created_at' | 'user_id' | 'is_default'>) => Promise<Category>;
  updateCategory: (id: string, cat: Partial<Category>) => Promise<void>;
  deleteCategory: (id: string) => Promise<void>;
  // Budgets
  monthlyBudgetPlans: MonthlyBudgetPlan[];
  budgetAlertLogs: BudgetAlertLog[];
  setCategoryBudget: (
    categoryId: string,
    month: number,
    year: number,
    amount: number,
    options?: { repeatMonthly?: boolean; scope?: BudgetEditScope; existingId?: string | null }
  ) => Promise<void>;
  saveMonthlyBudgetPlanAndAllocations: (params: {
    year: number;
    month: number;
    totalPaise: number;
    rows: BudgetPlannerRowDraft[];
    scope?: BudgetEditScope;
  }) => Promise<void>;
  ensureMonthBudgetsInitialized: (year: number, month: number) => Promise<void>;
  deleteBudget: (id: string) => Promise<void>;
  // Trips
  addTrip: (trip: Omit<Trip, 'id' | 'created_at' | 'user_id'>) => Promise<Trip>;
  updateTrip: (id: string, trip: Partial<Trip>) => Promise<void>;
  deleteTrip: (id: string) => Promise<void>;
  // Loans & EMI
  loans: Loan[];
  loanPayments: LoanPayment[];
  autoMarkEmiPaid: boolean;
  setAutoMarkEmiPaid: (enabled: boolean) => void;
  upsertLoan: (loan: Omit<Loan, 'id' | 'created_at' | 'updated_at' | 'user_id'> & { id?: string }) => Promise<Loan>;
  deleteLoan: (id: string) => Promise<void>;
  markEmiPaid: (loan: Loan, amountPaise: number, date?: string, paymentMethod?: string) => Promise<LoanPayment>;
  addPartPayment: (loan: Loan, amountPaise: number, date: string, mode: PartPaymentMode, paymentMethod?: string) => Promise<LoanPayment>;
  forecloseLoan: (loan: Loan, amountPaise: number, date?: string, paymentMethod?: string) => Promise<LoanPayment>;
  deleteLoanPayment: (paymentId: string, loanId: string) => Promise<void>;
  // Export
  exportToCSV: (transactionsToExport?: Transaction[], periodTitle?: string) => void;
  exportToExcel: (transactionsToExport?: Transaction[], periodTitle?: string) => void;
  // Data management
  clearAllData: () => Promise<void>;
}

const FinanceContext = createContext<FinanceContextType | undefined>(undefined);

const LOCAL_STORAGE_KEY_PREFIX = 'spendwise_data_';

const CANONICAL_CATEGORY_SLUGS: Record<string, string> = {
  'food & dining': 'cat-food',
  'transportation': 'cat-trans',
  'shopping': 'cat-shop',
  'entertainment': 'cat-ent',
  'bills & utilities': 'cat-bills',
  'healthcare': 'cat-health',
  'travel': 'cat-travel',
  'groceries': 'cat-groc',
  'education': 'cat-edu',
  'other expense': 'cat-other-exp',
  'salary': 'cat-sal',
  'investment': 'cat-inv',
  'freelance': 'cat-free',
  'gift / bonus': 'cat-gift',
  'other income': 'cat-other-inc',
  'loans & emi': 'cat-loans-emi',
};

function deduplicateCategories(list: Category[], allowedUserIds?: string[]): Category[] {
  const map = new Map<string, Category>();
  for (const cat of list) {
    if (allowedUserIds && cat.user_id && !allowedUserIds.includes(cat.user_id)) {
      continue;
    }
    const key = `${cat.name.trim().toLowerCase()}|${cat.type}`;
    const existing = map.get(key);
    if (!existing) {
      map.set(key, cat);
    } else {
      const existingCanonical = existing.id.startsWith('cat-') && existing.user_id === null;
      const candidateCanonical = cat.id.startsWith('cat-') && cat.user_id === null;
      if (!existingCanonical && candidateCanonical) {
        map.set(key, cat);
      } else if (existing.is_default && !existing.id.startsWith('cat-') && !cat.is_default) {
        map.set(key, cat);
      }
    }
  }
  return Array.from(map.values());
}

export function FinanceProvider({ children }: { children: React.ReactNode }) {
  const [currencyCode, setCurrencyCodeState] = useState<CurrencyCode>('INR');
  const [voiceLanguage, setVoiceLanguageState] = useState<VoiceLanguage>('en-IN');
  const [categories, setCategories] = useState<Category[]>(DEFAULT_CATEGORIES);
  const [transactions, setTransactions] = useState<Transaction[]>([]);
  const [budgets, setBudgets] = useState<Budget[]>([]);
  const [monthlyBudgetPlans, setMonthlyBudgetPlans] = useState<MonthlyBudgetPlan[]>([]);
  const [budgetAlertLogs, setBudgetAlertLogs] = useState<BudgetAlertLog[]>([]);
  const [trips, setTrips] = useState<Trip[]>([]);
  const [loans, setLoans] = useState<Loan[]>([]);
  const [loanPayments, setLoanPayments] = useState<LoanPayment[]>([]);
  const [autoMarkEmiPaid, setAutoMarkEmiPaidState] = useState<boolean>(false);
  const [userProfile, setUserProfile] = useState<UserProfile>(DEFAULT_USER_PROFILE);
  const [user, setUser] = useState<any | null>(null);
  const [isLoggedIn, setIsLoggedIn] = useState<boolean>(false);
  const [isSupabaseLive, setIsSupabaseLive] = useState<boolean>(false);
  const [isRealtimeConnected, setIsRealtimeConnected] = useState<boolean>(false);
  const [isLoading, setIsLoading] = useState<boolean>(true);

  const supabase = useMemo(() => createClient(), []);

  // 1. Load Initial State & Auth
  useEffect(() => {
    const isConfigured = isSupabaseConfigured();
    setIsSupabaseLive(isConfigured);

    // Load stored currency
    const savedCurrency = localStorage.getItem('spendwise_currency') as CurrencyCode | null;
    if (savedCurrency && CURRENCIES[savedCurrency]) {
      setCurrencyCodeState(savedCurrency);
    }

    // Load stored voice recognition language
    const savedVoiceLang = localStorage.getItem('spendwise_voice_language');
    if (savedVoiceLang === 'ta-IN' || savedVoiceLang === 'en-IN') {
      setVoiceLanguageState(savedVoiceLang);
    }

    // Load stored profile & login state
    const savedLogin = localStorage.getItem('spendwise_is_logged_in');
    if (savedLogin === 'true') {
      setIsLoggedIn(true);
    }

    try {
      const storedProfile = localStorage.getItem('spendwise_user_profile');
      if (storedProfile) {
        setUserProfile(JSON.parse(storedProfile));
      }
    } catch (e) {
      console.error('Error reading localStorage profile', e);
    }

    const savedAutoMark = localStorage.getItem('spendwise_auto_mark_emi');
    if (savedAutoMark === 'true') {
      setAutoMarkEmiPaidState(true);
    }

    // Always load from local cache first so user data is immediately available
    try {
      const storedCats = localStorage.getItem(`${LOCAL_STORAGE_KEY_PREFIX}categories`);
      const storedTxs = localStorage.getItem(`${LOCAL_STORAGE_KEY_PREFIX}transactions`);
      const storedBudgets = localStorage.getItem(`${LOCAL_STORAGE_KEY_PREFIX}budgets`);
      const storedPlans = localStorage.getItem(`${LOCAL_STORAGE_KEY_PREFIX}monthly_budget_plans`);
      const storedBudgetAlerts = localStorage.getItem(`${LOCAL_STORAGE_KEY_PREFIX}budget_alert_logs`);
      const storedTrips = localStorage.getItem(`${LOCAL_STORAGE_KEY_PREFIX}trips`);
      const storedLoans = localStorage.getItem(`${LOCAL_STORAGE_KEY_PREFIX}loans`);
      const storedLoanPayments = localStorage.getItem(`${LOCAL_STORAGE_KEY_PREFIX}loan_payments`);

      if (storedCats) {
        const parsedCats = JSON.parse(storedCats) as Category[];
        const currentIds = userProfile?.email && userProfile.email !== 'user@spendwise.app' ? [userProfile.email] : undefined;
        setCategories(deduplicateCategories([...DEFAULT_CATEGORIES, ...parsedCats], currentIds));
      }
      if (storedTxs) setTransactions(deduplicateById(JSON.parse(storedTxs)));
      if (storedBudgets) {
        const parsedBudgets = (JSON.parse(storedBudgets) as Budget[]).map((b) => ({
          ...b,
          month_start: resolveBudgetMonthStart(b),
          repeat_monthly: b.repeat_monthly !== false,
        }));
        setBudgets(deduplicateById(parsedBudgets));
      }
      if (storedPlans) {
        const parsedPlans = (JSON.parse(storedPlans) as MonthlyBudgetPlan[]).map((p) => ({
          ...p,
          total_amount: Number(p.total_amount),
        }));
        setMonthlyBudgetPlans(deduplicateById(parsedPlans));
      }
      if (storedBudgetAlerts) setBudgetAlertLogs(deduplicateById(JSON.parse(storedBudgetAlerts)));
      if (storedTrips) setTrips(deduplicateById(JSON.parse(storedTrips)));
      if (storedLoans) setLoans(deduplicateById(JSON.parse(storedLoans)));
      if (storedLoanPayments) setLoanPayments(deduplicateById(JSON.parse(storedLoanPayments)));
    } catch (e) {
      console.error('Error reading localStorage data', e);
    }

    if (!isConfigured) {
      setIsLoading(false);
      return;
    }

    // Live Supabase flow
    async function initSupabase() {
      try {
        const { data: { session } } = await supabase.auth.getSession();
        if (session?.user) {
          setUser(session.user);
          setIsLoggedIn(true);
          try {
            localStorage.setItem('spendwise_is_logged_in', 'true');
          } catch (_) {}
          const metaName = session.user.user_metadata?.full_name || session.user.user_metadata?.name;
          const email = session.user.email || 'user@spendwise.app';
          setUserProfile((prev) => {
            const name = metaName || prev.name;
            const initials = name.split(' ').filter(Boolean).slice(0, 2).map((s: string) => s[0].toUpperCase()).join('') || 'SW';
            const updated = { ...prev, name, email, initials };
            try {
              localStorage.setItem('spendwise_user_profile', JSON.stringify(updated));
            } catch (_) {}
            return updated;
          });
          await fetchRemoteData(session.user.id);
        } else {
          // If no active auth session, check stored user profile email
          const stored = localStorage.getItem('spendwise_user_profile');
          if (stored) {
            try {
              const p = JSON.parse(stored);
              if (p?.email && p.email !== 'demo-user') {
                await fetchRemoteData(p.email);
              }
            } catch (_) {}
          }
          setIsLoading(false);
        }
      } catch (err) {
        console.warn('Supabase fetch failed, falling back to local cache', err);
        setIsLoading(false);
      }
    }

    initSupabase();

    const { data: { subscription: authSub } } = supabase.auth.onAuthStateChange(async (_event, session) => {
      setUser(session?.user || null);
      if (session?.user) {
        setIsLoggedIn(true);
        try {
          localStorage.setItem('spendwise_is_logged_in', 'true');
        } catch (_) {}
        const metaName = session.user.user_metadata?.full_name || session.user.user_metadata?.name;
        const email = session.user.email || 'user@spendwise.app';
        setUserProfile((prev) => {
          const name = metaName || prev.name;
          const initials = name.split(' ').filter(Boolean).slice(0, 2).map((s: string) => s[0].toUpperCase()).join('') || 'SW';
          const updated = { ...prev, name, email, initials };
          try {
            localStorage.setItem('spendwise_user_profile', JSON.stringify(updated));
          } catch (_) {}
          return updated;
        });
        await fetchRemoteData(session.user.id);
      }
    });

    return () => {
      authSub.unsubscribe();
    };
  }, [supabase]);

  // Best-effort sync of theme changes to Supabase profiles (if table/columns exist)
  useEffect(() => {
    const onThemeChanged = async (ev: Event) => {
      if (!isSupabaseConfigured() || !user?.id) return;
      const detail = (ev as CustomEvent<{ ui_theme?: string; ui_mode?: string }>).detail;
      if (!detail || (!detail.ui_theme && !detail.ui_mode)) return;
      try {
        const patch: Record<string, string> = {};
        if (detail.ui_theme) patch.ui_theme = detail.ui_theme;
        if (detail.ui_mode) patch.ui_mode = detail.ui_mode;
        await supabase.from('profiles').update(patch).eq('id', user.id);
      } catch (_) {
        // Ignore if profiles table or columns do not exist; local choice stays active.
      }
    };
    window.addEventListener('spendwise-theme-changed', onThemeChanged);
    return () => window.removeEventListener('spendwise-theme-changed', onThemeChanged);
  }, [supabase, user]);

  // 2. Fetch Data from Supabase
  const fetchRemoteData = useCallback(async (userId: string) => {
    setIsLoading(true);
    try {
      const email = userProfile?.email;
      const authEmail = user?.email;
      const ids = Array.from(new Set([userId, user?.id, email, authEmail].filter((id): id is string => Boolean(id) && id !== 'user@spendwise.app')));
      const queryIds = ids.length > 0 ? ids : [userId];

      const catFilter = ['user_id.is.null', ...queryIds.map((id) => `user_id.eq.${id}`)].join(',');
      const [catsRes, tripsRes, txsRes, budgetsRes, plansRes, alertLogsRes, loansRes, loanPaysRes] = await Promise.all([
        supabase.from('categories').select('*').or(catFilter).order('created_at', { ascending: true }),
        supabase.from('trips').select('*').in('user_id', queryIds).order('start_date', { ascending: false }),
        supabase.from('transactions').select('*').in('user_id', queryIds).order('date', { ascending: false }),
        supabase.from('budgets').select('*').in('user_id', queryIds),
        supabase.from('monthly_budget_plans').select('*').in('user_id', queryIds),
        supabase.from('budget_alert_logs').select('*').in('user_id', queryIds),
        supabase.from('loans').select('*').in('user_id', queryIds).order('created_at', { ascending: false }),
        supabase.from('loan_payments').select('*').in('user_id', queryIds).order('date', { ascending: false }),
      ]);

      if (catsRes.data) {
        const cleaned = deduplicateCategories([...DEFAULT_CATEGORIES, ...(catsRes.data as Category[])], queryIds);
        setCategories(cleaned);
      }
      if (tripsRes.data) setTrips(deduplicateById(tripsRes.data as Trip[]));
      if (txsRes.data) setTransactions(deduplicateById(txsRes.data as Transaction[]));
      if (budgetsRes.data) {
        setBudgets(
          deduplicateById(
            (budgetsRes.data as Budget[]).map((b) => ({
              ...b,
              month_start: resolveBudgetMonthStart(b),
              repeat_monthly: b.repeat_monthly !== false,
            }))
          )
        );
      }
      if (!plansRes.error && plansRes.data) {
        setMonthlyBudgetPlans(
          deduplicateById(
            (plansRes.data as MonthlyBudgetPlan[]).map((p) => ({
              ...p,
              total_amount: Number(p.total_amount),
            }))
          )
        );
      }
      if (alertLogsRes.data) setBudgetAlertLogs(deduplicateById(alertLogsRes.data as BudgetAlertLog[]));
      if (loansRes.data) setLoans(deduplicateById(loansRes.data as Loan[]));
      if (loanPaysRes.data) setLoanPayments(deduplicateById(loanPaysRes.data as LoanPayment[]));

      // Optional best-effort sync of user UI theme & mode from profiles if present
      try {
        const authUid = user?.id || (userId.includes('@') ? null : userId);
        if (authUid) {
          const { data: profData, error: profErr } = await supabase
            .from('profiles')
            .select('ui_theme, ui_mode')
            .eq('id', authUid)
            .maybeSingle();
          if (!profErr && profData) {
            const hasLocalTheme = Boolean(localStorage.getItem('spendwise_ui_theme'));
            const hasLocalMode = Boolean(localStorage.getItem('spendwise_ui_mode'));
            if ((!hasLocalTheme && profData.ui_theme) || (!hasLocalMode && profData.ui_mode)) {
              window.dispatchEvent(
                new CustomEvent('spendwise-theme-remote-sync', {
                  detail: {
                    ui_theme: hasLocalTheme ? undefined : profData.ui_theme,
                    ui_mode: hasLocalMode ? undefined : profData.ui_mode,
                  },
                })
              );
            }
          }
        }
      } catch (_) {
        // Optional profiles columns may not exist yet; local choice remains authoritative.
      }
    } catch (e) {
      console.error('Failed to load remote Supabase data', e);
    } finally {
      setIsLoading(false);
    }
  }, [supabase, user?.id, user?.email, userProfile?.email]);

  // 3. Realtime Subscription Channel
  useEffect(() => {
    if (!isSupabaseLive || !user?.id) return;

    const channel = supabase
      .channel('spendwise_realtime_changes')
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'transactions', filter: `user_id=eq.${user.id}` },
        (payload) => {
          if (payload.eventType === 'INSERT') {
            setTransactions((prev) => deduplicateById([payload.new as Transaction, ...prev.filter((t) => t.id !== payload.new.id)]));
          } else if (payload.eventType === 'UPDATE') {
            setTransactions((prev) => deduplicateById(prev.map((t) => (t.id === payload.new.id ? (payload.new as Transaction) : t))));
          } else if (payload.eventType === 'DELETE') {
            setTransactions((prev) => prev.filter((t) => t.id !== payload.old.id));
          }
        }
      )
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'categories' },
        (payload) => {
          const row = (payload.eventType === 'DELETE' ? payload.old : payload.new) as Category;
          if (row?.user_id && row.user_id !== user.id && row.user_id !== user.email) {
            return;
          }
          if (row?.is_default && !row.id?.startsWith('cat-')) {
            return;
          }
          if (payload.eventType === 'INSERT') {
            setCategories((prev) => deduplicateCategories([...prev.filter((c) => c.id !== row.id), row]));
          } else if (payload.eventType === 'UPDATE') {
            setCategories((prev) => deduplicateCategories(prev.map((c) => (c.id === row.id ? row : c))));
          } else if (payload.eventType === 'DELETE') {
            setCategories((prev) => prev.filter((c) => c.id !== row.id));
          }
        }
      )
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'budgets', filter: `user_id=eq.${user.id}` },
        (payload) => {
          if (payload.eventType === 'INSERT') {
            const b = payload.new as Budget;
            const norm = { ...b, month_start: resolveBudgetMonthStart(b), repeat_monthly: b.repeat_monthly !== false };
            setBudgets((prev) => deduplicateById([...prev.filter((x) => x.id !== norm.id), norm]));
          } else if (payload.eventType === 'UPDATE') {
            const b = payload.new as Budget;
            const norm = { ...b, month_start: resolveBudgetMonthStart(b), repeat_monthly: b.repeat_monthly !== false };
            setBudgets((prev) => deduplicateById(prev.map((x) => (x.id === norm.id ? norm : x))));
          } else if (payload.eventType === 'DELETE') {
            setBudgets((prev) => prev.filter((b) => b.id !== payload.old.id));
          }
        }
      )
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'monthly_budget_plans', filter: `user_id=eq.${user.id}` },
        (payload) => {
          if (payload.eventType === 'INSERT') {
            const p = payload.new as MonthlyBudgetPlan;
            setMonthlyBudgetPlans((prev) => deduplicateById([...prev.filter((x) => x.id !== p.id), { ...p, total_amount: Number(p.total_amount) }]));
          } else if (payload.eventType === 'UPDATE') {
            const p = payload.new as MonthlyBudgetPlan;
            setMonthlyBudgetPlans((prev) => deduplicateById(prev.map((x) => (x.id === p.id ? { ...p, total_amount: Number(p.total_amount) } : x))));
          } else if (payload.eventType === 'DELETE') {
            setMonthlyBudgetPlans((prev) => prev.filter((p) => p.id !== payload.old.id));
          }
        }
      )
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'budget_alert_logs', filter: `user_id=eq.${user.id}` },
        (payload) => {
          if (payload.eventType === 'INSERT') {
            setBudgetAlertLogs((prev) => deduplicateById([...prev, payload.new as BudgetAlertLog]));
          } else if (payload.eventType === 'DELETE') {
            setBudgetAlertLogs((prev) => prev.filter((l) => l.id !== payload.old.id));
          }
        }
      )
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'trips', filter: `user_id=eq.${user.id}` },
        (payload) => {
          if (payload.eventType === 'INSERT') {
            setTrips((prev) => deduplicateById([...prev.filter((tr) => tr.id !== payload.new.id), payload.new as Trip]));
          } else if (payload.eventType === 'UPDATE') {
            setTrips((prev) => deduplicateById(prev.map((tr) => (tr.id === payload.new.id ? (payload.new as Trip) : tr))));
          } else if (payload.eventType === 'DELETE') {
            setTrips((prev) => prev.filter((tr) => tr.id !== payload.old.id));
          }
        }
      )
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'loans', filter: `user_id=eq.${user.id}` },
        (payload) => {
          if (payload.eventType === 'INSERT') {
            setLoans((prev) => deduplicateById([payload.new as Loan, ...prev.filter((l) => l.id !== payload.new.id)]));
          } else if (payload.eventType === 'UPDATE') {
            setLoans((prev) => deduplicateById(prev.map((l) => (l.id === payload.new.id ? (payload.new as Loan) : l))));
          } else if (payload.eventType === 'DELETE') {
            setLoans((prev) => prev.filter((l) => l.id !== payload.old.id));
          }
        }
      )
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'loan_payments', filter: `user_id=eq.${user.id}` },
        (payload) => {
          if (payload.eventType === 'INSERT') {
            setLoanPayments((prev) => deduplicateById([payload.new as LoanPayment, ...prev.filter((p) => p.id !== payload.new.id)]));
          } else if (payload.eventType === 'UPDATE') {
            setLoanPayments((prev) => deduplicateById(prev.map((p) => (p.id === payload.new.id ? (payload.new as LoanPayment) : p))));
          } else if (payload.eventType === 'DELETE') {
            setLoanPayments((prev) => prev.filter((p) => p.id !== payload.old.id));
          }
        }
      )
      .subscribe((status) => {
        setIsRealtimeConnected(status === 'SUBSCRIBED');
      });

    return () => {
      supabase.removeChannel(channel);
    };
  }, [supabase, isSupabaseLive, user]);

  // 4. Local Persistence for Offline & Immediate Cache (always active)
  useEffect(() => {
    try {
      localStorage.setItem(`${LOCAL_STORAGE_KEY_PREFIX}categories`, JSON.stringify(categories));
      localStorage.setItem(`${LOCAL_STORAGE_KEY_PREFIX}transactions`, JSON.stringify(transactions));
      localStorage.setItem(`${LOCAL_STORAGE_KEY_PREFIX}budgets`, JSON.stringify(budgets));
      localStorage.setItem(`${LOCAL_STORAGE_KEY_PREFIX}monthly_budget_plans`, JSON.stringify(monthlyBudgetPlans));
      localStorage.setItem(`${LOCAL_STORAGE_KEY_PREFIX}budget_alert_logs`, JSON.stringify(budgetAlertLogs));
      localStorage.setItem(`${LOCAL_STORAGE_KEY_PREFIX}trips`, JSON.stringify(trips));
      localStorage.setItem(`${LOCAL_STORAGE_KEY_PREFIX}loans`, JSON.stringify(loans));
      localStorage.setItem(`${LOCAL_STORAGE_KEY_PREFIX}loan_payments`, JSON.stringify(loanPayments));
    } catch (e) {
      console.error('Failed to sync to localStorage', e);
    }
  }, [categories, transactions, budgets, monthlyBudgetPlans, budgetAlertLogs, trips, loans, loanPayments]);

  // 4b. Non-destructive one-time legacy budget migration (assign current IST month + next 11 months)
  useEffect(() => {
    if (isLoading || budgets.length === 0) return;
    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
    const migKey = `spendwise_budgets_12m_migrated_${targetUserId}`;
    try {
      if (localStorage.getItem(migKey) === 'true') return;
    } catch (_) {}

    const additions = planLegacyBudgets12Months(budgets, getCurrentIstYearMonth(), targetUserId);
    const needsNorm = budgets.some((b) => !b.month_start || b.repeat_monthly === undefined);

    if (needsNorm || additions.length > 0) {
      const normalizedExisting = budgets.map((b) => ({
        ...b,
        month_start: resolveBudgetMonthStart(b),
        repeat_monthly: b.repeat_monthly !== false,
      }));
      const merged = deduplicateById([...normalizedExisting, ...additions]);
      setBudgets(merged);

      if (isSupabaseLive && targetUserId !== 'demo-user') {
        void Promise.all(
          additions.map((b) =>
            supabase
              .from('budgets')
              .upsert(
                {
                  id: b.id,
                  user_id: targetUserId,
                  category_id: b.category_id,
                  month: b.month,
                  year: b.year,
                  month_start: b.month_start,
                  repeat_monthly: b.repeat_monthly !== false,
                  amount: b.amount,
                },
                { onConflict: 'user_id,category_id,month_start' }
              )
          )
        ).catch((err) => console.warn('Budget 12m migration sync warning', err));
      }
    }

    try {
      localStorage.setItem(migKey, 'true');
    } catch (_) {}
  }, [isLoading, budgets, user?.id, userProfile?.email, isSupabaseLive, supabase]);

  // 4b2. Non-destructive one-time legacy monthly_budget_plans backfill (plan total = sum of existing month limits)
  useEffect(() => {
    if (isLoading || budgets.length === 0) return;
    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
    const planMigKey = `spendwise_monthly_budget_plans_migrated_${targetUserId}`;
    try {
      if (localStorage.getItem(planMigKey) === 'true') return;
    } catch (_) {}

    const additions = planLegacyMonthlyBudgetPlans(budgets, monthlyBudgetPlans, targetUserId);
    if (additions.length > 0) {
      setMonthlyBudgetPlans((prev) => deduplicateById([...prev, ...additions]));
      if (isSupabaseLive && targetUserId !== 'demo-user') {
        void Promise.all(
          additions.map((p) =>
            supabase
              .from('monthly_budget_plans')
              .upsert(
                {
                  id: p.id,
                  user_id: targetUserId,
                  month: p.month,
                  total_amount: p.total_amount,
                },
                { onConflict: 'user_id,month' }
              )
          )
        ).catch((err) => console.warn('MonthlyBudgetPlan migration sync warning', err));
      }
    }

    try {
      localStorage.setItem(planMigKey, 'true');
    } catch (_) {}
  }, [isLoading, budgets, monthlyBudgetPlans, user?.id, userProfile?.email, isSupabaseLive, supabase]);

  // 4c. Record once-per-month per-category threshold alerts (80% & 100%)
  useEffect(() => {
    if (isLoading || budgets.length === 0) return;
    const { year, month } = getCurrentIstYearMonth();
    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
    const pending = evaluateNewBudgetAlerts(budgets, transactions, budgetAlertLogs, year, month);
    if (pending.length === 0) return;

    const nowIso = new Date().toISOString();
    const existingKeys = new Set(
      budgetAlertLogs.filter((l) => l.month_start === pending[0]?.monthStart).map((l) => `${l.category_id}|${l.threshold}`)
    );
    const newLogs: BudgetAlertLog[] = [];
    for (const alert of pending) {
      if (alert.threshold === 100 && !existingKeys.has(`${alert.categoryId}|80`)) {
        newLogs.push({
          id:
            typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
              ? crypto.randomUUID()
              : `bal-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
          user_id: targetUserId,
          category_id: alert.categoryId,
          month_start: alert.monthStart,
          threshold: 80,
          triggered_at: nowIso,
        });
      }
      newLogs.push({
        id:
          typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
            ? crypto.randomUUID()
            : `bal-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        user_id: targetUserId,
        category_id: alert.categoryId,
        month_start: alert.monthStart,
        threshold: alert.threshold,
        triggered_at: nowIso,
      });
    }

    if (newLogs.length > 0) {
      setBudgetAlertLogs((prev) => deduplicateById([...prev, ...newLogs]));
      if (isSupabaseLive && targetUserId !== 'demo-user') {
        void Promise.all(
          newLogs.map((log) =>
            supabase
              .from('budget_alert_logs')
              .upsert(log, { onConflict: 'user_id,category_id,month_start,threshold' })
          )
        ).catch((err) => console.warn('Budget alert log sync warning', err));
      }
    }
  }, [isLoading, budgets, transactions, budgetAlertLogs, user?.id, userProfile?.email, isSupabaseLive, supabase]);

  const setCurrencyCode = (code: CurrencyCode) => {
    setCurrencyCodeState(code);
    localStorage.setItem('spendwise_currency', code);
  };

  // 5. Transaction Actions (Optimistic)
  const resolveValidCategoryId = async (rawCategoryId: string | null | undefined, targetUserId: string): Promise<string | null> => {
    if (!rawCategoryId) return null;
    if (rawCategoryId.startsWith('cat-') && DEFAULT_CATEGORIES.some((d) => d.id === rawCategoryId)) {
      return rawCategoryId;
    }
    const localCat = categories.find((c) => c.id === rawCategoryId);
    if (!localCat) return rawCategoryId;
    const canonical = CANONICAL_CATEGORY_SLUGS[localCat.name.trim().toLowerCase()];
    if (canonical && localCat.is_default) return canonical;

    // Ensure custom local category exists in Supabase before linking a transaction to avoid FK failure
    if (isSupabaseLive && targetUserId && targetUserId !== 'demo-user') {
      try {
        const { data: existing } = await supabase
          .from('categories')
          .select('id')
          .eq('id', localCat.id)
          .maybeSingle();
        if (!existing) {
          const { data: inserted } = await supabase
            .from('categories')
            .upsert({
              id: localCat.id,
              user_id: localCat.user_id || targetUserId,
              name: localCat.name,
              type: localCat.type,
              icon: localCat.icon,
              color: localCat.color,
              is_default: false,
            })
            .select()
            .single();
          if (inserted?.id) return inserted.id;
        }
      } catch (e) {
        console.warn('Could not sync custom category before transaction insert:', e);
      }
    }
    return rawCategoryId;
  };

  const addTransaction = async (txData: Omit<Transaction, 'id' | 'created_at' | 'user_id'>): Promise<Transaction> => {
    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
    const resolvedCategoryId = await resolveValidCategoryId(txData.category_id, targetUserId);
    const txId =
      typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
        ? crypto.randomUUID()
        : `tx-${Date.now()}-${Math.random().toString(36).substring(2, 9)}`;
    const newTx: Transaction = {
      ...txData,
      category_id: resolvedCategoryId,
      id: txId,
      user_id: targetUserId,
      created_at: new Date().toISOString(),
    };

    // Optimistic Update with guaranteed ID deduplication
    setTransactions((prev) => deduplicateById([newTx, ...prev]));

    if (isSupabaseLive && targetUserId !== 'demo-user') {
      try {
        const { data, error } = await supabase
          .from('transactions')
          .upsert({
            id: txId,
            user_id: targetUserId,
            category_id: resolvedCategoryId || null,
            trip_id: txData.trip_id || null,
            type: txData.type,
            amount: txData.amount,
            date: txData.date,
            note: txData.note || null,
            payment_method: txData.payment_method,
          })
          .select()
          .single();

        if (error) {
          console.error('Supabase insert transaction error:', error.message);
        } else if (data) {
          setTransactions((prev) => deduplicateById(prev.map((t) => (t.id === txId ? (data as Transaction) : t))));
          return data as Transaction;
        }
      } catch (err: any) {
        console.warn('Network/Supabase error on addTransaction (saved locally):', err?.message || err);
      }
    }
    return newTx;
  };

  const updateTransaction = async (id: string, partial: Partial<Transaction>) => {
    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
    const resolvedCategoryId =
      partial.category_id !== undefined
        ? await resolveValidCategoryId(partial.category_id, targetUserId)
        : undefined;

    const cleanUpdates: Partial<Transaction> = {};
    if (partial.type !== undefined) cleanUpdates.type = partial.type;
    if (partial.amount !== undefined) cleanUpdates.amount = partial.amount;
    if (resolvedCategoryId !== undefined) cleanUpdates.category_id = resolvedCategoryId;
    if (partial.trip_id !== undefined) cleanUpdates.trip_id = partial.trip_id || null;
    if (partial.date !== undefined) cleanUpdates.date = partial.date.slice(0, 10);
    if (partial.note !== undefined) cleanUpdates.note = partial.note;
    if (partial.payment_method !== undefined) cleanUpdates.payment_method = partial.payment_method;

    let updatedRowSnapshot: Transaction | null = null;
    setTransactions((prev) =>
      deduplicateById(
        prev.map((t) => {
          if (t.id !== id) return t;
          const next = { ...t, ...cleanUpdates, updated_at: new Date().toISOString() };
          updatedRowSnapshot = next;
          return next;
        })
      )
    );

    // Keep linked loan payment in sync if user edits amount or date on an EMI transaction
    const linkedPayment = loanPayments.find((lp) => lp.linked_transaction_id === id);
    if (linkedPayment && (cleanUpdates.amount !== undefined || cleanUpdates.date !== undefined)) {
      const nextPaise =
        cleanUpdates.amount !== undefined
          ? Math.max(1, Math.round(cleanUpdates.amount * 100))
          : linkedPayment.amount_paise;
      const nextDate = cleanUpdates.date ?? linkedPayment.date;
      setLoanPayments((prev) =>
        prev.map((lp) =>
          lp.id === linkedPayment.id ? { ...lp, amount_paise: nextPaise, date: nextDate } : lp
        )
      );
      if (isSupabaseLive && targetUserId !== 'demo-user') {
        try {
          await supabase
            .from('loan_payments')
            .update({ amount_paise: nextPaise, date: nextDate })
            .eq('id', linkedPayment.id);
        } catch (err) {
          console.warn('Error updating linked loan payment:', err);
        }
      }
    }

    if (isSupabaseLive && targetUserId !== 'demo-user') {
      try {
        const { data, error } = await supabase
          .from('transactions')
          .update(cleanUpdates)
          .eq('id', id)
          .select()
          .maybeSingle();
        if (error) throw error;
        if (data) {
          setTransactions((prev) =>
            deduplicateById(prev.map((t) => (t.id === id ? (data as Transaction) : t)))
          );
        } else if (updatedRowSnapshot) {
          // If the row only existed locally prior to sign-in, upsert it cleanly under the active ID
          const snapshot = updatedRowSnapshot as Transaction;
          const { data: upserted } = await supabase
            .from('transactions')
            .upsert({
              id: snapshot.id,
              user_id: targetUserId,
              category_id: snapshot.category_id || null,
              trip_id: snapshot.trip_id || null,
              type: snapshot.type,
              amount: snapshot.amount,
              date: snapshot.date.slice(0, 10),
              note: snapshot.note || null,
              payment_method: snapshot.payment_method,
            })
            .select()
            .maybeSingle();
          if (upserted) {
            setTransactions((prev) =>
              deduplicateById(prev.map((t) => (t.id === id ? (upserted as Transaction) : t)))
            );
          }
        }
      } catch (err) {
        console.error('Error updating transaction in Supabase', err);
      }
    }
  };

  const deleteTransaction = async (id: string) => {
    const unlinkResult = unlinkPaymentByTransactionId({
      transactionId: id,
      loans,
      loanPayments,
    });
    if (unlinkResult.removedPayment) {
      setLoanPayments(unlinkResult.nextPayments);
      if (unlinkResult.updatedLoan) {
        const reopened = unlinkResult.updatedLoan;
        setLoans((prev) => prev.map((l) => (l.id === reopened.id ? reopened : l)));
      }
      if (isSupabaseLive) {
        try {
          await supabase.from('loan_payments').delete().eq('id', unlinkResult.removedPayment.id);
          if (unlinkResult.updatedLoan) {
            await supabase
              .from('loans')
              .update({ status: unlinkResult.updatedLoan.status, updated_at: unlinkResult.updatedLoan.updated_at })
              .eq('id', unlinkResult.updatedLoan.id);
          }
        } catch (err) {
          console.error('Error unlinking loan payment in Supabase', err);
        }
      }
    }

    setTransactions((prev) => prev.filter((t) => t.id !== id));

    if (isSupabaseLive) {
      try {
        const { error } = await supabase.from('transactions').delete().eq('id', id);
        if (error) throw error;
      } catch (err) {
        console.error('Error deleting transaction from Supabase', err);
      }
    }
  };

  // 6. Category Actions
  const addCategory = async (catData: Omit<Category, 'id' | 'created_at' | 'user_id' | 'is_default'>): Promise<Category> => {
    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : null);
    const tempId = `cat-custom-${Date.now()}`;
    const newCat: Category = {
      ...catData,
      id: tempId,
      user_id: targetUserId,
      is_default: false,
      created_at: new Date().toISOString(),
    };

    setCategories((prev) => deduplicateCategories([...prev, newCat]));

    if (isSupabaseLive && targetUserId && targetUserId !== 'demo-user') {
      try {
        const { data, error } = await supabase
          .from('categories')
          .insert({
            user_id: targetUserId,
            name: catData.name,
            type: catData.type,
            icon: catData.icon,
            color: catData.color,
            is_default: false,
          })
          .select()
          .single();

        if (error) throw error;
        if (data) {
          setCategories((prev) => deduplicateCategories(prev.map((c) => (c.id === tempId ? (data as Category) : c))));
          return data as Category;
        }
      } catch (err) {
        console.error('Error inserting category in Supabase', err);
      }
    }
    return newCat;
  };

  const updateCategory = async (id: string, partial: Partial<Category>) => {
    setCategories((prev) => prev.map((c) => (c.id === id ? { ...c, ...partial } : c)));

    if (isSupabaseLive && user?.id) {
      try {
        const { error } = await supabase.from('categories').update(partial).eq('id', id);
        if (error) throw error;
      } catch (err) {
        console.error('Error updating category', err);
      }
    }
  };

  const deleteCategory = async (id: string) => {
    setCategories((prev) => prev.filter((c) => c.id !== id));

    if (isSupabaseLive && user?.id) {
      try {
        const { error } = await supabase.from('categories').delete().eq('id', id);
        if (error) throw error;
      } catch (err) {
        console.error('Error deleting category', err);
      }
    }
  };

  // 7. Budget Actions
  const setCategoryBudget = async (
    categoryId: string,
    month: number,
    year: number,
    amount: number,
    options?: { repeatMonthly?: boolean; scope?: BudgetEditScope; existingId?: string | null }
  ) => {
    if (!categoryId || month < 1 || month > 12 || year < 2000 || year > 2100 || !Number.isFinite(amount) || amount < 0) {
      return;
    }

    const repeatMonthly = options?.repeatMonthly ?? true;
    const scope: BudgetEditScope = options?.scope ?? 'single_month';
    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
    const resolvedCategoryId = (await resolveValidCategoryId(categoryId, targetUserId)) || categoryId;

    const updates = applyBudgetEditScope({
      allBudgets: budgets,
      categoryId: resolvedCategoryId,
      targetYear: year,
      targetMonth: month,
      newAmount: amount,
      repeatMonthly,
      scope,
      userId: targetUserId,
      existingId: options?.existingId,
    });

    setBudgets((prev) => {
      const updatedMap = new Map(updates.map((u) => [`${u.category_id}|${resolveBudgetMonthStart(u)}`, u]));
      const kept = prev.filter((b) => !updatedMap.has(`${b.category_id}|${resolveBudgetMonthStart(b)}`));
      return deduplicateById([...kept, ...updates]);
    });

    if (isSupabaseLive && targetUserId !== 'demo-user') {
      try {
        for (const item of updates) {
          const { data, error } = await supabase
            .from('budgets')
            .upsert(
              {
                id: item.id,
                user_id: targetUserId,
                category_id: item.category_id,
                month: item.month,
                year: item.year,
                month_start: item.month_start || formatMonthStart(item.year, item.month),
                repeat_monthly: item.repeat_monthly !== false,
                amount: item.amount,
              },
              { onConflict: 'user_id,category_id,month_start' }
            )
            .select()
            .single();
          if (error) throw error;
          if (data) {
            const saved = data as Budget;
            const savedStart = resolveBudgetMonthStart(saved);
            setBudgets((prev) => {
              const filtered = prev.filter(
                (b) =>
                  b.id !== item.id &&
                  !(b.category_id === saved.category_id && resolveBudgetMonthStart(b) === savedStart)
              );
              return deduplicateById([...filtered, { ...saved, month_start: savedStart, repeat_monthly: saved.repeat_monthly !== false }]);
            });
          }
        }
      } catch (err) {
        console.error('Error upserting budget in Supabase', err);
      }
    }
  };

  const saveMonthlyBudgetPlanAndAllocations = async ({
    year,
    month,
    totalPaise,
    rows,
    scope = 'single_month',
  }: {
    year: number;
    month: number;
    totalPaise: number;
    rows: BudgetPlannerRowDraft[];
    scope?: BudgetEditScope;
  }) => {
    if (month < 1 || month > 12 || year < 2000 || year > 2100) return;
    const summary = computeBudgetPlannerSummary(totalPaise, rows);
    if (!summary.canSave) return;

    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
    const nowIso = new Date().toISOString();
    const targetStart = formatMonthStart(year, month);
    const totalAmount = fromPaise(Math.min(totalPaise, MAX_MONTHLY_BUDGET_PAISE));

    const existingPlan = monthlyBudgetPlans.find((p) => p.month === targetStart);
    const updatedTargetPlan: MonthlyBudgetPlan = {
      id:
        existingPlan?.id ||
        (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
          ? crypto.randomUUID()
          : `plan-${Date.now()}`),
      user_id: existingPlan?.user_id || targetUserId,
      month: targetStart,
      total_amount: totalAmount,
      created_at: existingPlan?.created_at || nowIso,
      updated_at: nowIso,
    };

    const plansToSave: MonthlyBudgetPlan[] = [updatedTargetPlan];
    if (scope === 'future_months') {
      for (const future of monthlyBudgetPlans) {
        if (future.month > targetStart) {
          plansToSave.push({
            ...future,
            total_amount: totalAmount,
            updated_at: nowIso,
          });
        }
      }
    }

    setMonthlyBudgetPlans((prev) => {
      const monthMap = new Map(plansToSave.map((p) => [p.month, p]));
      const kept = prev.filter((p) => !monthMap.has(p.month));
      return deduplicateById([...kept, ...plansToSave]);
    });

    const existingForMonth = new Map<string, Budget>();
    for (const b of budgets) {
      if (resolveBudgetMonthStart(b) === targetStart) {
        existingForMonth.set(b.category_id, b);
      }
    }

    const toUpsert: Budget[] = [];
    const toDeleteIds: string[] = [];

    for (const draft of rows) {
      const existingRow = existingForMonth.get(draft.categoryId);
      if (draft.amountPaise > 0) {
        const scopedRows = applyBudgetEditScope({
          allBudgets: budgets,
          categoryId: draft.categoryId,
          targetYear: year,
          targetMonth: month,
          newAmount: fromPaise(draft.amountPaise),
          repeatMonthly: draft.repeatMonthly !== false,
          scope,
          userId: targetUserId,
          existingId: existingRow?.id,
          nowIso,
        });
        toUpsert.push(...scopedRows);
      } else {
        if (existingRow) {
          toDeleteIds.push(existingRow.id);
        }
        if (scope === 'future_months') {
          for (const b of budgets) {
            if (b.category_id === draft.categoryId && resolveBudgetMonthStart(b) > targetStart && b.repeat_monthly !== false) {
              toDeleteIds.push(b.id);
            }
          }
        }
      }
    }

    setBudgets((prev) => {
      const delSet = new Set(toDeleteIds);
      const upsertMap = new Map(toUpsert.map((u) => [`${u.category_id}|${resolveBudgetMonthStart(u)}`, u]));
      const kept = prev.filter(
        (b) => !delSet.has(b.id) && !upsertMap.has(`${b.category_id}|${resolveBudgetMonthStart(b)}`)
      );
      return deduplicateById([...kept, ...toUpsert]);
    });

    if (isSupabaseLive && targetUserId !== 'demo-user') {
      void (async () => {
        try {
          await Promise.all([
            ...plansToSave.map((p) =>
              supabase.from('monthly_budget_plans').upsert(
                {
                  id: p.id,
                  user_id: targetUserId,
                  month: p.month,
                  total_amount: p.total_amount,
                },
                { onConflict: 'user_id,month' }
              )
            ),
            ...toUpsert.map((b) =>
              supabase.from('budgets').upsert(
                {
                  id: b.id,
                  user_id: targetUserId,
                  category_id: b.category_id,
                  month: b.month,
                  year: b.year,
                  month_start: b.month_start || formatMonthStart(b.year, b.month),
                  repeat_monthly: b.repeat_monthly !== false,
                  amount: b.amount,
                },
                { onConflict: 'user_id,category_id,month_start' }
              )
            ),
            ...toDeleteIds.map((delId) => supabase.from('budgets').delete().eq('id', delId)),
          ]);
        } catch (err) {
          console.error('Error saving monthly budget plan to Supabase', err);
        }
      })();
    }
  };

  const ensureMonthBudgetsInitialized = useCallback(
    async (year: number, month: number) => {
      if (month < 1 || month > 12 || year < 2000 || year > 2100) return;
      const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
      const copies = planRecurringMonthBudgets(budgets, year, month, targetUserId);
      if (copies.length === 0) return;

      const targetStart = formatMonthStart(year, month);
      setBudgets((prev) => {
        if (prev.some((b) => resolveBudgetMonthStart(b) === targetStart)) return prev;
        return deduplicateById([...prev, ...copies]);
      });

      let newPlanToSync: MonthlyBudgetPlan | null = null;
      const existingPlan = monthlyBudgetPlans.find((p) => p.month === targetStart);
      if (!existingPlan) {
        const priorPlan = [...monthlyBudgetPlans]
          .filter((p) => p.month < targetStart)
          .sort((a, b) => (a.month < b.month ? 1 : -1))[0];
        const copiedSumPaise = copies.reduce((acc, c) => acc + toPaise(Number(c.amount)), 0);
        const priorPlanPaise = priorPlan ? toPaise(Number(priorPlan.total_amount)) : 0;
        const nextPlanPaise = Math.min(Math.max(priorPlanPaise, copiedSumPaise), MAX_MONTHLY_BUDGET_PAISE);
        if (nextPlanPaise > 0) {
          const nowIso = new Date().toISOString();
          newPlanToSync = {
            id:
              typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
                ? crypto.randomUUID()
                : `plan-${Date.now()}`,
            user_id: targetUserId,
            month: targetStart,
            total_amount: fromPaise(nextPlanPaise),
            created_at: nowIso,
            updated_at: nowIso,
          };
          setMonthlyBudgetPlans((prev) => (prev.some((p) => p.month === targetStart) ? prev : deduplicateById([...prev, newPlanToSync!])));
        }
      }

      if (isSupabaseLive && targetUserId !== 'demo-user') {
        try {
          if (newPlanToSync) {
            await supabase.from('monthly_budget_plans').upsert(
              {
                id: newPlanToSync.id,
                user_id: targetUserId,
                month: newPlanToSync.month,
                total_amount: newPlanToSync.total_amount,
              },
              { onConflict: 'user_id,month' }
            );
          }
          for (const copy of copies) {
            await supabase.from('budgets').upsert(
              {
                id: copy.id,
                user_id: targetUserId,
                category_id: copy.category_id,
                month: copy.month,
                year: copy.year,
                month_start: copy.month_start,
                repeat_monthly: true,
                amount: copy.amount,
              },
              { onConflict: 'user_id,category_id,month_start' }
            );
          }
        } catch (err) {
          console.warn('Error syncing recurring monthly budgets', err);
        }
      }
    },
    [budgets, monthlyBudgetPlans, user?.id, userProfile?.email, isSupabaseLive, supabase]
  );

  const deleteBudget = async (id: string) => {
    setBudgets((prev) => prev.filter((b) => b.id !== id));

    if (isSupabaseLive) {
      try {
        const { error } = await supabase.from('budgets').delete().eq('id', id);
        if (error) throw error;
      } catch (err) {
        console.error('Error deleting budget', err);
      }
    }
  };

  // 8. Trip Actions
  const addTrip = async (tripData: Omit<Trip, 'id' | 'created_at' | 'user_id'>): Promise<Trip> => {
    const targetUserId = user?.id || userProfile?.email || 'user@spendwise.app';
    const tripId =
      typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
        ? crypto.randomUUID()
        : `trip-${Date.now()}-${Math.random().toString(36).substring(2, 9)}`;
    const newTrip: Trip = {
      ...tripData,
      id: tripId,
      user_id: targetUserId,
      created_at: new Date().toISOString(),
    };

    setTrips((prev) => deduplicateById([newTrip, ...prev]));

    if (isSupabaseLive) {
      try {
        const { data, error } = await supabase
          .from('trips')
          .upsert({
            id: tripId,
            user_id: targetUserId,
            destination: tripData.destination,
            start_date: tripData.start_date,
            end_date: tripData.end_date,
            budget: tripData.budget,
            notes: tripData.notes,
          })
          .select()
          .single();

        if (error) throw error;
        if (data) {
          setTrips((prev) => deduplicateById(prev.map((t) => (t.id === tripId ? (data as Trip) : t))));
          return data as Trip;
        }
      } catch (err) {
        console.error('Error inserting trip in Supabase', err);
      }
    }
    return newTrip;
  };

  const updateTrip = async (id: string, partial: Partial<Trip>) => {
    setTrips((prev) => prev.map((t) => (t.id === id ? { ...t, ...partial } : t)));

    if (isSupabaseLive) {
      try {
        const { error } = await supabase.from('trips').update(partial).eq('id', id);
        if (error) throw error;
      } catch (err) {
        console.error('Error updating trip in Supabase', err);
      }
    }
  };

  const deleteTrip = async (id: string) => {
    setTrips((prev) => prev.filter((t) => t.id !== id));

    if (isSupabaseLive) {
      try {
        const { error } = await supabase.from('trips').delete().eq('id', id);
        if (error) throw error;
      } catch (err) {
        console.error('Error deleting trip from Supabase', err);
      }
    }
  };

  // 9. CSV & Excel Export
  const exportToCSV = (transactionsToExport = transactions, periodTitle = 'Financial_Report') => {
    const categoryMap = new Map(categories.map((c) => [c.id, c.name]));
    const tripMap = new Map(trips.map((t) => [t.id, t.destination]));

    let totalIncome = 0;
    let totalExpense = 0;

    const headers = ['Date', 'Type', 'Category', 'Trip', 'Amount', 'Currency', 'Payment Method', 'Notes'];
    const rows = transactionsToExport.map((t) => {
      if (t.type === 'income') totalIncome += t.amount;
      else totalExpense += t.amount;

      const cat = sanitizeCsvCell(t.category_id ? categoryMap.get(t.category_id) || 'General' : 'General').replace(/"/g, '""');
      const trip = sanitizeCsvCell(t.trip_id ? tripMap.get(t.trip_id) || '-' : '-').replace(/"/g, '""');
      const note = sanitizeCsvCell(t.note || '').replace(/"/g, '""');

      return [
        t.date,
        t.type === 'income' ? 'Income' : 'Expense',
        `"${cat}"`,
        `"${trip}"`,
        t.amount.toFixed(2),
        `"${sanitizeCsvCell(currency.symbol).replace(/"/g, '""')}"`,
        t.payment_method.toUpperCase(),
        `"${note}"`,
      ].join(',');
    });

    const net = totalIncome - totalExpense;
    const summaryRows = [
      '',
      '--- Financial Summary ---',
      `Report Period,"${sanitizeCsvCell(periodTitle).replace(/"/g, '""')}"`,
      `Total Inflow,${totalIncome.toFixed(2)}`,
      `Total Outflow,${totalExpense.toFixed(2)}`,
      `Net Balance,${net.toFixed(2)}`,
      `Total Transactions,${transactionsToExport.length}`,
    ];

    // Prepend UTF-8 BOM \uFEFF so Excel opens UTF-8 symbols and currency cleanly
    const csvContent = '\uFEFF' + [headers.join(','), ...rows, ...summaryRows].join('\r\n');
    const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.setAttribute('href', url);
    link.setAttribute('download', `Spendwise_${periodTitle.replace(/\s+/g, '_')}.csv`);
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
  };

  // 10. Excel (.xls) Export
  const exportToExcel = (transactionsToExport = transactions, periodTitle = 'Financial Statement') => {
    const categoryMap = new Map(categories.map((c) => [c.id, c.name]));
    const tripMap = new Map(trips.map((t) => [t.id, t.destination]));

    let totalIncome = 0;
    let totalExpense = 0;
    const catSpendMap = new Map<string, number>();

    transactionsToExport.forEach((t) => {
      const cat = t.category_id ? categoryMap.get(t.category_id) || 'Uncategorized' : 'None';
      if (t.type === 'income') {
        totalIncome += t.amount;
      } else {
        totalExpense += t.amount;
        catSpendMap.set(cat, (catSpendMap.get(cat) || 0) + t.amount);
      }
    });

    const netSavings = totalIncome - totalExpense;
    const savingsRate = totalIncome > 0 ? Math.round((netSavings / totalIncome) * 100) : 0;
    const generatedAt = new Date().toISOString().replace('T', ' ').substring(0, 16);

    const escapeXml = (s: string) =>
      sanitizeCsvCell(s || '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');

    let categoryRows = '';
    Array.from(catSpendMap.entries()).sort((a, b) => b[1] - a[1]).forEach(([name, spent]) => {
      const pct = totalExpense > 0 ? Math.round((spent / totalExpense) * 100) : 0;
      categoryRows += `   <Row>
    <Cell ss:StyleID="Bold"><Data ss:Type="String">${escapeXml(name)}</Data></Cell>
    <Cell ss:StyleID="CenterCell"><Data ss:Type="String">Expense</Data></Cell>
    <Cell ss:StyleID="Expense"><Data ss:Type="Number">${spent}</Data></Cell>
    <Cell ss:StyleID="NumberCell"><Data ss:Type="String">${pct}%</Data></Cell>
   </Row>\n`;
    });

    let transactionRows = '';
    transactionsToExport.forEach((t) => {
      const cat = escapeXml(t.category_id ? categoryMap.get(t.category_id) || 'General' : 'General');
      const trip = escapeXml(t.trip_id ? tripMap.get(t.trip_id) || '-' : '-');
      const note = escapeXml(t.note || '');
      const typeStyle = t.type === 'income' ? 'Income' : 'Expense';
      transactionRows += `   <Row>
    <Cell ss:StyleID="CenterCell"><Data ss:Type="String">${t.date}</Data></Cell>
    <Cell ss:StyleID="CenterCell"><Data ss:Type="String">${t.type.toUpperCase()}</Data></Cell>
    <Cell><Data ss:Type="String">${cat}</Data></Cell>
    <Cell><Data ss:Type="String">${trip}</Data></Cell>
    <Cell ss:StyleID="${typeStyle}"><Data ss:Type="Number">${t.amount}</Data></Cell>
    <Cell ss:StyleID="CenterCell"><Data ss:Type="String">${t.payment_method.toUpperCase()}</Data></Cell>
    <Cell><Data ss:Type="String">${note}</Data></Cell>
   </Row>\n`;
    });

    const xml = `<?xml version="1.0" encoding="UTF-8"?>
<?mso-application progid="Excel.Sheet"?>
<Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet"
 xmlns:o="urn:schemas-microsoft-com:office:office"
 xmlns:x="urn:schemas-microsoft-com:office:excel"
 xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet"
 xmlns:html="http://www.w3.org/TR/REC-html40">
 <DocumentProperties xmlns="urn:schemas-microsoft-com:office:office">
  <Author>Spendwise</Author>
  <Created>${generatedAt}</Created>
 </DocumentProperties>
 <Styles>
  <Style ss:ID="Default" ss:Name="Normal">
   <Alignment ss:Vertical="Center"/>
   <Font ss:FontName="Segoe UI" ss:Size="10" ss:Color="#1E293B"/>
  </Style>
  <Style ss:ID="Title">
   <Font ss:FontName="Segoe UI" ss:Size="16" ss:Bold="1" ss:Color="#4F46E5"/>
  </Style>
  <Style ss:ID="Header">
   <Font ss:FontName="Segoe UI" ss:Size="11" ss:Bold="1" ss:Color="#FFFFFF"/>
   <Interior ss:Color="#4F46E5" ss:Pattern="Solid"/>
   <Alignment ss:Horizontal="Center"/>
  </Style>
  <Style ss:ID="SectionHeader">
   <Font ss:FontName="Segoe UI" ss:Size="12" ss:Bold="1" ss:Color="#1E293B"/>
   <Interior ss:Color="#EEF2FF" ss:Pattern="Solid"/>
  </Style>
  <Style ss:ID="Bold">
   <Font ss:FontName="Segoe UI" ss:Size="10" ss:Bold="1"/>
  </Style>
  <Style ss:ID="Income">
   <Font ss:FontName="Segoe UI" ss:Size="10" ss:Bold="1" ss:Color="#10B981"/>
   <Alignment ss:Horizontal="Right"/>
  </Style>
  <Style ss:ID="Expense">
   <Font ss:FontName="Segoe UI" ss:Size="10" ss:Bold="1" ss:Color="#EF4444"/>
   <Alignment ss:Horizontal="Right"/>
  </Style>
  <Style ss:ID="NumberCell"><Alignment ss:Horizontal="Right"/></Style>
  <Style ss:ID="CenterCell"><Alignment ss:Horizontal="Center"/></Style>
 </Styles>
 <Worksheet ss:Name="Financial Summary">
  <Table ss:DefaultRowHeight="20">
   <Column ss:Width="160"/>
   <Column ss:Width="140"/>
   <Column ss:Width="120"/>
   <Row ss:Height="28"><Cell ss:StyleID="Title"><Data ss:Type="String">Spendwise Financial Statement</Data></Cell></Row>
   <Row><Cell><Data ss:Type="String">Period: ${escapeXml(periodTitle)} | Generated: ${generatedAt}</Data></Cell></Row>
   <Row><Cell><Data ss:Type="String"></Data></Cell></Row>
   <Row ss:Height="22">
    <Cell ss:StyleID="SectionHeader"><Data ss:Type="String">Executive Summary</Data></Cell>
    <Cell ss:StyleID="SectionHeader"><Data ss:Type="String">Amount (${currency.symbol})</Data></Cell>
    <Cell ss:StyleID="SectionHeader"><Data ss:Type="String">Status</Data></Cell>
   </Row>
   <Row>
    <Cell ss:StyleID="Bold"><Data ss:Type="String">Total Inflow (Income)</Data></Cell>
    <Cell ss:StyleID="Income"><Data ss:Type="Number">${totalIncome}</Data></Cell>
    <Cell ss:StyleID="CenterCell"><Data ss:Type="String">Credit</Data></Cell>
   </Row>
   <Row>
    <Cell ss:StyleID="Bold"><Data ss:Type="String">Total Outflow (Expenses)</Data></Cell>
    <Cell ss:StyleID="Expense"><Data ss:Type="Number">${totalExpense}</Data></Cell>
    <Cell ss:StyleID="CenterCell"><Data ss:Type="String">Debit</Data></Cell>
   </Row>
   <Row>
    <Cell ss:StyleID="Bold"><Data ss:Type="String">Net Savings Balance</Data></Cell>
    <Cell ss:StyleID="${netSavings >= 0 ? 'Income' : 'Expense'}"><Data ss:Type="Number">${netSavings}</Data></Cell>
    <Cell ss:StyleID="CenterCell"><Data ss:Type="String">${netSavings >= 0 ? 'Surplus' : 'Deficit'}</Data></Cell>
   </Row>
   <Row>
    <Cell ss:StyleID="Bold"><Data ss:Type="String">Savings Rate</Data></Cell>
    <Cell ss:StyleID="NumberCell"><Data ss:Type="String">${savingsRate}%</Data></Cell>
    <Cell ss:StyleID="CenterCell"><Data ss:Type="String">${savingsRate >= 20 ? 'Healthy' : 'Needs Attention'}</Data></Cell>
   </Row>
   <Row><Cell><Data ss:Type="String"></Data></Cell></Row>
   <Row ss:Height="22">
    <Cell ss:StyleID="SectionHeader"><Data ss:Type="String">Category Breakdown</Data></Cell>
    <Cell ss:StyleID="SectionHeader"><Data ss:Type="String">Type</Data></Cell>
    <Cell ss:StyleID="SectionHeader"><Data ss:Type="String">Spent (${currency.symbol})</Data></Cell>
    <Cell ss:StyleID="SectionHeader"><Data ss:Type="String">Share (%)</Data></Cell>
   </Row>
${categoryRows}
  </Table>
 </Worksheet>
 <Worksheet ss:Name="Transactions Ledger">
  <Table ss:DefaultRowHeight="20">
   <Column ss:Width="90"/>
   <Column ss:Width="80"/>
   <Column ss:Width="140"/>
   <Column ss:Width="120"/>
   <Column ss:Width="100"/>
   <Column ss:Width="110"/>
   <Column ss:Width="220"/>
   <Row ss:Height="24">
    <Cell ss:StyleID="Header"><Data ss:Type="String">Date</Data></Cell>
    <Cell ss:StyleID="Header"><Data ss:Type="String">Type</Data></Cell>
    <Cell ss:StyleID="Header"><Data ss:Type="String">Category</Data></Cell>
    <Cell ss:StyleID="Header"><Data ss:Type="String">Trip / Event</Data></Cell>
    <Cell ss:StyleID="Header"><Data ss:Type="String">Amount (${currency.symbol})</Data></Cell>
    <Cell ss:StyleID="Header"><Data ss:Type="String">Payment Method</Data></Cell>
    <Cell ss:StyleID="Header"><Data ss:Type="String">Notes</Data></Cell>
   </Row>
${transactionRows}
  </Table>
 </Worksheet>
</Workbook>`;

    const blob = new Blob([xml], { type: 'application/vnd.ms-excel;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.setAttribute('href', url);
    link.setAttribute('download', `Spendwise_${periodTitle.replace(/\s+/g, '_')}.xls`);
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
  };

  const updateUserProfile = useCallback(async (updates: Partial<UserProfile>) => {
    setUserProfile((prev) => {
      const name = (updates.name !== undefined ? updates.name : prev.name).trim() || 'Alex Morgan';
      const email = (updates.email !== undefined ? updates.email : prev.email).trim() || 'alex.morgan@spendwise.app';
      const initials = updates.initials?.trim() || name.split(' ').filter(Boolean).slice(0, 2).map((s: string) => s[0].toUpperCase()).join('') || 'SW';
      const bio = updates.bio !== undefined ? updates.bio : prev.bio;
      const updated: UserProfile = { name, email, initials, bio };
      try {
        localStorage.setItem('spendwise_user_profile', JSON.stringify(updated));
      } catch (err) {
        console.error('Failed to save profile to localStorage', err);
      }
      return updated;
    });

    if (isSupabaseLive && user?.id) {
      try {
        await supabase.auth.updateUser({
          data: {
            full_name: updates.name,
            bio: updates.bio,
          },
        });
      } catch (err) {
        console.warn('Could not sync profile to Supabase user metadata', err);
      }
    }
  }, [isSupabaseLive, user, supabase]);

  // Enrich transactions with category and trip objects (guaranteed deduplicated by ID)
  const enrichedTransactions = useMemo(() => {
    const categoryMap = new Map(categories.map((c) => [c.id, c]));
    const tripMap = new Map(trips.map((t) => [t.id, t]));

    return deduplicateById(transactions).map((t) => ({
      ...t,
      category: t.category_id ? categoryMap.get(t.category_id) || null : null,
      trip: t.trip_id ? tripMap.get(t.trip_id) || null : null,
    }));
  }, [transactions, categories, trips]);

  const login = useCallback((email: string, name?: string) => {
    const cleanName = name || email.split('@')[0].replace('.', ' ')
      .split(' ')
      .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
      .join(' ') || 'User';
    const initials = cleanName
      .split(' ')
      .slice(0, 2)
      .map((s) => s[0].toUpperCase())
      .join('') || 'SW';
    const profile = { name: cleanName, email, initials, bio: 'Personal Finance & Travel Budgeter' };
    setUserProfile(profile);
    setIsLoggedIn(true);
    // On first login, keep transactions, budgets, and trips empty if not in storage
    const hasStoredTxs = localStorage.getItem(`${LOCAL_STORAGE_KEY_PREFIX}transactions`);
    if (!hasStoredTxs) {
      setTransactions([]);
      setBudgets([]);
      setTrips([]);
    }
    try {
      localStorage.setItem('spendwise_user_profile', JSON.stringify(profile));
      localStorage.setItem('spendwise_is_logged_in', 'true');
    } catch (_) {}

    if (isSupabaseConfigured()) {
      fetchRemoteData(email);
    }
  }, [fetchRemoteData]);

  // Loans & EMI Actions
  const setAutoMarkEmiPaid = useCallback((enabled: boolean) => {
    setAutoMarkEmiPaidState(enabled);
    try {
      localStorage.setItem('spendwise_auto_mark_emi', enabled ? 'true' : 'false');
    } catch (_) {}
  }, []);

  const upsertLoan = async (
    loanInput: Omit<Loan, 'id' | 'created_at' | 'updated_at' | 'user_id'> & { id?: string }
  ): Promise<Loan> => {
    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
    const now = new Date().toISOString();
    const id = loanInput.id || (typeof crypto !== 'undefined' && crypto.randomUUID ? crypto.randomUUID() : `loan-${Date.now()}`);
    const existing = loans.find((l) => l.id === id);
    const fullLoan: Loan = {
      ...loanInput,
      id,
      user_id: existing?.user_id || targetUserId,
      created_at: existing?.created_at || now,
      updated_at: now,
    };

    setLoans((prev) => {
      const idx = prev.findIndex((l) => l.id === id);
      if (idx >= 0) {
        return prev.map((l) => (l.id === id ? fullLoan : l));
      }
      return [fullLoan, ...prev];
    });

    if (isSupabaseLive && targetUserId !== 'demo-user') {
      try {
        const { data, error } = await supabase
          .from('loans')
          .upsert({
            id: fullLoan.id,
            user_id: fullLoan.user_id,
            name: fullLoan.name,
            lender: fullLoan.lender,
            type: fullLoan.type,
            principal_paise: fullLoan.principal_paise,
            interest_rate_bps: fullLoan.interest_rate_bps,
            tenure_months: fullLoan.tenure_months,
            start_date: fullLoan.start_date,
            emi_amount_paise: fullLoan.emi_amount_paise,
            is_custom_emi: fullLoan.is_custom_emi,
            emi_due_day: fullLoan.emi_due_day,
            payment_method: fullLoan.payment_method,
            status: fullLoan.status,
            notes: fullLoan.notes,
            auto_mark_paid: fullLoan.auto_mark_paid,
            reminder_enabled: fullLoan.reminder_enabled,
            rate_changes_json: fullLoan.rate_changes_json,
            created_at: fullLoan.created_at,
            updated_at: fullLoan.updated_at,
          })
          .select()
          .single();
        if (error) throw error;
        if (data) {
          const saved = data as Loan;
          setLoans((prev) => prev.map((l) => (l.id === id ? saved : l)));
          return saved;
        }
      } catch (err) {
        console.error('Error upserting loan in Supabase', err);
      }
    }
    return fullLoan;
  };

  const deleteLoan = async (id: string) => {
    setLoans((prev) => prev.filter((l) => l.id !== id));
    setLoanPayments((prev) => prev.filter((p) => p.loan_id !== id));

    if (isSupabaseLive) {
      try {
        await supabase.from('loan_payments').delete().eq('loan_id', id);
        await supabase.from('loans').delete().eq('id', id);
      } catch (err) {
        console.error('Error deleting loan in Supabase', err);
      }
    }
  };

  const recordLoanPaymentWithTx = async (params: {
    loan: Loan;
    amountPaise: number;
    date: string;
    kind: 'EMI' | 'Part-payment' | 'Foreclosure';
    partPaymentMode: PartPaymentMode | null;
    paymentMethod?: string;
    forceClose?: boolean;
  }): Promise<LoanPayment> => {
    const { loan, amountPaise, date, kind, partPaymentMode, paymentMethod, forceClose } = params;
    const txInput = buildLoanExpenseTxInput({
      loan,
      amountPaise,
      date,
      paymentMethod,
      kind,
    });
    const createdTx = await addTransaction(txInput);
    const targetUserId = user?.id || (userProfile?.email && userProfile.email !== '' ? userProfile.email : 'user@spendwise.app');
    const payId = typeof crypto !== 'undefined' && crypto.randomUUID ? crypto.randomUUID() : `lp-${Date.now()}`;
    const payment = buildPartPaymentRecord({
      id: payId,
      userId: targetUserId,
      loanId: loan.id,
      date,
      amountPaise,
      kind,
      partPaymentMode,
      linkedTransactionId: createdTx.id,
    });

    const nextPaymentsForLoan = [...loanPayments.filter((p) => p.loan_id === loan.id), payment];
    setLoanPayments((prev) => [payment, ...prev]);

    const nextStatus = forceClose
      ? 'Closed'
      : resolveLoanStatusAfterPayments(loan, nextPaymentsForLoan);

    if (nextStatus !== loan.status) {
      await upsertLoan({ ...loan, status: nextStatus });
    }

    if (isSupabaseLive && targetUserId !== 'demo-user') {
      try {
        const { data, error } = await supabase
          .from('loan_payments')
          .upsert({
            id: payment.id,
            user_id: payment.user_id,
            loan_id: payment.loan_id,
            date: payment.date,
            amount_paise: payment.amount_paise,
            kind: payment.kind,
            part_payment_mode: payment.part_payment_mode,
            linked_transaction_id: payment.linked_transaction_id,
            created_at: payment.created_at,
          })
          .select()
          .single();
        if (error) throw error;
        if (data) {
          const saved = data as LoanPayment;
          setLoanPayments((prev) => prev.map((p) => (p.id === payment.id ? saved : p)));
          return saved;
        }
      } catch (err) {
        console.error('Error inserting loan payment in Supabase', err);
      }
    }
    return payment;
  };

  const markEmiPaid = async (
    loan: Loan,
    amountPaise: number,
    date: string = new Date().toISOString().split('T')[0],
    paymentMethod?: string
  ): Promise<LoanPayment> => {
    return recordLoanPaymentWithTx({
      loan,
      amountPaise,
      date,
      kind: 'EMI',
      partPaymentMode: null,
      paymentMethod,
    });
  };

  const addPartPayment = async (
    loan: Loan,
    amountPaise: number,
    date: string,
    mode: PartPaymentMode,
    paymentMethod?: string
  ): Promise<LoanPayment> => {
    return recordLoanPaymentWithTx({
      loan,
      amountPaise,
      date,
      kind: 'Part-payment',
      partPaymentMode: mode,
      paymentMethod,
    });
  };

  const forecloseLoan = async (
    loan: Loan,
    amountPaise: number,
    date: string = new Date().toISOString().split('T')[0],
    paymentMethod?: string
  ): Promise<LoanPayment> => {
    return recordLoanPaymentWithTx({
      loan,
      amountPaise,
      date,
      kind: 'Foreclosure',
      partPaymentMode: null,
      paymentMethod,
      forceClose: true,
    });
  };

  const deleteLoanPayment = async (paymentId: string, loanId: string) => {
    const target = loanPayments.find((p) => p.id === paymentId);
    const nextPayments = loanPayments.filter((p) => p.id !== paymentId);
    setLoanPayments(nextPayments);

    if (isSupabaseLive) {
      try {
        await supabase.from('loan_payments').delete().eq('id', paymentId);
      } catch (err) {
        console.error('Error deleting loan payment in Supabase', err);
      }
    }

    if (target?.linked_transaction_id) {
      setTransactions((prev) => prev.filter((t) => t.id !== target.linked_transaction_id));
      if (isSupabaseLive) {
        try {
          await supabase.from('transactions').delete().eq('id', target.linked_transaction_id);
        } catch (err) {
          console.error('Error deleting linked transaction in Supabase', err);
        }
      }
    }

    const loan = loans.find((l) => l.id === loanId);
    if (loan) {
      const remaining = nextPayments.filter((p) => p.loan_id === loanId);
      const nextStatus = resolveLoanStatusAfterPayments(loan, remaining);
      if (nextStatus !== loan.status) {
        await upsertLoan({ ...loan, status: nextStatus });
      }
    }
  };

  // Simplified Loan Tracker does not auto-record EMI expenses on due dates.

  const clearLocalFinanceCache = useCallback(() => {
    try {
      localStorage.removeItem(`${LOCAL_STORAGE_KEY_PREFIX}transactions`);
      localStorage.removeItem(`${LOCAL_STORAGE_KEY_PREFIX}budgets`);
      localStorage.removeItem(`${LOCAL_STORAGE_KEY_PREFIX}monthly_budget_plans`);
      localStorage.removeItem(`${LOCAL_STORAGE_KEY_PREFIX}budget_alert_logs`);
      localStorage.removeItem(`${LOCAL_STORAGE_KEY_PREFIX}trips`);
      localStorage.removeItem(`${LOCAL_STORAGE_KEY_PREFIX}loans`);
      localStorage.removeItem(`${LOCAL_STORAGE_KEY_PREFIX}loan_payments`);
      localStorage.removeItem(`${LOCAL_STORAGE_KEY_PREFIX}categories`);
    } catch (_) {}
  }, []);

  const clearAllData = useCallback(async () => {
    setTransactions([]);
    setBudgets([]);
    setMonthlyBudgetPlans([]);
    setBudgetAlertLogs([]);
    setTrips([]);
    setLoans([]);
    setLoanPayments([]);
    setCategories(DEFAULT_CATEGORIES);
    clearLocalFinanceCache();

    if (!isSupabaseLive) return;

    const queryIds = Array.from(
      new Set(
        [user?.id, userProfile?.email, user?.email].filter(
          (id): id is string => Boolean(id) && id !== 'demo-user' && id !== 'user@spendwise.app'
        )
      )
    );
    if (queryIds.length === 0) return;

    const tables = [
      'loan_payments',
      'loans',
      'budget_alert_logs',
      'monthly_budget_plans',
      'budgets',
      'transactions',
      'trips',
    ] as const;

    for (const table of tables) {
      try {
        await supabase.from(table).delete().in('user_id', queryIds);
      } catch (err) {
        console.warn(`Error clearing remote ${table}`, err);
      }
    }
    try {
      await supabase
        .from('categories')
        .delete()
        .in('user_id', queryIds)
        .eq('is_default', false);
    } catch (err) {
      console.warn('Error clearing remote custom categories', err);
    }
  }, [clearLocalFinanceCache, isSupabaseLive, supabase, user, userProfile]);

  const logout = useCallback(async () => {
    setIsLoggedIn(false);
    setUser(null);
    setUserProfile(DEFAULT_USER_PROFILE);
    setTransactions([]);
    setBudgets([]);
    setMonthlyBudgetPlans([]);
    setBudgetAlertLogs([]);
    setTrips([]);
    setLoans([]);
    setLoanPayments([]);
    setCategories(DEFAULT_CATEGORIES);
    clearLocalFinanceCache();
    try {
      localStorage.removeItem('spendwise_is_logged_in');
      localStorage.removeItem('spendwise_user_profile');
      if (isSupabaseConfigured()) {
        await supabase.auth.signOut();
      }
    } catch (_) {}
  }, [clearLocalFinanceCache, supabase]);

  const currency = CURRENCIES[currencyCode] || CURRENCIES.INR;

  const setVoiceLanguage = useCallback((lang: VoiceLanguage) => {
    const valid: VoiceLanguage = lang === 'ta-IN' ? 'ta-IN' : 'en-IN';
    setVoiceLanguageState(valid);
    try {
      localStorage.setItem('spendwise_voice_language', valid);
    } catch (_) {}
  }, []);

  return (
    <FinanceContext.Provider
      value={{
        transactions: enrichedTransactions,
        categories,
        budgets,
        monthlyBudgetPlans,
        budgetAlertLogs,
        trips,
        currency,
        setCurrencyCode,
        voiceLanguage,
        setVoiceLanguage,
        userProfile,
        updateUserProfile,
        user,
        isLoggedIn,
        login,
        logout,
        isSupabaseLive,
        isRealtimeConnected,
        isLoading,
        addTransaction,
        updateTransaction,
        deleteTransaction,
        addCategory,
        updateCategory,
        deleteCategory,
        setCategoryBudget,
        saveMonthlyBudgetPlanAndAllocations,
        ensureMonthBudgetsInitialized,
        deleteBudget,
        addTrip,
        updateTrip,
        deleteTrip,
        loans,
        loanPayments,
        autoMarkEmiPaid,
        setAutoMarkEmiPaid,
        upsertLoan,
        deleteLoan,
        markEmiPaid,
        addPartPayment,
        forecloseLoan,
        deleteLoanPayment,
        exportToCSV,
        exportToExcel,
        clearAllData,
      }}
    >
      {children}
    </FinanceContext.Provider>
  );
}

export function useFinance() {
  const context = useContext(FinanceContext);
  if (!context) {
    throw new Error('useFinance must be used within a FinanceProvider');
  }
  return context;
}
