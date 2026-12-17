'use client';

import React, { useState } from 'react';
import Image from 'next/image';
import Link from 'next/link';
import { createClient, isSupabaseConfigured } from '@/lib/supabase/client';
import { AlertCircle, CheckCircle2, Loader2, ArrowLeft } from 'lucide-react';

function ForgotPasswordForm() {
  const supabase = createClient();
  const isConfigured = isSupabaseConfigured();

  const [email, setEmail] = useState('');
  const [emailError, setEmailError] = useState('');
  const [statusMessage, setStatusMessage] = useState<{ type: 'success' | 'error'; text: string } | null>(null);
  const [isLoading, setIsLoading] = useState(false);

  const handleResetPassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setEmailError('');
    setStatusMessage(null);

    const cleanEmail = email.trim();
    if (!cleanEmail) {
      setEmailError('Email is required.');
      return;
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(cleanEmail)) {
      setEmailError('Please enter a valid email address.');
      return;
    }

    setIsLoading(true);

    try {
      if (isConfigured) {
        const { error } = await supabase.auth.resetPasswordForEmail(cleanEmail, {
          redirectTo: `${window.location.origin}/auth/callback?next=/settings`,
        });
        if (error) throw error;
      }

      setStatusMessage({
        type: 'success',
        text: `If an account exists for ${cleanEmail}, we have sent password reset instructions.`,
      });
    } catch (err: any) {
      const raw = String(err?.message || '').toLowerCase();
      setStatusMessage({
        type: 'error',
        text: raw.includes('rate limit')
          ? 'Too many reset attempts. Please wait a minute and try again.'
          : 'Unable to send reset email right now. Please check your connection and try again.',
      });
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="min-h-screen w-full flex items-center justify-center p-4 sm:p-6 bg-background text-foreground">
      {/* Centered Card (max-width 440px) */}
      <div className="w-full max-w-[440px] bg-surface text-foreground rounded-[16px] shadow-2xl border border-surface-border p-8 sm:p-10 transition-all duration-200 backdrop-blur-md">
        
        {/* Top: Spendwise Logo Icon (56px) */}
        <div className="flex flex-col items-center text-center">
          <div className="w-14 h-14 relative mb-3">
            <Image
              src="/spendwise-icon.svg"
              alt="Spendwise"
              width={56}
              height={56}
              priority
              className="w-14 h-14 object-contain drop-shadow-md"
            />
          </div>

          <h1 className="text-2xl font-bold tracking-tight text-foreground">
            Forgot Password
          </h1>
          <p className="text-sm text-muted-foreground mt-1.5 leading-relaxed max-w-xs">
            Enter your email and we'll send a password reset link.
          </p>
        </div>

        {/* Status Message */}
        {statusMessage && (
          <div
            className={`mt-6 p-3 rounded-[10px] border flex items-center gap-2.5 text-xs font-medium ${
              statusMessage.type === 'success'
                ? 'bg-income/15 border-income/30 text-income'
                : 'bg-expense/15 border-expense/30 text-expense'
            }`}
          >
            {statusMessage.type === 'success' ? (
              <CheckCircle2 className="w-4 h-4 shrink-0 text-income" />
            ) : (
              <AlertCircle className="w-4 h-4 shrink-0 text-expense" />
            )}
            <span>{statusMessage.text}</span>
          </div>
        )}

        {/* Form */}
        <form onSubmit={handleResetPassword} className="mt-6 space-y-4" noValidate>
          <div>
            <label
              htmlFor="reset-email"
              className="block text-xs font-semibold uppercase tracking-wider text-muted-foreground mb-1.5"
            >
              Email
            </label>
            <input
              id="reset-email"
              type="email"
              value={email}
              onChange={(e) => {
                setEmail(e.target.value);
                if (emailError) setEmailError('');
                if (statusMessage) setStatusMessage(null);
              }}
              placeholder="Enter email"
              autoComplete="email"
              className={`w-full h-[52px] px-3.5 rounded-[10px] bg-[var(--input-fill)] border text-sm text-foreground placeholder:text-muted-foreground/70 transition-all duration-150 outline-none ${
                emailError
                  ? 'border-expense ring-2 ring-expense/20'
                  : 'border-[var(--input-border)] focus:border-accent focus:ring-2 focus:ring-accent/25'
              }`}
            />
            {emailError && (
              <p className="text-xs text-expense mt-1 font-medium pl-0.5">{emailError}</p>
            )}
          </div>

          <button
            type="submit"
            disabled={isLoading}
            className="w-full h-[52px] mt-2 rounded-[10px] bg-primary hover:opacity-90 text-primary-foreground font-bold text-sm uppercase tracking-wider transition-all duration-150 shadow-md flex items-center justify-center gap-2 disabled:opacity-60 disabled:cursor-not-allowed cursor-pointer"
          >
            {isLoading ? (
              <>
                <Loader2 className="w-4 h-4 animate-spin text-primary-foreground" />
                <span>SENDING LINK...</span>
              </>
            ) : (
              <span>SEND RESET LINK</span>
            )}
          </button>
        </form>

        {/* Back to Login */}
        <div className="mt-6 text-center">
          <Link
            href="/login"
            className="inline-flex items-center gap-1.5 text-xs font-bold text-accent hover:opacity-80 transition-colors underline underline-offset-2"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            <span>Back to Login</span>
          </Link>
        </div>

      </div>
    </div>
  );
}

export default function ForgotPasswordPage() {
  return (
    <React.Suspense
      fallback={
        <div className="min-h-screen bg-background flex items-center justify-center text-muted-foreground">
          <div className="flex items-center gap-2">
            <div className="w-5 h-5 border-2 border-primary border-t-transparent rounded-full animate-spin" />
            <span className="text-sm font-medium">Loading Spendwise...</span>
          </div>
        </div>
      }
    >
      <ForgotPasswordForm />
    </React.Suspense>
  );
}
