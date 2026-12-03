'use client';

import React, { useState } from 'react';
import { X } from 'lucide-react';
import type { Loan, LoanStatus } from '@/types/database';
import { paiseToRupees, rupeesToPaise } from '@/lib/loan-calculator';

interface LoanFormModalProps {
  initialLoan?: Loan | null;
  onClose: () => void;
  onSave: (
    data: Omit<Loan, 'id' | 'created_at' | 'updated_at' | 'user_id'> & { id?: string }
  ) => Promise<void> | void;
}

export function LoanFormModal({ initialLoan, onClose, onSave }: LoanFormModalProps) {
  const todayIso = new Date().toISOString().split('T')[0];

  const [name, setName] = useState(initialLoan?.name ?? '');
  const [lender, setLender] = useState(initialLoan?.lender ?? '');
  const [amountText, setAmountText] = useState(
    initialLoan ? String(Math.round(paiseToRupees(initialLoan.principal_paise))) : ''
  );
  const [status, setStatus] = useState<LoanStatus>(initialLoan?.status ?? 'Active');
  const [notes, setNotes] = useState(initialLoan?.notes ?? '');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanName = name.trim();
    const cleanLender = lender.trim();
    const amtVal = Number(amountText.replace(/,/g, ''));

    if (!cleanName) {
      setError('Please enter a loan name.');
      return;
    }
    if (!Number.isFinite(amtVal) || amtVal <= 0) {
      setError('Total loan amount must be greater than zero.');
      return;
    }

    setError(null);
    setSubmitting(true);
    try {
      await onSave({
        id: initialLoan?.id,
        name: cleanName,
        lender: cleanLender,
        type: initialLoan?.type || 'Personal',
        principal_paise: rupeesToPaise(amtVal),
        interest_rate_bps: 0,
        tenure_months: 12,
        start_date: initialLoan?.start_date || todayIso,
        emi_amount_paise: 0,
        is_custom_emi: false,
        emi_due_day: initialLoan?.emi_due_day || 1,
        payment_method: initialLoan?.payment_method || 'bank_transfer',
        status,
        reminder_enabled: false,
        auto_mark_paid: false,
        rate_changes_json: null,
        notes: notes.trim() || null,
      });
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to save loan');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm"
      role="dialog"
      aria-modal="true"
      aria-label={initialLoan ? 'Edit Loan' : 'Add Loan'}
    >
      <div className="w-full max-w-lg max-h-[92vh] overflow-y-auto rounded-3xl bg-card border border-border shadow-2xl p-6 space-y-5">
        <div className="flex items-center justify-between">
          <div>
            <h2 className="text-xl font-bold text-foreground">
              {initialLoan ? 'Edit Loan' : 'Add Loan'}
            </h2>
            <p className="text-xs text-muted-foreground">
              Enter the loan name and total loan amount.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="w-10 h-10 rounded-2xl bg-secondary/60 hover:bg-secondary flex items-center justify-center text-muted-foreground"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="space-y-1.5">
            <label className="text-xs font-semibold text-muted-foreground">Loan Name</label>
            <input
              type="text"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Home Loan, Car Loan, Friend"
              className="w-full px-4 py-2.5 rounded-2xl bg-secondary/60 border border-border text-sm text-foreground"
              required
            />
          </div>

          <div className="space-y-1.5">
            <label className="text-xs font-semibold text-muted-foreground">
              Total Loan Amount (₹)
            </label>
            <input
              type="number"
              min="1"
              step="1"
              value={amountText}
              onChange={(e) => setAmountText(e.target.value)}
              placeholder="50000"
              className="w-full px-4 py-2.5 rounded-2xl bg-secondary/60 border border-border text-sm text-foreground"
              required
            />
          </div>

          <div className="space-y-1.5">
            <label className="text-xs font-semibold text-muted-foreground">
              Lender / Person (optional)
            </label>
            <input
              type="text"
              value={lender}
              onChange={(e) => setLender(e.target.value)}
              placeholder="e.g. HDFC Bank, Rahul"
              className="w-full px-4 py-2.5 rounded-2xl bg-secondary/60 border border-border text-sm text-foreground"
            />
          </div>

          {initialLoan && (
            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-muted-foreground">Status</label>
              <div className="flex gap-2">
                {(['Active', 'Closed'] as LoanStatus[]).map((s) => (
                  <button
                    key={s}
                    type="button"
                    onClick={() => setStatus(s)}
                    className={`px-4 py-2 rounded-2xl text-xs font-semibold border transition-all ${
                      status === s
                        ? 'bg-primary text-primary-foreground border-primary'
                        : 'bg-secondary/50 text-muted-foreground border-border hover:text-foreground'
                    }`}
                  >
                    {s === 'Closed' ? 'Paid Off' : 'Active'}
                  </button>
                ))}
              </div>
            </div>
          )}

          <div className="space-y-1.5">
            <label className="text-xs font-semibold text-muted-foreground">Notes (optional)</label>
            <textarea
              rows={2}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="Optional notes"
              className="w-full px-4 py-2.5 rounded-2xl bg-secondary/60 border border-border text-sm text-foreground"
            />
          </div>

          {error && (
            <p className="text-xs font-semibold text-expense bg-expense/10 border border-expense/25 rounded-xl px-3 py-2">
              {error}
            </p>
          )}

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="px-5 py-2.5 rounded-2xl bg-secondary text-foreground text-sm font-semibold min-h-[44px]"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-6 py-2.5 rounded-2xl bg-primary text-primary-foreground text-sm font-bold min-h-[44px] hover:opacity-95 disabled:opacity-50"
            >
              {submitting ? 'Saving...' : initialLoan ? 'Update Loan' : 'Save Loan'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
