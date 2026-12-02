'use client';

import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import {
  AppThemeId,
  AppThemeMode,
  DEFAULT_THEME_ID,
  DEFAULT_THEME_MODE,
  MODE_COOKIE_ID,
  MODE_STORAGE_KEY,
  ResolvedThemeMode,
  THEME_COOKIE_ID,
  THEME_STORAGE_KEY,
  getThemeDefinition,
  getThemeMetaColor,
  normalizeThemeId,
  normalizeThemeMode,
} from '@/lib/themes';

interface SpendwiseThemeContextValue {
  themeId: AppThemeId;
  mode: AppThemeMode;
  resolvedMode: ResolvedThemeMode;
  theme: AppThemeMode;
  chartColors: [string, string, string, string, string, string];
  setThemeId: (id: AppThemeId) => void;
  setThemeMode: (mode: AppThemeMode) => void;
  setTheme: (mode: string) => void;
}

const SpendwiseThemeContext = createContext<SpendwiseThemeContextValue | undefined>(undefined);

function writeCookie(name: string, value: string) {
  try {
    document.cookie = `${name}=${encodeURIComponent(value)}; path=/; max-age=31536000; SameSite=Lax`;
  } catch (_) {}
}

function readSystemDark(): boolean {
  if (typeof window === 'undefined' || !window.matchMedia) return true;
  return window.matchMedia('(prefers-color-scheme: dark)').matches;
}

function applyHtmlThemeAttributes(themeId: AppThemeId, resolvedMode: ResolvedThemeMode) {
  if (typeof document === 'undefined') return;
  const root = document.documentElement;
  root.setAttribute('data-theme', themeId);
  root.setAttribute('data-mode', resolvedMode);
  if (resolvedMode === 'dark') {
    root.classList.add('dark');
  } else {
    root.classList.remove('dark');
  }

  const metaColor = getThemeMetaColor(themeId, resolvedMode);
  let meta = document.querySelector('meta[name="theme-color"]');
  if (!meta) {
    meta = document.createElement('meta');
    meta.setAttribute('name', 'theme-color');
    document.head.appendChild(meta);
  }
  meta.setAttribute('content', metaColor);
}

export function ThemeProvider({
  children,
  initialThemeId = DEFAULT_THEME_ID,
  initialMode = DEFAULT_THEME_MODE,
}: {
  children: React.ReactNode;
  initialThemeId?: AppThemeId;
  initialMode?: AppThemeMode;
}) {
  const [themeId, setThemeIdState] = useState<AppThemeId>(initialThemeId);
  const [mode, setModeState] = useState<AppThemeMode>(initialMode);
  const [systemDark, setSystemDark] = useState<boolean>(true);

  useEffect(() => {
    setSystemDark(readSystemDark());
    try {
      const savedTheme = localStorage.getItem(THEME_STORAGE_KEY);
      const savedMode = localStorage.getItem(MODE_STORAGE_KEY);
      if (savedTheme) {
        const norm = normalizeThemeId(savedTheme);
        setThemeIdState(norm);
        writeCookie(THEME_COOKIE_ID, norm);
      }
      if (savedMode) {
        const normMode = normalizeThemeMode(savedMode);
        setModeState(normMode);
        writeCookie(MODE_COOKIE_ID, normMode);
      }
    } catch (_) {}

    if (typeof window !== 'undefined' && window.matchMedia) {
      const mq = window.matchMedia('(prefers-color-scheme: dark)');
      const onChange = (e: MediaQueryListEvent) => setSystemDark(e.matches);
      mq.addEventListener('change', onChange);
      const onRemoteSync = (ev: Event) => {
        const detail = (ev as CustomEvent<{ ui_theme?: string; ui_mode?: string }>).detail;
        if (detail?.ui_theme) {
          const clean = normalizeThemeId(detail.ui_theme);
          setThemeIdState(clean);
          try {
            localStorage.setItem(THEME_STORAGE_KEY, clean);
          } catch (_) {}
          writeCookie(THEME_COOKIE_ID, clean);
        }
        if (detail?.ui_mode) {
          const cleanMode = normalizeThemeMode(detail.ui_mode);
          setModeState(cleanMode);
          try {
            localStorage.setItem(MODE_STORAGE_KEY, cleanMode);
          } catch (_) {}
          writeCookie(MODE_COOKIE_ID, cleanMode);
        }
      };
      window.addEventListener('spendwise-theme-remote-sync', onRemoteSync);
      return () => {
        mq.removeEventListener('change', onChange);
        window.removeEventListener('spendwise-theme-remote-sync', onRemoteSync);
      };
    }
  }, []);

  const resolvedMode: ResolvedThemeMode = useMemo(() => {
    if (mode === 'light') return 'light';
    if (mode === 'dark') return 'dark';
    return systemDark ? 'dark' : 'light';
  }, [mode, systemDark]);

  useEffect(() => {
    applyHtmlThemeAttributes(themeId, resolvedMode);
  }, [themeId, resolvedMode]);

  const setThemeId = useCallback((nextId: AppThemeId) => {
    const clean = normalizeThemeId(nextId);
    setThemeIdState(clean);
    try {
      localStorage.setItem(THEME_STORAGE_KEY, clean);
    } catch (_) {}
    writeCookie(THEME_COOKIE_ID, clean);
    window.dispatchEvent(new CustomEvent('spendwise-theme-changed', { detail: { ui_theme: clean } }));
  }, []);

  const setThemeMode = useCallback((nextMode: AppThemeMode) => {
    const clean = normalizeThemeMode(nextMode);
    setModeState(clean);
    try {
      localStorage.setItem(MODE_STORAGE_KEY, clean);
    } catch (_) {}
    writeCookie(MODE_COOKIE_ID, clean);
    window.dispatchEvent(new CustomEvent('spendwise-theme-changed', { detail: { ui_mode: clean } }));
  }, []);

  const setThemeCompat = useCallback(
    (rawMode: string) => {
      setThemeMode(normalizeThemeMode(rawMode));
    },
    [setThemeMode]
  );

  const chartColors = useMemo(() => {
    const def = getThemeDefinition(themeId);
    return resolvedMode === 'dark' ? def.dark.chartColors : def.light.chartColors;
  }, [themeId, resolvedMode]);

  const value = useMemo<SpendwiseThemeContextValue>(
    () => ({
      themeId,
      mode,
      resolvedMode,
      theme: mode,
      chartColors,
      setThemeId,
      setThemeMode,
      setTheme: setThemeCompat,
    }),
    [themeId, mode, resolvedMode, chartColors, setThemeId, setThemeMode, setThemeCompat]
  );

  return <SpendwiseThemeContext.Provider value={value}>{children}</SpendwiseThemeContext.Provider>;
}

export function useSpendwiseTheme() {
  const ctx = useContext(SpendwiseThemeContext);
  if (!ctx) {
    throw new Error('useSpendwiseTheme must be used inside ThemeProvider');
  }
  return ctx;
}

export function useTheme() {
  return useSpendwiseTheme();
}
