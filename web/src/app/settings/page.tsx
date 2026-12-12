'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { useFinance } from '@/context/finance-context';
import { CURRENCIES, CurrencyCode } from '@/types/database';
import { useSpendwiseTheme } from '@/components/theme-provider';
import { AppThemeMode, SPENDWISE_THEMES } from '@/lib/themes';
import { createClient } from '@/lib/supabase/client';
import { EditProfileModal } from '@/components/edit-profile-modal';
import { Modal } from '@/components/ui/modal';
import {
  Coins,
  Moon,
  Sun,
  Laptop,
  LogOut,
  LogIn,
  Database,
  User,
  Check,
  Edit3,
  Mic,
  Landmark,
  ChevronRight,
  Palette,
  Trash2,
  AlertTriangle,
} from 'lucide-react';

export default function SettingsPage() {
  const {
    currency,
    setCurrencyCode,
    voiceLanguage,
    setVoiceLanguage,
    userProfile,
    user,
    isSupabaseLive,
    isRealtimeConnected,
    clearAllData,
  } = useFinance();
  const { themeId, mode, resolvedMode, setThemeId, setThemeMode } = useSpendwiseTheme();
  const supabase = createClient();

  const [isLoggingOut, setIsLoggingOut] = useState(false);
  const [isEditProfileOpen, setIsEditProfileOpen] = useState(false);
  const [isClearModalOpen, setIsClearModalOpen] = useState(false);
  const [isClearingData, setIsClearingData] = useState(false);
  const [clearStatusMessage, setClearStatusMessage] = useState<string | null>(null);

  const handleLogout = async () => {
    setIsLoggingOut(true);
    try {
      if (isSupabaseLive) {
        await supabase.auth.signOut();
      }
      window.location.href = '/login';
    } finally {
      setIsLoggingOut(false);
    }
  };

  return (
    <div className="space-y-6 max-w-3xl animate-in fade-in duration-300 pb-16">
      <div>
        <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight text-foreground">
          Settings
        </h1>
        <p className="text-sm text-muted-foreground mt-1">
          Profile, preferences, default currency, and cloud synchronization
        </p>
      </div>

      {/* User Profile Card */}
      <div className="p-7 rounded-3xl fintech-card space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-4">
            <div className="w-14 h-14 rounded-2xl bg-primary/15 border border-primary/30 text-accent flex items-center justify-center font-black text-xl shadow-inner shrink-0">
              {userProfile.initials}
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h2 className="text-lg font-bold text-foreground">{userProfile.name}</h2>
                <span className="px-2 py-0.5 rounded-full bg-income/10 text-income text-[10px] font-bold border border-income/25">
                  Active
                </span>
              </div>
              <p className="text-xs text-muted-foreground mt-0.5">{userProfile.email}</p>
              {userProfile.bio && (
                <p className="text-xs text-muted-foreground/80 mt-1 italic">
                  &ldquo;{userProfile.bio}&rdquo;
                </p>
              )}
            </div>
          </div>

          <button
            onClick={() => setIsEditProfileOpen(true)}
            className="px-4 py-2.5 rounded-2xl bg-primary hover:bg-primary/90 text-primary-foreground text-xs font-bold flex items-center justify-center gap-2 shadow-sm transition-all active:scale-[0.98] shrink-0"
          >
            <Edit3 className="w-3.5 h-3.5" />
            <span>Edit Profile</span>
          </button>
        </div>
      </div>

      {/* Appearance (6 Themes + System / Light / Dark Mode) */}
      <div className="p-7 rounded-3xl fintech-card space-y-5" data-testid="appearance-section">
        <div className="flex items-center gap-3.5">
          <div className="p-3 rounded-2xl bg-primary/15 text-accent">
            <Palette className="w-5 h-5" />
          </div>
          <div>
            <h2 className="text-base font-bold text-foreground">Appearance</h2>
            <p className="text-xs text-muted-foreground">
              Choose your color palette and light or dark mode
            </p>
          </div>
        </div>

        {/* (a) Theme Horizontal Strip */}
        <div className="space-y-2.5">
          <span className="block text-xs font-bold uppercase tracking-wider text-muted-foreground">
            Theme
          </span>
          <div
            className="flex gap-3 overflow-x-auto pb-2 snap-x"
            role="radiogroup"
            aria-label="Color theme"
          >
            {SPENDWISE_THEMES.map((t) => {
              const isSelected = themeId === t.id;
              return (
                <button
                  key={t.id}
                  type="button"
                  role="radio"
                  aria-checked={isSelected}
                  data-testid={`theme-card-${t.id}`}
                  onClick={() => setThemeId(t.id)}
                  className={`shrink-0 w-36 rounded-2xl p-2.5 text-left transition-all snap-start border-2 ${
                    isSelected
                      ? 'border-accent ring-2 ring-accent/40 shadow-md'
                      : 'border-border hover:border-accent/50'
                  } bg-surface`}
                >
                  {/* Mini Theme Preview scoped via data-theme + active mode */}
                  <div
                    data-theme={t.id}
                    data-mode={resolvedMode}
                    className="relative h-20 rounded-xl overflow-hidden p-2 flex flex-col justify-between bg-background border border-border"
                  >
                    <div
                      className="absolute -top-4 -left-4 w-16 h-16 rounded-full blur-md bg-[rgb(var(--c-bg-glow))] opacity-55 pointer-events-none"
                      aria-hidden="true"
                    />
                    <div className="relative z-10 flex items-center justify-between">
                      <span className="w-3 h-3 rounded-full bg-primary shadow-sm" />
                      {isSelected && (
                        <span className="w-4 h-4 rounded-full bg-primary text-primary-foreground flex items-center justify-center">
                          <Check className="w-2.5 h-2.5 stroke-[3]" />
                        </span>
                      )}
                    </div>
                    <div className="relative z-10 rounded-lg bg-surface border border-border px-2 py-1.5 flex items-center justify-between">
                      <span className="h-1.5 w-8 rounded-full bg-foreground/80" />
                      <span className="h-1.5 w-4 rounded-full bg-accent" />
                    </div>
                  </div>
                  <p className="text-xs font-bold text-foreground mt-2 truncate">{t.name}</p>
                </button>
              );
            })}
          </div>
        </div>

        {/* (b) Mode 3-way Segmented Control: System | Light | Dark */}
        <div className="space-y-2.5">
          <span className="block text-xs font-bold uppercase tracking-wider text-muted-foreground">
            Mode
          </span>
          <div
            className="grid grid-cols-3 gap-2 p-1.5 rounded-2xl bg-secondary/70 border border-border"
            role="radiogroup"
            aria-label="Theme mode"
          >
            {(
              [
                { id: 'system', label: 'System', Icon: Laptop },
                { id: 'light', label: 'Light', Icon: Sun },
                { id: 'dark', label: 'Dark', Icon: Moon },
              ] as Array<{ id: AppThemeMode; label: string; Icon: React.ComponentType<{ className?: string }> }>
            ).map(({ id, label, Icon }) => {
              const isSelected = mode === id;
              return (
                <button
                  key={id}
                  type="button"
                  role="radio"
                  aria-checked={isSelected}
                  data-testid={`mode-btn-${id}`}
                  onClick={() => setThemeMode(id)}
                  className={`py-2.5 px-3 rounded-xl flex items-center justify-center gap-2 text-xs font-bold transition-all ${
                    isSelected
                      ? 'bg-primary text-primary-foreground shadow-sm'
                      : 'text-muted-foreground hover:text-foreground'
                  }`}
                >
                  <Icon className="w-4 h-4" />
                  <span>{label}</span>
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {/* Currency Selection */}
      <div className="p-7 rounded-3xl fintech-card space-y-4">
        <div className="flex items-center gap-3.5">
          <div className="p-3 rounded-2xl bg-primary/15 text-accent">
            <Coins className="w-5 h-5" />
          </div>
          <div>
            <h2 className="text-base font-bold text-foreground">Default Currency</h2>
            <p className="text-xs text-muted-foreground">
              Used across dashboard metrics, budget limits, and CSV reports
            </p>
          </div>
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 pt-2">
          {(Object.keys(CURRENCIES) as CurrencyCode[]).map((code) => {
            const config = CURRENCIES[code];
            const isSelected = currency.code === code;

            return (
              <button
                key={code}
                onClick={() => setCurrencyCode(code)}
                className={`p-4 rounded-2xl border text-left transition-all ${
                  isSelected
                    ? 'border-accent bg-primary/15 text-accent shadow-sm'
                    : 'border-border bg-secondary/30 hover:bg-secondary/60 text-foreground'
                }`}
              >
                <div className="flex items-center justify-between">
                  <span className="text-2xl font-black">{config.symbol}</span>
                  {isSelected && <Check className="w-4 h-4 text-accent" />}
                </div>
                <p className="text-xs font-bold mt-1.5 text-foreground">{config.code}</p>
                <p className="text-[11px] text-muted-foreground truncate">{config.name}</p>
              </button>
            );
          })}
        </div>
      </div>

      {/* Voice Input Language & Privacy */}
      <div className="p-7 rounded-3xl fintech-card space-y-5">
        <div className="flex items-center gap-3.5">
          <div className="p-3 rounded-2xl bg-primary/15 text-accent">
            <Mic className="w-5 h-5" />
          </div>
          <div>
            <h2 className="text-base font-bold text-foreground">Voice Input Language</h2>
            <p className="text-xs text-muted-foreground">
              Choose spoken recognition language for Voice Entry
            </p>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          {[
            { tag: 'en-IN' as const, label: 'English (India)', sub: 'en-IN (Default)' },
            { tag: 'ta-IN' as const, label: 'Tamil', sub: 'ta-IN' },
          ].map((opt) => {
            const isSelected = voiceLanguage === opt.tag;
            return (
              <button
                key={opt.tag}
                type="button"
                onClick={() => setVoiceLanguage(opt.tag)}
                className={`p-4 rounded-2xl border flex items-center justify-between transition-all text-left ${
                  isSelected
                    ? 'border-accent bg-primary/15 text-foreground shadow-sm'
                    : 'border-border bg-secondary/30 hover:bg-secondary/60 text-muted-foreground'
                }`}
              >
                <div>
                  <p className="text-sm font-bold text-foreground">{opt.label}</p>
                  <p className="text-xs text-muted-foreground">{opt.sub}</p>
                </div>
                {isSelected && <Check className="w-4 h-4 text-accent" />}
              </button>
            );
          })}
        </div>

        <p className="text-xs text-muted-foreground leading-relaxed">
          Privacy notice: Speech may be processed by Google or your browser&apos;s speech recognition service. Spendwise never records or stores audio — only the transaction you confirm and save is stored.
        </p>
      </div>

      {/* Loans Settings */}
      <div className="p-7 rounded-3xl fintech-card space-y-4">
        <Link
          href="/loans"
          data-testid="settings-loans-link"
          className="flex items-center justify-between p-4 -mx-2 rounded-2xl hover:bg-secondary/40 transition-colors"
        >
          <div className="flex items-center gap-3.5">
            <div className="p-3 rounded-2xl bg-primary/15 text-accent">
              <Landmark className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-foreground">Loans</h2>
              <p className="text-xs text-muted-foreground">
                Track how much loan is remaining & payments
              </p>
            </div>
          </div>
          <ChevronRight className="w-5 h-5 text-muted-foreground" />
        </Link>
      </div>

      {/* Cloud & Realtime Status */}
      <div className="p-7 rounded-3xl fintech-card space-y-4">
        <div className="flex items-center gap-3.5">
          <div className="p-3 rounded-2xl bg-income/10 text-income">
            <Database className="w-5 h-5" />
          </div>
          <div>
            <h2 className="text-base font-bold text-foreground">Backend & Realtime Status</h2>
            <p className="text-xs text-muted-foreground">Multi-device sync state via Supabase PostgreSQL</p>
          </div>
        </div>

        <div className="p-4 rounded-2xl bg-secondary/40 border border-border flex items-center justify-between text-xs">
          <div className="flex items-center gap-2.5">
            <div
              className={`w-2.5 h-2.5 rounded-full ${
                isRealtimeConnected ? 'bg-income animate-pulse' : 'bg-muted-foreground'
              }`}
            />
            <span className="font-semibold text-foreground">
              {isRealtimeConnected ? 'Supabase Realtime Channel Connected' : isSupabaseLive ? 'Supabase Connected' : 'Local Offline Mode'}
            </span>
          </div>
          <span className="text-muted-foreground font-mono">postgres-cdc</span>
        </div>
      </div>

      {/* Clear All Data */}
      <div className="p-7 rounded-3xl fintech-card space-y-4 border border-expense/30">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3.5">
            <div className="p-3 rounded-2xl bg-expense/15 text-expense">
              <Trash2 className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-foreground">Clear All Data</h2>
              <p className="text-xs text-muted-foreground">
                Delete all entered transactions, budgets, trips, loans &amp; custom categories
              </p>
            </div>
          </div>

          <button
            type="button"
            data-testid="clear-all-data-button"
            disabled={isClearingData}
            onClick={() => {
              setClearStatusMessage(null);
              setIsClearModalOpen(true);
            }}
            className="px-4 py-2.5 rounded-2xl bg-expense/10 text-expense hover:bg-expense/20 text-xs font-bold flex items-center gap-2 transition-colors border border-expense/25 disabled:opacity-50"
          >
            <Trash2 className="w-3.5 h-3.5" />
            <span>Clear All Data</span>
          </button>
        </div>

        {clearStatusMessage && (
          <p
            data-testid="clear-all-data-status"
            className="text-xs font-semibold text-income bg-income/10 border border-income/25 rounded-xl px-3.5 py-2"
          >
            {clearStatusMessage}
          </p>
        )}
      </div>

      {/* User Session & Logout */}
      <div className="p-7 rounded-3xl fintech-card space-y-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-3.5">
            <div className="p-3 rounded-2xl bg-secondary text-foreground">
              <User className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-foreground">Active Session</h2>
              <p className="text-xs text-muted-foreground">
                {user?.email || 'Demo Mode (Offline Mock User)'}
              </p>
            </div>
          </div>

          {user ? (
            <button
              onClick={handleLogout}
              disabled={isLoggingOut}
              className="px-4 py-2 rounded-2xl bg-expense/10 text-expense hover:bg-expense/20 text-xs font-semibold flex items-center gap-2 transition-colors border border-expense/20"
            >
              <LogOut className="w-3.5 h-3.5" />
              <span>{isLoggingOut ? 'Signing out...' : 'Sign Out'}</span>
            </button>
          ) : (
            <Link
              href="/login"
              className="px-4 py-2 rounded-2xl bg-primary text-primary-foreground hover:bg-primary/90 text-xs font-semibold flex items-center gap-2 transition-colors shadow-sm"
            >
              <LogIn className="w-3.5 h-3.5" />
              <span>Sign In to Cloud Account</span>
            </Link>
          )}
        </div>
      </div>

      <EditProfileModal
        isOpen={isEditProfileOpen}
        onClose={() => setIsEditProfileOpen(false)}
      />

      <Modal
        isOpen={isClearModalOpen}
        onClose={() => {
          if (!isClearingData) setIsClearModalOpen(false);
        }}
        title="Clear All Data?"
        maxWidth="max-w-md"
      >
        <div className="space-y-5">
          <div className="flex items-start gap-3 p-4 rounded-2xl bg-expense/10 border border-expense/25">
            <AlertTriangle className="w-5 h-5 text-expense shrink-0 mt-0.5" />
            <p className="text-xs text-foreground leading-relaxed">
              Do you want to delete all entered transactions, budgets, monthly plans, trips, loans, and custom categories? Your account, theme, and default categories will remain.
            </p>
          </div>

          <div className="flex justify-end gap-2.5">
            <button
              type="button"
              disabled={isClearingData}
              onClick={() => setIsClearModalOpen(false)}
              className="px-4 py-2.5 rounded-2xl bg-secondary hover:bg-secondary/80 text-foreground text-xs font-semibold"
            >
              Cancel
            </button>
            <button
              type="button"
              data-testid="confirm-clear-all-data"
              disabled={isClearingData}
              onClick={async () => {
                setIsClearingData(true);
                try {
                  await clearAllData();
                  setIsClearModalOpen(false);
                  setClearStatusMessage('All entered data has been cleared.');
                } finally {
                  setIsClearingData(false);
                }
              }}
              className="px-5 py-2.5 rounded-2xl bg-expense text-white text-xs font-bold hover:opacity-90 disabled:opacity-50"
            >
              {isClearingData ? 'Clearing...' : 'Delete All'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
