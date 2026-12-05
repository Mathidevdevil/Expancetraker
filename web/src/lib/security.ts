/**
 * Sanitizes OAuth redirect targets so open-redirect payloads like //evil.com,
 * /\evil.com, or external https:// URLs fall back cleanly to '/'.
 */
export function sanitizeRedirectPath(rawNext: string | null | undefined): string {
  if (!rawNext || typeof rawNext !== 'string') return '/';
  const trimmed = rawNext.trim();
  if (/^\/(?!\/|\\)/.test(trimmed)) {
    return trimmed;
  }
  return '/';
}

/**
 * Neutralizes spreadsheet formula injection (CWE-1236) in exported cells.
 * Preserves lone "-" placeholder while prefixing dangerous formula triggers
 * (=, +, -, @, tab, CR) with a single quote.
 */
export function sanitizeCsvCell(value: string | null | undefined): string {
  const str = String(value ?? '');
  if (!str || str === '-') return str;
  if (/^(?:[\t\r=+@]|-(?!$)|\s+[=+@])/.test(str)) {
    return `'${str}`;
  }
  return str;
}
