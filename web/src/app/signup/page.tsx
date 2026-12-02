'use client';

import React, { useState, useEffect } from 'react';
import Image from 'next/image';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { createClient, isSupabaseConfigured } from '@/lib/supabase/client';
import { useFinance } from '@/context/finance-context';
import { AlertCircle, CheckCircle2, Loader2 } from 'lucide-react';
import { GOOGLE_G_PATHS } from '@/lib/themes';

const GOOGLE_CLIENT_ID =
  process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID ||
  '314420522490-1fj4onjt5vp556fbbbnrs1audgcoefde.apps.googleusercontent.com';

function SignUpForm() {
  const router = useRouter();
  const supabase = createClient();
  const isConfigured = isSupabaseConfigured();
  const { login, isLoggedIn } = useFinance();

  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);

  const [nameError, setNameError] = useState('');
  const [emailError, setEmailError] = useState('');
  const [passwordError, setPasswordError] = useState('');
  const [confirmPasswordError, setConfirmPasswordError] = useState('');
  const [authError, setAuthError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');
  const [isLoading, setIsLoading] = useState(false);

  // Redirect if already logged in
  useEffect(() => {
    if (isLoggedIn) {
      router.push('/');
    }
  }, [isLoggedIn, router]);

  const validateForm = (): boolean => {
    let valid = true;
    setNameError('');
    setEmailError('');
    setPasswordError('');
    setConfirmPasswordError('');
    setAuthError('');

    if (!fullName.trim()) {
      setNameError('Name is required.');
      valid = false;
    }

    const cleanEmail = email.trim();
    if (!cleanEmail) {
      setEmailError('Email is required.');
      valid = false;
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(cleanEmail)) {
      setEmailError('Please enter a valid email address.');
      valid = false;
    }

    if (!password) {
      setPasswordError('Password is required.');
      valid = false;
    } else if (password.length < 6) {
      setPasswordError('Password must be at least 6 characters.');
      valid = false;
    }

    if (!confirmPassword) {
      setConfirmPasswordError('Please confirm your password.');
      valid = false;
    } else if (password !== confirmPassword) {
      setConfirmPasswordError('Passwords do not match.');
      valid = false;
    }

    return valid;
  };

  const handleSignUp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!validateForm()) return;

    const cleanEmail = email.trim();
    const cleanName = fullName.trim();
    setIsLoading(true);
    setAuthError('');
    setSuccessMessage('');

    try {
      if (isConfigured) {
        const { data, error } = await supabase.auth.signUp({
          email: cleanEmail,
          password: password,
          options: {
            data: { full_name: cleanName },
          },
        });

        if (error) {
          throw error;
        }

        if (data.user && !data.session) {
          setSuccessMessage('Account created! Please check your email inbox to confirm your email, then sign in.');
          setIsLoading(false);
          return;
        }

        login(cleanEmail, cleanName);
        router.push('/');
        return;
      }

      // Offline / Local Demo fallback
      login(cleanEmail, cleanName || 'Spendwise User');
      router.push('/');
    } catch (err: any) {
      setAuthError(err.message || 'Failed to create account.');
    } finally {
      setIsLoading(false);
    }
  };

  const handleGoogleSignIn = async () => {
    setAuthError('');
    setIsLoading(true);

    try {
      if (isConfigured) {
        const { error } = await supabase.auth.signInWithOAuth({
          provider: 'google',
          options: {
            redirectTo: `${window.location.origin}/auth/callback`,
          },
        });
        if (error) throw error;
        return;
      }

      login('mathi.dev@gmail.com', 'Mathi Dev');
      router.push('/');
    } catch (err: any) {
      setAuthError(err.message || 'Google sign-in error.');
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
            Create Account
          </h1>
          <p className="text-sm text-muted-foreground mt-1.5 leading-relaxed max-w-xs">
            Join Spendwise to master your personal finance & trips.
          </p>
        </div>

        {/* Auth Error Banner */}
        {authError && (
          <div className="mt-5 p-3 rounded-[10px] bg-expense/15 border border-expense/30 flex items-center gap-2.5 text-expense text-xs font-medium animate-shake">
            <AlertCircle className="w-4 h-4 shrink-0" />
            <span>{authError}</span>
          </div>
        )}

        {/* Success Banner */}
        {successMessage && (
          <div className="mt-5 p-3 rounded-[10px] bg-income/15 border border-income/30 flex items-center gap-2.5 text-income text-xs font-medium">
            <CheckCircle2 className="w-4 h-4 shrink-0" />
            <span>{successMessage}</span>
          </div>
        )}

        {/* Sign-Up Form */}
        <form onSubmit={handleSignUp} className="mt-5 space-y-3.5" noValidate>
          {/* Name Field */}
          <div>
            <label
              htmlFor="fullName"
              className="block text-xs font-semibold uppercase tracking-wider text-muted-foreground mb-1"
            >
              Name
            </label>
            <input
              id="fullName"
              type="text"
              value={fullName}
              onChange={(e) => {
                setFullName(e.target.value);
                if (nameError) setNameError('');
              }}
              placeholder="Enter name"
              autoComplete="name"
              className={`w-full h-[52px] px-3.5 rounded-[10px] bg-[var(--input-fill)] border text-sm text-foreground placeholder:text-muted-foreground/70 transition-all duration-150 outline-none ${
                nameError
                  ? 'border-expense ring-2 ring-expense/20'
                  : 'border-[var(--input-border)] focus:border-accent focus:ring-2 focus:ring-accent/25'
              }`}
            />
            {nameError && (
              <p className="text-xs text-expense mt-1 font-medium pl-0.5">{nameError}</p>
            )}
          </div>

          {/* Email Field */}
          <div>
            <label
              htmlFor="email"
              className="block text-xs font-semibold uppercase tracking-wider text-muted-foreground mb-1"
            >
              Email
            </label>
            <input
              id="email"
              type="email"
              value={email}
              onChange={(e) => {
                setEmail(e.target.value);
                if (emailError) setEmailError('');
                if (authError) setAuthError('');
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

          {/* Password Field */}
          <div>
            <label
              htmlFor="password"
              className="block text-xs font-semibold uppercase tracking-wider text-muted-foreground mb-1"
            >
              Password
            </label>
            <input
              id="password"
              type={showPassword ? 'text' : 'password'}
              value={password}
              onChange={(e) => {
                setPassword(e.target.value);
                if (passwordError) setPasswordError('');
              }}
              placeholder="Enter password"
              autoComplete="new-password"
              className={`w-full h-[52px] px-3.5 rounded-[10px] bg-[var(--input-fill)] border text-sm text-foreground placeholder:text-muted-foreground/70 transition-all duration-150 outline-none ${
                passwordError
                  ? 'border-expense ring-2 ring-expense/20'
                  : 'border-[var(--input-border)] focus:border-accent focus:ring-2 focus:ring-accent/25'
              }`}
            />
            {passwordError && (
              <p className="text-xs text-expense mt-1 font-medium pl-0.5">{passwordError}</p>
            )}
          </div>

          {/* Confirm Password Field */}
          <div>
            <label
              htmlFor="confirmPassword"
              className="block text-xs font-semibold uppercase tracking-wider text-muted-foreground mb-1"
            >
              Confirm Password
            </label>
            <input
              id="confirmPassword"
              type={showPassword ? 'text' : 'password'}
              value={confirmPassword}
              onChange={(e) => {
                setConfirmPassword(e.target.value);
                if (confirmPasswordError) setConfirmPasswordError('');
              }}
              placeholder="Confirm password"
              autoComplete="new-password"
              className={`w-full h-[52px] px-3.5 rounded-[10px] bg-[var(--input-fill)] border text-sm text-foreground placeholder:text-muted-foreground/70 transition-all duration-150 outline-none ${
                confirmPasswordError
                  ? 'border-expense ring-2 ring-expense/20'
                  : 'border-[var(--input-border)] focus:border-accent focus:ring-2 focus:ring-accent/25'
              }`}
            />
            {confirmPasswordError && (
              <p className="text-xs text-expense mt-1 font-medium pl-0.5">{confirmPasswordError}</p>
            )}
          </div>

          {/* Show Password Checkbox */}
          <div className="flex items-center gap-2 pt-0.5">
            <input
              id="show-password-signup"
              type="checkbox"
              checked={showPassword}
              onChange={(e) => setShowPassword(e.target.checked)}
              className="w-4 h-4 rounded border-[var(--input-border)] text-primary focus:ring-accent focus:ring-offset-0 cursor-pointer accent-primary"
            />
            <label
              htmlFor="show-password-signup"
              className="text-xs font-medium text-muted-foreground cursor-pointer select-none"
            >
              Show Password
            </label>
          </div>

          {/* Primary Action Button: CREATE ACCOUNT */}
          <button
            type="submit"
            disabled={isLoading}
            className="w-full h-[52px] mt-2 rounded-[10px] bg-primary hover:opacity-90 text-primary-foreground font-bold text-sm uppercase tracking-wider transition-all duration-150 shadow-md flex items-center justify-center gap-2 disabled:opacity-60 disabled:cursor-not-allowed cursor-pointer"
          >
            {isLoading ? (
              <>
                <Loader2 className="w-4 h-4 animate-spin text-primary-foreground" />
                <span>CREATING ACCOUNT...</span>
              </>
            ) : (
              <span>CREATE ACCOUNT</span>
            )}
          </button>
        </form>

        {/* OR Divider */}
        <div className="relative my-4 flex items-center justify-center">
          <div className="w-full border-t border-surface-border" />
          <span className="absolute px-3 bg-surface text-[11px] font-bold text-muted-foreground uppercase tracking-widest rounded-full">
            OR
          </span>
        </div>

        {/* Continue with Google Button */}
        <button
          type="button"
          onClick={handleGoogleSignIn}
          disabled={isLoading}
          className="w-full h-[52px] rounded-[10px] bg-[var(--input-fill)] hover:opacity-90 border border-[var(--input-border)] text-sm font-semibold text-foreground flex items-center justify-center gap-3 transition-colors duration-150 shadow-sm cursor-pointer disabled:opacity-60"
        >
          <svg className="w-5 h-5 shrink-0" viewBox="0 0 24 24">
            {Object.values(GOOGLE_G_PATHS).map((p, idx) => (
              <path key={idx} fill={p.color} d={p.d} />
            ))}
          </svg>
          <span>Continue with Google</span>
        </button>

        {/* Footer Link */}
        <div className="mt-5 text-center">
          <span className="text-xs text-muted-foreground">
            Already have an account?{' '}
          </span>
          <Link
            href="/login"
            className="text-xs font-bold text-accent hover:opacity-80 transition-colors underline underline-offset-2"
          >
            Log in
          </Link>
        </div>

      </div>
    </div>
  );
}

export default function SignUpPage() {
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
      <SignUpForm />
    </React.Suspense>
  );
}
