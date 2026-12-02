import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const ts = require('typescript');

const ROOT = path.resolve(import.meta.dirname, '..', '..', '..');
const THEMES_TS_PATH = path.join(ROOT, 'src', 'lib', 'themes.ts');
const GLOBALS_CSS_PATH = path.join(ROOT, 'src', 'app', 'globals.css');

function loadThemesModule() {
  const source = fs.readFileSync(THEMES_TS_PATH, 'utf8');
  const transpiled = ts.transpileModule(source, {
    compilerOptions: {
      module: ts.ModuleKind.CommonJS,
      target: ts.ScriptTarget.ES2022,
      esModuleInterop: true,
    },
  }).outputText;

  const mod = { exports: {} };
  const fn = new vm.Script(`(function(exports, module) { ${transpiled} })`).runInThisContext();
  fn(mod.exports, mod);
  return mod.exports;
}

function hexToRgb(hex) {
  const clean = hex.replace('#', '');
  assert.match(clean, /^[0-9A-Fa-f]{6}$/, `Expected 6-digit hex, got ${hex}`);
  return [
    parseInt(clean.slice(0, 2), 16),
    parseInt(clean.slice(2, 4), 16),
    parseInt(clean.slice(4, 6), 16),
  ];
}

function blendOver(fgRgb, alpha, bgRgb) {
  return [
    Math.round(fgRgb[0] * alpha + bgRgb[0] * (1 - alpha)),
    Math.round(fgRgb[1] * alpha + bgRgb[1] * (1 - alpha)),
    Math.round(fgRgb[2] * alpha + bgRgb[2] * (1 - alpha)),
  ];
}

function luminance([r, g, b]) {
  const toLinear = (v) => {
    const c = v / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * toLinear(r) + 0.7152 * toLinear(g) + 0.0722 * toLinear(b);
}

function contrastRatio(rgbA, rgbB) {
  const l1 = luminance(rgbA);
  const l2 = luminance(rgbB);
  const lighter = Math.max(l1, l2);
  const darker = Math.min(l1, l2);
  return (lighter + 0.05) / (darker + 0.05);
}

function collectTsxFiles(dir) {
  const results = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...collectTsxFiles(full));
    } else if (entry.name.endsWith('.tsx')) {
      results.push(full);
    }
  }
  return results;
}

test('default theme is Royal Plum Dark and 6 themes exist', () => {
  const themesMod = loadThemesModule();
  assert.equal(themesMod.DEFAULT_THEME_ID, 'royal_plum');
  assert.equal(themesMod.DEFAULT_THEME_MODE, 'dark');
  assert.equal(themesMod.SPENDWISE_THEMES.length, 6);
  assert.equal(themesMod.normalizeThemeId('unknown'), 'royal_plum');
  assert.equal(themesMod.normalizeThemeMode('unknown'), 'dark');
  assert.equal(themesMod.normalizeThemeMode('system'), 'system');
  assert.equal(themesMod.normalizeThemeMode('light'), 'light');
});

test('all 12 theme x mode combinations meet WCAG AA contrast requirements', () => {
  const { SPENDWISE_THEMES } = loadThemesModule();
  const reportRows = [];

  for (const theme of SPENDWISE_THEMES) {
    for (const mode of ['dark', 'light']) {
      const tokens = theme[mode];
      const bg = hexToRgb(tokens.background);
      const surface = blendOver([255, 255, 255], mode === 'dark' ? 0.07 : 0.60, bg);
      const textPrimary = hexToRgb(tokens.textPrimary);
      const textMuted = hexToRgb(tokens.textMuted);
      const accent = hexToRgb(tokens.accent);
      const primary = hexToRgb(tokens.primary);
      const onPrimary = hexToRgb(tokens.onPrimary);

      const crTextBg = contrastRatio(textPrimary, bg);
      const crTextSurface = contrastRatio(textPrimary, surface);
      const crMutedBg = contrastRatio(textMuted, bg);
      const crMutedSurface = contrastRatio(textMuted, surface);
      const crAccentBg = contrastRatio(accent, bg);
      const crAccentSurface = contrastRatio(accent, surface);
      const crOnPrimary = contrastRatio(onPrimary, primary);

      assert.ok(crTextBg >= 4.5, `${theme.name} ${mode}: textPrimary on bg ${crTextBg.toFixed(2)} < 4.5`);
      assert.ok(crTextSurface >= 4.5, `${theme.name} ${mode}: textPrimary on surface ${crTextSurface.toFixed(2)} < 4.5`);
      assert.ok(crMutedBg >= 4.5, `${theme.name} ${mode}: textMuted on bg ${crMutedBg.toFixed(2)} < 4.5`);
      assert.ok(crMutedSurface >= 4.5, `${theme.name} ${mode}: textMuted on surface ${crMutedSurface.toFixed(2)} < 4.5`);
      assert.ok(crAccentBg >= 4.5, `${theme.name} ${mode}: accent on bg ${crAccentBg.toFixed(2)} < 4.5`);
      assert.ok(crAccentSurface >= 4.5, `${theme.name} ${mode}: accent on surface ${crAccentSurface.toFixed(2)} < 4.5`);
      assert.ok(crOnPrimary >= 4.5, `${theme.name} ${mode}: onPrimary on primary ${crOnPrimary.toFixed(2)} < 4.5`);

      const chartRatios = tokens.chartColors.map((hex) => contrastRatio(hexToRgb(hex), surface));
      if (mode === 'light') {
        chartRatios.forEach((ratio, idx) => {
          assert.ok(
            ratio >= 3.0,
            `${theme.name} light chartColors[${idx}] contrast ${ratio.toFixed(2)} < 3.0`
          );
        });
      }

      reportRows.push({
        combo: `${theme.id}:${mode}`,
        textPrimaryOnSurface: crTextSurface.toFixed(2),
        textMutedOnSurface: crMutedSurface.toFixed(2),
        accentOnSurface: crAccentSurface.toFixed(2),
        onPrimaryOnPrimary: crOnPrimary.toFixed(2),
        minChartOnSurface: Math.min(...chartRatios).toFixed(2),
      });
    }
  }

  assert.equal(reportRows.length, 12);
});

test('globals.css defines all 12 data-theme and data-mode blocks', () => {
  const { SPENDWISE_THEMES } = loadThemesModule();
  const css = fs.readFileSync(GLOBALS_CSS_PATH, 'utf8');

  for (const theme of SPENDWISE_THEMES) {
    for (const mode of ['dark', 'light']) {
      const selector = `[data-theme="${theme.id}"][data-mode="${mode}"]`;
      assert.ok(css.includes(selector), `Missing CSS selector ${selector} in globals.css`);
    }
  }
});

test('no hardcoded hex or raw rgb/rgba color literals remain in any Web screen or component', () => {
  const scanDirs = [path.join(ROOT, 'src', 'app'), path.join(ROOT, 'src', 'components')];
  const files = scanDirs.flatMap(collectTsxFiles);
  assert.ok(files.length > 0, 'Expected TSX files to scan');

  const forbiddenHex = /#[0-9A-Fa-f]{3,8}\b/g;
  const forbiddenRgb = /rgba?\(\s*\d{1,3}\s*,/g;
  const violations = [];

  for (const file of files) {
    const lines = fs.readFileSync(file, 'utf8').split(/\r?\n/);
    lines.forEach((line, idx) => {
      if (forbiddenHex.test(line) || forbiddenRgb.test(line)) {
        violations.push(`${path.relative(ROOT, file)}:${idx + 1}: ${line.trim()}`);
      }
      forbiddenHex.lastIndex = 0;
      forbiddenRgb.lastIndex = 0;
    });
  }

  assert.deepEqual(
    violations,
    [],
    `Hardcoded color literals found in screens/components:\n${violations.join('\n')}`
  );
});
