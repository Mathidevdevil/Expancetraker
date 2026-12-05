'use client';

import React, { useState, useEffect } from 'react';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { createClient, isSupabaseConfigured } from '@/lib/supabase/client';
import { useFinance } from '@/context/finance-context';
import { AlertCircle, Loader2 } from 'lucide-react';
import { Login3DScene } from '@/components/login-3d-scene';
import { GOOGLE_G_PATHS } from '@/lib/themes';

const GOOGLE_CLIENT_ID =
  process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID ||
  '314420522490-1fj4onjt5vp556fbbbnrs1audgcoefde.apps.googleusercontent.com';

function LoginForm() {
  const router = useRouter();
  const supabase = createClient();
  const isConfigured = isSupabaseConfigured();
  const { login, isLoggedIn } = useFinance();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);

  const [emailError, setEmailError] = useState('');
  const [passwordError, setPasswordError] = useState('');
  const [authError, setAuthError] = useState('');
  const [isLoading, setIsLoading] = useState(false);

  // Redirect if already logged in
  useEffect(() => {
    if (isLoggedIn) {
      router.push('/');
    }
  }, [isLoggedIn, router]);

  // Google Identity Services setup
  useEffect(() => {
    if (typeof window === 'undefined') return;

    const handleCredentialResponse = async (response: any) => {
      try {
        if (!response?.credential) {
          throw new Error('Google sign-in did not return a credential.');
        }
        if (isConfigured) {
          const { data, error } = await supabase.auth.signInWithIdToken({
            provider: 'google',
            token: response.credential,
          });
          if (error || !data?.user) {
            throw error || new Error('Google sign-in could not be verified with the server.');
          }
          const verifiedEmail = data.user.email || '';
          const verifiedName =
            data.user.user_metadata?.full_name ||
            data.user.user_metadata?.name ||
            verifiedEmail.split('@')[0] ||
            'Spendwise User';
          login(verifiedEmail, verifiedName);
          router.push('/');
          return;
        }

        // Offline / unconfigured local demo mode only
        const base64Url = response.credential.split('.')[1];
        const base64 = base64Url.replace(/-/g, '+').replace(/_/g, '/');
        const jsonPayload = decodeURIComponent(
          atob(base64)
            .split('')
            .map((c) => '%' + ('00' + c.charCodeAt(0).toString(16)).slice(-2))
            .join('')
        );
        const decoded = JSON.parse(jsonPayload);
        const googleEmail = decoded.email || 'user@spendwise.app';
        const googleName = decoded.name || decoded.given_name || 'Spendwise User';
        login(googleEmail, googleName);
        router.push('/');
      } catch (err: any) {
        console.warn('Error verifying Google Credential', err?.message || err);
        setAuthError(err?.message || 'Google sign-in verification failed. Please try again.');
        setIsLoading(false);
      }
    };

    const script = document.createElement('script');
    script.src = 'https://accounts.google.com/gsi/client';
    script.async = true;
    script.defer = true;
    script.onload = () => {
      try {
        if ((window as any).google?.accounts?.id) {
          (window as any).google.accounts.id.initialize({
            client_id: GOOGLE_CLIENT_ID,
            callback: handleCredentialResponse,
            auto_select: false,
            cancel_on_tap_outside: true,
          });
        }
      } catch (err) {
        console.warn('Google Identity initialize error', err);
      }
    };
    document.head.appendChild(script);

    return () => {
      try {
        document.head.removeChild(script);
      } catch (_) {}
    };
  }, [login, router]);

  const validateForm = (): boolean => {
    let valid = true;
    setEmailError('');
    setPasswordError('');
    setAuthError('');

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

    return valid;
  };

  const handleSignIn = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!validateForm()) return;

    const cleanEmail = email.trim();
    setIsLoading(true);
    setAuthError('');

    try {
      if (isConfigured) {
        const { data, error } = await supabase.auth.signInWithPassword({
          email: cleanEmail,
          password: password,
        });

        if (error) {
          if (error.message.toLowerCase().includes('email not confirmed')) {
            throw new Error('Please check your inbox and confirm your email before signing in.');
          } else if (error.message.toLowerCase().includes('invalid login credentials')) {
            throw new Error('Incorrect email or password.');
          } else {
            throw new Error(error.message);
          }
        }

        const displayName = data.user?.user_metadata?.full_name || cleanEmail.split('@')[0];
        login(cleanEmail, displayName);
        router.push('/');
        return;
      }

      // Offline / Local Demo fallback
      const cleanName = cleanEmail.split('@')[0].replace('.', ' ');
      const formattedName = cleanName.charAt(0).toUpperCase() + cleanName.slice(1);
      login(cleanEmail, formattedName || 'Spendwise User');
      router.push('/');
    } catch (err: any) {
      setAuthError(err.message || 'Incorrect email or password');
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

      if (typeof window !== 'undefined' && (window as any).google?.accounts?.id) {
        (window as any).google.accounts.id.prompt((notification: any) => {
          if (notification.isNotDisplayed() || notification.isSkippedMoment()) {
            setAuthError('Google sign-in prompt was dismissed or unavailable.');
            setIsLoading(false);
          }
        });
        return;
      }

      login('demo@spendwise.app', 'Demo User');
      router.push('/');
    } catch (err: any) {
      setAuthError(err.message || 'Google sign-in error.');
      setIsLoading(false);
    }
  };

  return (
    <Login3DScene>
      {/* Top: Title & Subtitle */}
      <div className="flex flex-col items-center text-center">
        <h1 className="text-2xl font-bold tracking-tight text-foreground">
          Login
        </h1>
        <p className="text-sm text-muted-foreground mt-1.5 leading-relaxed max-w-xs">
          Welcome back. Track your income, expenses and trips.
        </p>
      </div>

      {/* Credential Error Banner */}
      {authError && (
        <div className="mt-6 p-3 rounded-[10px] bg-expense/15 border border-expense/40 flex items-center gap-2.5 text-expense text-xs font-medium">
          <AlertCircle className="w-4 h-4 shrink-0" />
          <span>{authError}</span>
        </div>
      )}

      {/* Login Form */}
      <form onSubmit={handleSignIn} className="mt-6 space-y-4" noValidate>
        {/* Email Field */}
        <div>
          <label
            htmlFor="email"
            className="block text-xs font-semibold uppercase tracking-wider text-foreground mb-1.5"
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
            className={`w-full h-[52px] px-3.5 rounded-[10px] bg-[var(--input-fill)] border text-sm text-foreground placeholder:text-muted-foreground/75 transition-all duration-150 outline-none ${
              emailError
                ? 'border-expense ring-2 ring-expense/35'
                : 'border-input focus:border-accent focus:ring-2 focus:ring-accent/40'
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
            className="block text-xs font-semibold uppercase tracking-wider text-foreground mb-1.5"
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
              if (authError) setAuthError('');
            }}
            placeholder="Enter password"
            autoComplete="current-password"
            className={`w-full h-[52px] px-3.5 rounded-[10px] bg-[var(--input-fill)] border text-sm text-foreground placeholder:text-muted-foreground/75 transition-all duration-150 outline-none ${
              passwordError
                ? 'border-expense ring-2 ring-expense/35'
                : 'border-input focus:border-accent focus:ring-2 focus:ring-accent/40'
            }`}
          />
          {passwordError && (
            <p className="text-xs text-expense mt-1 font-medium pl-0.5">{passwordError}</p>
          )}
        </div>

        {/* Show Password Checkbox */}
        <div className="flex items-center gap-2 pt-0.5 min-h-[44px]">
          <input
            id="show-password"
            type="checkbox"
            checked={showPassword}
            onChange={(e) => setShowPassword(e.target.checked)}
            className="w-4 h-4 rounded border-input bg-[var(--input-fill)] text-primary focus:ring-2 focus:ring-accent focus:ring-offset-0 cursor-pointer accent-primary"
          />
          <label
            htmlFor="show-password"
            className="text-xs font-medium text-muted-foreground cursor-pointer select-none"
          >
            Show Password
          </label>
        </div>

        {/* Primary Action Button */}
        <button
          type="submit"
          disabled={isLoading}
          className="w-full h-[52px] mt-1 rounded-[10px] bg-primary hover:brightness-105 text-primary-foreground font-extrabold text-sm uppercase tracking-wider transition-all duration-100 shadow-lg active:translate-y-[2px] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent flex items-center justify-center gap-2 disabled:opacity-60 disabled:cursor-not-allowed cursor-pointer"
        >
          {isLoading ? (
            <>
              <Loader2 className="w-4 h-4 animate-spin text-primary-foreground" />
              <span>SIGNING IN...</span>
            </>
          ) : (
            <span>SIGN IN</span>
          )}
        </button>
      </form>

      {/* OR Divider */}
      <div className="relative my-6 flex items-center justify-center">
        <div className="w-full border-t border-border" />
        <span className="px-3 text-[11px] font-bold text-muted-foreground uppercase tracking-widest shrink-0">
          OR
        </span>
        <div className="w-full border-t border-border" />
      </div>

      {/* Continue with Google Button */}
      <button
        type="button"
        onClick={handleGoogleSignIn}
        disabled={isLoading}
        className="w-full h-[52px] rounded-[10px] bg-surface hover:bg-secondary/60 border-[1.5px] border-border text-sm font-semibold text-foreground flex items-center justify-center gap-3 transition-all duration-100 active:translate-y-[2px] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent cursor-pointer disabled:opacity-60"
      >
        <svg className="w-5 h-5 shrink-0" viewBox="0 0 24 24">
          <path fill={GOOGLE_G_PATHS.blue.color} d={GOOGLE_G_PATHS.blue.d} />
          <path fill={GOOGLE_G_PATHS.green.color} d={GOOGLE_G_PATHS.green.d} />
          <path fill={GOOGLE_G_PATHS.yellow.color} d={GOOGLE_G_PATHS.yellow.d} />
          <path fill={GOOGLE_G_PATHS.red.color} d={GOOGLE_G_PATHS.red.d} />
        </svg>
        <span>Continue with Google</span>
      </button>

      {/* Footer Navigation Links */}
      <div className="mt-6 text-center space-y-2">
        <div>
          <Link
            href="/forgot-password"
            className="inline-block py-1 text-xs font-semibold text-accent hover:text-primary transition-colors underline underline-offset-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent rounded"
          >
            Forgot Password?
          </Link>
        </div>
        <div>
          <span className="text-xs text-muted-foreground">
            Don&apos;t have an account?{' '}
          </span>
          <Link
            href="/signup"
            className="inline-block py-1 text-xs font-bold text-accent hover:text-primary transition-colors underline underline-offset-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent rounded"
          >
            Sign up
          </Link>
        </div>
      </div>
    </Login3DScene>
  );
}

export default function LoginPage() {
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
      <LoginForm />
    </React.Suspense>
  );
}
