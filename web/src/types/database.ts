export type TransactionType = 'expense' | 'income';

export type PaymentMethod = 'cash' | 'upi' | 'card' | 'bank_transfer' | 'net_banking';

export interface Category {
  id: string;
  user_id: string | null;
  name: string;
  type: TransactionType;
  icon: string;
  color: string;
  is_default: boolean;
  created_at: string;
  updated_at?: string;
}

export interface Trip {
  id: string;
  user_id: string;
  destination: string;
  start_date: string;
  end_date: string;
  budget: number;
  notes?: string | null;
  created_at: string;
  updated_at?: string;
}

export interface Transaction {
  id: string;
  user_id: string;
  category_id: string | null;
  trip_id?: string | null;
  type: TransactionType;
  amount: number;
  date: string; // YYYY-MM-DD
  note?: string | null;
  payment_method: PaymentMethod;
  created_at: string;
  updated_at?: string;
  // Joined relation fields for UI
  category?: Category | null;
  trip?: Trip | null;
}

export type BudgetEditScope = 'single_month' | 'future_months';

export interface Budget {
  id: string;
  user_id: string;
  category_id: string;
  month: number; // 1-12
  year: number;
  month_start?: string; // YYYY-MM-01
  repeat_monthly?: boolean; // default true
  amount: number;
  created_at: string;
  updated_at?: string;
  // Joined relation fields
  category?: Category | null;
}

export interface MonthlyBudgetPlan {
  id: string;
  user_id: string;
  month: string; // YYYY-MM-01
  total_amount: number;
  created_at: string;
  updated_at?: string;
}

export interface BudgetAlertLog {
  id: string;
  user_id: string;
  category_id: string;
  month_start: string; // YYYY-MM-01
  threshold: 80 | 100;
  triggered_at: string;
}

export type CurrencyCode = 'INR' | 'USD' | 'EUR' | 'GBP';

export interface CurrencyConfig {
  code: CurrencyCode;
  symbol: string;
  name: string;
}

export const CURRENCIES: Record<CurrencyCode, CurrencyConfig> = {
  INR: { code: 'INR', symbol: '₹', name: 'Indian Rupee' },
  USD: { code: 'USD', symbol: '$', name: 'US Dollar' },
  EUR: { code: 'EUR', symbol: '€', name: 'Euro' },
  GBP: { code: 'GBP', symbol: '£', name: 'British Pound' },
};

export type LoanType =
  | 'Home'
  | 'Car'
  | 'Personal'
  | 'Education'
  | 'Credit card EMI'
  | 'Gold'
  | 'Other';

export type LoanStatus = 'Active' | 'Closed';

export type LoanPaymentKind = 'EMI' | 'Part-payment' | 'Foreclosure';

export type PartPaymentMode = 'reduce_tenure' | 'reduce_emi';

export interface Loan {
  id: string;
  user_id: string;
  name: string;
  lender: string;
  type: LoanType;
  principal_paise: number;
  interest_rate_bps: number;
  tenure_months: number;
  start_date: string; // YYYY-MM-DD
  emi_amount_paise: number;
  is_custom_emi: boolean;
  emi_due_day: number;
  payment_method: PaymentMethod;
  status: LoanStatus;
  reminder_enabled: boolean;
  auto_mark_paid: boolean;
  rate_changes_json?: string | null;
  notes?: string | null;
  created_at: string;
  updated_at?: string;
}

export interface LoanPayment {
  id: string;
  user_id: string;
  loan_id: string;
  date: string; // YYYY-MM-DD
  amount_paise: number;
  kind: LoanPaymentKind;
  part_payment_mode?: PartPaymentMode | null;
  linked_transaction_id?: string | null;
  created_at: string;
  updated_at?: string;
}
