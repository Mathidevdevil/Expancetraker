export type AppThemeId =
  | 'royal_plum'
  | 'champagne_gold'
  | 'royal_sapphire'
  | 'amethyst'
  | 'lavender_rose'
  | 'midnight_emerald';

export type AppThemeMode = 'system' | 'light' | 'dark';
export type ResolvedThemeMode = 'light' | 'dark';

export interface ThemePaletteTokens {
  background: string;
  backgroundEnd: string;
  backgroundGlow: string;
  glowOpacity: number;
  primary: string;
  onPrimary: string;
  accent: string;
  textPrimary: string;
  textMuted: string;
  inputBorder: string;
  income: string;
  expense: string;
  warning: string;
  chartColors: [string, string, string, string, string, string];
  solidSurface: string;
  solidSurfaceElevated: string;
}

export interface SpendwiseThemeDefinition {
  id: AppThemeId;
  name: string;
  logoTileStart: string;
  logoTileEnd: string;
  logoInk: string;
  dark: ThemePaletteTokens;
  light: ThemePaletteTokens;
}

export const DEFAULT_THEME_ID: AppThemeId = 'royal_plum';
export const DEFAULT_THEME_MODE: AppThemeMode = 'dark';

export const THEME_COOKIE_ID = 'spendwise_ui_theme';
export const MODE_COOKIE_ID = 'spendwise_ui_mode';
export const THEME_STORAGE_KEY = 'spendwise_ui_theme';
export const MODE_STORAGE_KEY = 'spendwise_ui_mode';

const SHARED_DARK_SEMANTICS = {
  income: '#7FD1A8',
  expense: '#F1887A',
  warning: '#F2A65A',
} as const;

const SHARED_LIGHT_SEMANTICS = {
  income: '#1E8A5E',
  expense: '#B8372C',
  warning: '#B7650F',
} as const;

export const SPENDWISE_THEMES: SpendwiseThemeDefinition[] = [
  {
    id: 'royal_plum',
    name: 'Royal Plum',
    logoTileStart: '#5A1A2E',
    logoTileEnd: '#2A0F1A',
    logoInk: '#D4AF6A',
    dark: {
      background: '#1A0810',
      backgroundEnd: '#2A0F1A',
      backgroundGlow: '#7A2A3F',
      glowOpacity: 0.34,
      primary: '#D4AF6A',
      onPrimary: '#2A0F1A',
      accent: '#E8CC94',
      textPrimary: '#FBF5EA',
      textMuted: '#C4B8A4',
      inputBorder: '#8F8272',
      ...SHARED_DARK_SEMANTICS,
      chartColors: ['#9C4259', '#D4AF6A', '#B9AD9A', '#D98BA0', '#8FB39A', '#8A6A52'],
      solidSurface: '#2B1921',
      solidSurfaceElevated: '#3E1426',
    },
    light: {
      background: '#F3E6D3',
      backgroundEnd: '#FBF5EA',
      backgroundGlow: '#D4AF6A',
      glowOpacity: 0.30,
      primary: '#5A1A2E',
      onPrimary: '#FBF5EA',
      accent: '#7A5A14',
      textPrimary: '#2A0F1A',
      textMuted: '#6B5F52',
      inputBorder: '#B9AD9A',
      ...SHARED_LIGHT_SEMANTICS,
      chartColors: ['#9C4259', '#B08433', '#9B8A6E', '#CF6C87', '#669775', '#8A6A52'],
      solidSurface: '#FAF5EE',
      solidSurfaceElevated: '#E9D8BF',
    },
  },
  {
    id: 'champagne_gold',
    name: 'Champagne Gold',
    logoTileStart: '#5C3311',
    logoTileEnd: '#2E1A05',
    logoInk: '#F2D7A4',
    dark: {
      background: '#2E1A05',
      backgroundEnd: '#2E1A05',
      backgroundGlow: '#A66B2E',
      glowOpacity: 0.34,
      primary: '#D1A450',
      onPrimary: '#2E1A05',
      accent: '#F2D7A4',
      textPrimary: '#FFF5E1',
      textMuted: '#C0B39F',
      inputBorder: '#8E795E',
      ...SHARED_DARK_SEMANTICS,
      chartColors: ['#D1A450', '#F2D7A4', '#A66B2E', '#38BDF8', '#C98A9A', '#5EBE97'],
      solidSurface: '#3D2B17',
      solidSurfaceElevated: '#5C3311',
    },
    light: {
      background: '#FFF5E1',
      backgroundEnd: '#FFFDF7',
      backgroundGlow: '#D1A450',
      glowOpacity: 0.30,
      primary: '#5C3311',
      onPrimary: '#FFF5E1',
      accent: '#99622A',
      textPrimary: '#2E1A05',
      textMuted: '#695743',
      inputBorder: '#C7B293',
      ...SHARED_LIGHT_SEMANTICS,
      chartColors: ['#B68730', '#BC841B', '#A66B2E', '#0897D7', '#C27A8C', '#409F78'],
      solidSurface: '#FFFBF3',
      solidSurfaceElevated: '#F5E5C6',
    },
  },
  {
    id: 'royal_sapphire',
    name: 'Royal Sapphire',
    logoTileStart: '#0D2C8E',
    logoTileEnd: '#091747',
    logoInk: '#7DB2FF',
    dark: {
      background: '#091747',
      backgroundEnd: '#091747',
      backgroundGlow: '#1746A2',
      glowOpacity: 0.38,
      primary: '#3B82F6',
      onPrimary: '#091747',
      accent: '#7DB2FF',
      textPrimary: '#E6F0FF',
      textMuted: '#A4AFC8',
      inputBorder: '#586B92',
      ...SHARED_DARK_SEMANTICS,
      chartColors: ['#3B82F6', '#7DB2FF', '#D1A450', '#F472B6', '#5EBE97', '#A56DE2'],
      solidSurface: '#1A2754',
      solidSurfaceElevated: '#0D2C8E',
    },
    light: {
      background: '#E6F0FF',
      backgroundEnd: '#F5F9FF',
      backgroundGlow: '#7DB2FF',
      glowOpacity: 0.30,
      primary: '#0D2C8E',
      onPrimary: '#E6F0FF',
      accent: '#1746A2',
      textPrimary: '#091747',
      textMuted: '#47547B',
      inputBorder: '#A3B6DA',
      ...SHARED_LIGHT_SEMANTICS,
      chartColors: ['#3B82F6', '#3D8CFF', '#B4862F', '#F14FA4', '#3F9D77', '#A56DE2'],
      solidSurface: '#F5F9FF',
      solidSurfaceElevated: '#D3E3FC',
    },
  },
  {
    id: 'amethyst',
    name: 'Amethyst',
    logoTileStart: '#4B1E7A',
    logoTileEnd: '#24103D',
    logoInk: '#D6B6F5',
    dark: {
      background: '#24103D',
      backgroundEnd: '#24103D',
      backgroundGlow: '#7038A5',
      glowOpacity: 0.36,
      primary: '#A56DE2',
      onPrimary: '#24103D',
      accent: '#D6B6F5',
      textPrimary: '#F3E8FF',
      textMuted: '#B5A7C5',
      inputBorder: '#796295',
      ...SHARED_DARK_SEMANTICS,
      chartColors: ['#A56DE2', '#D6B6F5', '#F0A6CA', '#38BDF8', '#D1A450', '#5EBE97'],
      solidSurface: '#33214B',
      solidSurfaceElevated: '#4B1E7A',
    },
    light: {
      background: '#F3E8FF',
      backgroundEnd: '#FAF5FF',
      backgroundGlow: '#D6B6F5',
      glowOpacity: 0.40,
      primary: '#4B1E7A',
      onPrimary: '#F3E8FF',
      accent: '#7038A5',
      textPrimary: '#24103D',
      textMuted: '#5E4C73',
      inputBorder: '#C0A9D8',
      ...SHARED_LIGHT_SEMANTICS,
      chartColors: ['#A56DE2', '#AE6EEB', '#E35C9E', '#0795D4', '#B2842F', '#3F9D77'],
      solidSurface: '#FAF6FF',
      solidSurfaceElevated: '#E4D0FA',
    },
  },
  {
    id: 'lavender_rose',
    name: 'Lavender Rose',
    logoTileStart: '#9C89B8',
    logoTileEnd: '#5E4B7E',
    logoInk: '#FFFFFF',
    dark: {
      background: '#1B1530',
      backgroundEnd: '#1B1530',
      backgroundGlow: '#9C89B8',
      glowOpacity: 0.32,
      primary: '#F0A6CA',
      onPrimary: '#1B1530',
      accent: '#E7BCDE',
      textPrimary: '#F2F4EE',
      textMuted: '#B1B1B5',
      inputBorder: '#6F6388',
      ...SHARED_DARK_SEMANTICS,
      chartColors: ['#F0A6CA', '#9C89B8', '#B8BEDD', '#E7BCDE', '#5EBE97', '#D1A450'],
      solidSurface: '#2B253E',
      solidSurfaceElevated: '#42355F',
    },
    light: {
      background: '#F2F4EE',
      backgroundEnd: '#FBFBF9',
      backgroundGlow: '#F0A6CA',
      glowOpacity: 0.35,
      primary: '#5E4B7E',
      onPrimary: '#FFFFFF',
      accent: '#6B4E8C',
      textPrimary: '#2A2140',
      textMuted: '#5A5070',
      inputBorder: '#B8BEDD',
      ...SHARED_LIGHT_SEMANTICS,
      chartColors: ['#E460A0', '#9986B6', '#818BC3', '#CB6FB8', '#409F78', '#B4862F'],
      solidSurface: '#FAFBF8',
      solidSurfaceElevated: '#EAE2ED',
    },
  },
  {
    id: 'midnight_emerald',
    name: 'Midnight Emerald',
    logoTileStart: '#174D38',
    logoTileEnd: '#071D16',
    logoInk: '#9FE3C4',
    dark: {
      background: '#071D16',
      backgroundEnd: '#071D16',
      backgroundGlow: '#2E7D5B',
      glowOpacity: 0.35,
      primary: '#5EBE97',
      onPrimary: '#071D16',
      accent: '#9FE3C4',
      textPrimary: '#D6F7E8',
      textMuted: '#98B6A9',
      inputBorder: '#476B5C',
      ...SHARED_DARK_SEMANTICS,
      chartColors: ['#5EBE97', '#9FE3C4', '#D1A450', '#F472B6', '#38BDF8', '#A56DE2'],
      solidSurface: '#182D26',
      solidSurfaceElevated: '#0E3B2E',
    },
    light: {
      background: '#D6F7E8',
      backgroundEnd: '#EFFDF7',
      backgroundGlow: '#5EBE97',
      glowOpacity: 0.35,
      primary: '#0E3B2E',
      onPrimary: '#D6F7E8',
      accent: '#174D38',
      textPrimary: '#071D16',
      textMuted: '#415A51',
      inputBorder: '#8BBFA8',
      ...SHARED_LIGHT_SEMANTICS,
      chartColors: ['#3F9D77', '#2FA16D', '#B4862F', '#F14FA4', '#0897D7', '#A56DE2'],
      solidSurface: '#EFFCF6',
      solidSurfaceElevated: '#BEEAD6',
    },
  },
];

export function normalizeThemeId(raw: string | null | undefined): AppThemeId {
  const found = SPENDWISE_THEMES.find((t) => t.id === raw);
  return found ? found.id : DEFAULT_THEME_ID;
}

export function normalizeThemeMode(raw: string | null | undefined): AppThemeMode {
  if (raw === 'light' || raw === 'dark' || raw === 'system') return raw;
  return DEFAULT_THEME_MODE;
}

export function getThemeDefinition(themeId: AppThemeId): SpendwiseThemeDefinition {
  return SPENDWISE_THEMES.find((t) => t.id === themeId) || SPENDWISE_THEMES[0];
}

export function getThemeMetaColor(themeId: AppThemeId, resolvedMode: ResolvedThemeMode): string {
  const def = getThemeDefinition(themeId);
  return resolvedMode === 'dark' ? def.dark.background : def.light.background;
}

export function hexToRgbTriplet(hex: string): string {
  const clean = hex.replace('#', '');
  const num = parseInt(clean, 16);
  const r = (num >> 16) & 255;
  const g = (num >> 8) & 255;
  const b = num & 255;
  return `${r} ${g} ${b}`;
}

export const CATEGORY_SWATCH_COLORS = [
  '#6366F1',
  '#10B981',
  '#F43F5E',
  '#F59E0B',
  '#06B6D4',
  '#8B5CF6',
  '#EC4899',
  '#3B82F6',
] as const;

export const DEFAULT_CATEGORY_COLOR = CATEGORY_SWATCH_COLORS[0];

export const GOOGLE_G_PATHS = {
  blue: { color: '#4285F4', d: 'M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z' },
  green: { color: '#34A853', d: 'M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z' },
  yellow: { color: '#FBBC05', d: 'M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z' },
  red: { color: '#EA4335', d: 'M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z' },
} as const;

