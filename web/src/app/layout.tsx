import type { Metadata, Viewport } from 'next';
import { cookies } from 'next/headers';
import { Plus_Jakarta_Sans } from 'next/font/google';
import localFont from 'next/font/local';
import './globals.css';
import { ThemeProvider } from '@/components/theme-provider';
import { FinanceProvider } from '@/context/finance-context';
import { AppShell } from '@/components/navigation';
import {
  MODE_COOKIE_ID,
  THEME_COOKIE_ID,
  getThemeMetaColor,
  normalizeThemeId,
  normalizeThemeMode,
} from '@/lib/themes';

const plusJakartaSans = Plus_Jakarta_Sans({
  subsets: ['latin'],
  weight: ['400', '500', '600', '700', '800'],
  variable: '--font-plus-jakarta-sans',
  display: 'swap',
});

const sfPro = localFont({
  src: [
    { path: '../fonts/sf_pro_regular.otf', weight: '400', style: 'normal' },
    { path: '../fonts/sf_pro_medium.otf', weight: '500', style: 'normal' },
    { path: '../fonts/sf_pro_semibold.otf', weight: '600', style: 'normal' },
    { path: '../fonts/sf_pro_bold.otf', weight: '700', style: 'normal' },
    { path: '../fonts/sf_pro_heavy.otf', weight: '800', style: 'normal' },
  ],
  variable: '--font-sf-pro',
  display: 'swap',
});

export const metadata: Metadata = {
  title: 'Spendwise — Personal Finance & Travel Tracker',
  description: 'Manage income, expenses, budgets, and travel plans across web and Android.',
};

export async function generateViewport(): Promise<Viewport> {
  const cookieStore = await cookies();
  const themeId = normalizeThemeId(cookieStore.get(THEME_COOKIE_ID)?.value);
  const mode = normalizeThemeMode(cookieStore.get(MODE_COOKIE_ID)?.value);
  const resolved = mode === 'light' ? 'light' : 'dark';
  return {
    themeColor: getThemeMetaColor(themeId, resolved),
    width: 'device-width',
    initialScale: 1,
    maximumScale: 1,
    userScalable: false,
  };
}

export default async function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  const cookieStore = await cookies();
  const initialThemeId = normalizeThemeId(cookieStore.get(THEME_COOKIE_ID)?.value);
  const initialMode = normalizeThemeMode(cookieStore.get(MODE_COOKIE_ID)?.value);
  const ssrResolvedMode = initialMode === 'light' ? 'light' : 'dark';

  return (
    <html
      lang="en"
      data-theme={initialThemeId}
      data-mode={ssrResolvedMode}
      suppressHydrationWarning
      className={`${plusJakartaSans.variable} ${sfPro.variable} ${ssrResolvedMode === 'dark' ? 'dark' : ''}`}
    >
      <body className={`${plusJakartaSans.className} antialiased font-sans selection:bg-primary/25 selection:text-primary`}>
        <div className="theme-ambient-glow" aria-hidden="true" />
        <ThemeProvider initialThemeId={initialThemeId} initialMode={initialMode}>
          <FinanceProvider>
            <AppShell>{children}</AppShell>
          </FinanceProvider>
        </ThemeProvider>
      </body>
    </html>
  );
}
