'use client';

import React, { useMemo, useState } from 'react';
import { Calculator } from 'lucide-react';
import type { PartPaymentMode } from '@/types/database';
import {
  calculateLoanSummary,
  formatInrPaise,
  previewPartPayment,
  rupeesToPaise,
} from '@/lib/loan-calculator';

interface EmiCalculatorViewProps {
  onSaveAsLoan: (prefill: {
    principalRupees: string;
    ratePercent: string;
    tenureMonths: string;
  }) => void;
}

export function EmiCalculatorView({ onSaveAsLoan }: EmiCalculatorViewProps) {
  const todayIso = new Date().toISOString().split('T')[0];

  const [principalRupees, setPrincipalRupees] = useState(1000000);
  const [ratePercent, setRatePercent] = useState(9);
  const [tenureMonths, setTenureMonths] = useState(120);
  const [showWhatIf, setShowWhatIf] = useState(false);
  const [prepayRupees, setPrepayRupees] = useState(100000);
  const [prepayMode, setPrepayMode] = useState<PartPaymentMode>('reduce_tenure');

  const loanInput = useMemo(
    () => ({
      id: 'calc',
      principal_paise: rupeesToPaise(principalRupees),
      interest_rate_bps: Math.round(ratePercent * 100),
      tenure_months: tenureMonths,
      start_date: todayIso,
      emi_amount_paise: 0,
      is_custom_emi: false,
      emi_due_day: new Date().getDate(),
      status: 'Active' as const,
      rate_changes_json: null,
    }),
    [principalRupees, ratePercent, tenureMonths, todayIso]
  );

  const summary = useMemo(() => calculateLoanSummary(loanInput, [], todayIso), [loanInput, todayIso]);

  const whatIfPreview = useMemo(() => {
    if (!showWhatIf || prepayRupees <= 0) return null;
    return previewPartPayment(loanInput, [], rupeesToPaise(prepayRupees), todayIso, prepayMode);
  }, [showWhatIf, prepayRupees, prepayMode, loanInput, todayIso]);

  const total = Math.max(1, loanInput.principal_paise + summary.totalInterestPayablePaise);
  const principalPct = Math.round((loanInput.principal_paise / total) * 100);

  return (
    <div className="space-y-6">
      {/* Result Hero */}
      <div className="p-6 sm:p-7 rounded-3xl fintech-card space-y-5">
        <div className="flex items-center justify-between flex-wrap gap-4">
          <div>
            <p className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
              Estimated Monthly EMI
            </p>
            <p className="text-3xl sm:text-4xl font-black text-[#D4AF6A] tabular-nums mt-1">
              {formatInrPaise(summary.calculatedEmiPaise)}
            </p>
          </div>
          <button
            type="button"
            onClick={() =>
              onSaveAsLoan({
                principalRupees: String(principalRupees),
                ratePercent: String(ratePercent),
                tenureMonths: String(tenureMonths),
              })
            }
            className="inline-flex items-center gap-2 px-5 py-3 rounded-2xl bg-[#D4AF6A] text-[#2A0F1A] text-sm font-bold min-h-[44px] hover:opacity-95"
          >
            <Calculator className="w-4 h-4" />
            Save as loan
          </button>
        </div>

        <div className="h-3 w-full rounded-full overflow-hidden flex bg-secondary">
          <div className="bg-emerald-500 h-full" style={{ width: `${principalPct}%` }} />
          <div className="bg-rose-500 h-full" style={{ width: `${100 - principalPct}%` }} />
        </div>

        <div className="grid grid-cols-3 gap-4 text-xs sm:text-sm">
          <div>
            <p className="text-muted-foreground">Principal</p>
            <p className="font-bold text-emerald-500 tabular-nums">
              {formatInrPaise(loanInput.principal_paise)}
            </p>
          </div>
          <div>
            <p className="text-muted-foreground">Total Interest</p>
            <p className="font-bold text-rose-500 tabular-nums">
              {formatInrPaise(summary.totalInterestPayablePaise)}
            </p>
          </div>
          <div>
            <p className="text-muted-foreground">Total Payable</p>
            <p className="font-bold text-foreground tabular-nums">
              {formatInrPaise(summary.totalPayablePaise)}
            </p>
          </div>
        </div>
      </div>

      {/* Sliders */}
      <div className="p-6 rounded-3xl fintech-card space-y-5">
        <div className="space-y-2">
          <div className="flex justify-between text-sm">
            <span className="font-semibold text-foreground">Loan Amount</span>
            <span className="font-bold text-[#D4AF6A] tabular-nums">
              {formatInrPaise(loanInput.principal_paise)}
            </span>
          </div>
          <input
            type="range"
            min={25000}
            max={10000000}
            step={25000}
            value={principalRupees}
            onChange={(e) => setPrincipalRupees(Number(e.target.value))}
            aria-label="Loan Amount"
            className="w-full accent-[#D4AF6A]"
          />
        </div>

        <div className="space-y-2">
          <div className="flex justify-between text-sm">
            <span className="font-semibold text-foreground">Interest Rate (% p.a.)</span>
            <span className="font-bold text-[#D4AF6A] tabular-nums">{ratePercent}%</span>
          </div>
          <input
            type="range"
            min={0}
            max={30}
            step={0.25}
            value={ratePercent}
            onChange={(e) => setRatePercent(Number(e.target.value))}
            aria-label="Interest Rate"
            className="w-full accent-[#D4AF6A]"
          />
        </div>

        <div className="space-y-2">
          <div className="flex justify-between text-sm">
            <span className="font-semibold text-foreground">Tenure</span>
            <span className="font-bold text-[#D4AF6A] tabular-nums">
              {tenureMonths} months ({(tenureMonths / 12).toFixed(1)} yrs)
            </span>
          </div>
          <input
            type="range"
            min={3}
            max={360}
            step={1}
            value={tenureMonths}
            onChange={(e) => setTenureMonths(Number(e.target.value))}
            aria-label="Tenure"
            className="w-full accent-[#D4AF6A]"
          />
        </div>
      </div>

      {/* What-If Part-Payment */}
      <div className="p-6 rounded-3xl fintech-card space-y-4">
        <label className="flex items-center justify-between gap-4 cursor-pointer">
          <div>
            <p className="text-sm font-bold text-foreground">What-if Part-Payment</p>
            <p className="text-xs text-muted-foreground">
              Simulate a lump-sum prepayment and compare tenure vs EMI reduction
            </p>
          </div>
          <input
            type="checkbox"
            checked={showWhatIf}
            onChange={(e) => setShowWhatIf(e.target.checked)}
            className="w-5 h-5 accent-[#D4AF6A]"
          />
        </label>

        {showWhatIf && (
          <div className="space-y-4 pt-2 border-t border-border/50">
            <div className="space-y-2">
              <div className="flex justify-between text-xs">
                <span className="text-muted-foreground">Lump-sum Prepayment</span>
                <span className="font-bold text-[#D4AF6A] tabular-nums">
                  {formatInrPaise(rupeesToPaise(prepayRupees))}
                </span>
              </div>
              <input
                type="range"
                min={10000}
                max={Math.max(20000, Math.round(principalRupees * 0.9))}
                step={10000}
                value={prepayRupees}
                onChange={(e) => setPrepayRupees(Number(e.target.value))}
                aria-label="Lump-sum Prepayment"
                className="w-full accent-[#D4AF6A]"
              />
            </div>

            <div className="flex gap-2">
              {(
                [
                  { id: 'reduce_tenure', label: 'Reduce Tenure' },
                  { id: 'reduce_emi', label: 'Reduce EMI' },
                ] as const
              ).map((m) => (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => setPrepayMode(m.id)}
                  className={`px-4 py-2 rounded-xl text-xs font-semibold border min-h-[40px] ${
                    prepayMode === m.id
                      ? 'bg-[#D4AF6A] text-[#2A0F1A] border-[#D4AF6A]'
                      : 'bg-secondary/40 text-foreground border-border'
                  }`}
                >
                  {m.label}
                </button>
              ))}
            </div>

            {whatIfPreview && (
              <div className="p-4 rounded-2xl bg-emerald-500/10 border border-emerald-500/25 text-xs space-y-1">
                <p className="font-bold text-emerald-500">
                  Interest Saved: {formatInrPaise(whatIfPreview.interestSavedPaise)}
                </p>
                <p className="text-foreground">
                  {prepayMode === 'reduce_tenure'
                    ? `Saves ${whatIfPreview.monthsSaved} months (${whatIfPreview.newTotalMonths} months left)`
                    : `New monthly EMI: ${formatInrPaise(whatIfPreview.newEmiPaise)}`}
                </p>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
