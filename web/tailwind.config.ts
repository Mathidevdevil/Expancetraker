import type { Config } from "tailwindcss";

const config: Config = {
  darkMode: ["class"],
  content: [
    "./src/pages/**/*.{js,ts,jsx,tsx,mdx}",
    "./src/components/**/*.{js,ts,jsx,tsx,mdx}",
    "./src/app/**/*.{js,ts,jsx,tsx,mdx}",
  ],
  theme: {
    extend: {
      fontFamily: {
        sans: [
          "var(--font-plus-jakarta-sans)",
          "var(--font-sf-pro)",
          "-apple-system",
          "BlinkMacSystemFont",
          "system-ui",
          "sans-serif",
        ],
      },
      colors: {
        background: "rgb(var(--c-bg) / <alpha-value>)",
        foreground: "rgb(var(--c-text-primary) / <alpha-value>)",
        card: {
          DEFAULT: "rgb(var(--c-surface-solid) / <alpha-value>)",
          foreground: "rgb(var(--c-text-primary) / <alpha-value>)",
        },
        popover: {
          DEFAULT: "rgb(var(--c-surface-solid) / <alpha-value>)",
          foreground: "rgb(var(--c-text-primary) / <alpha-value>)",
        },
        primary: {
          DEFAULT: "rgb(var(--c-primary) / <alpha-value>)",
          foreground: "rgb(var(--c-on-primary) / <alpha-value>)",
        },
        secondary: {
          DEFAULT: "rgb(var(--c-surface-elevated) / <alpha-value>)",
          foreground: "rgb(var(--c-text-primary) / <alpha-value>)",
        },
        muted: {
          DEFAULT: "rgb(var(--c-surface-elevated) / <alpha-value>)",
          foreground: "rgb(var(--c-text-muted) / <alpha-value>)",
        },
        accent: {
          DEFAULT: "rgb(var(--c-accent) / <alpha-value>)",
          foreground: "rgb(var(--c-on-primary) / <alpha-value>)",
        },
        destructive: {
          DEFAULT: "rgb(var(--c-expense) / <alpha-value>)",
          foreground: "rgb(var(--c-on-primary) / <alpha-value>)",
        },
        income: {
          DEFAULT: "rgb(var(--c-income) / <alpha-value>)",
        },
        expense: {
          DEFAULT: "rgb(var(--c-expense) / <alpha-value>)",
        },
        warning: {
          DEFAULT: "rgb(var(--c-warning) / <alpha-value>)",
        },
        travel: {
          DEFAULT: "rgb(var(--c-accent) / <alpha-value>)",
        },
        surface: {
          DEFAULT: "var(--surface-bg)",
          elevated: "rgb(var(--c-surface-elevated) / <alpha-value>)",
          input: "var(--input-fill)",
          border: "var(--surface-border)",
        },
        chart: {
          1: "rgb(var(--c-chart-1) / <alpha-value>)",
          2: "rgb(var(--c-chart-2) / <alpha-value>)",
          3: "rgb(var(--c-chart-3) / <alpha-value>)",
          4: "rgb(var(--c-chart-4) / <alpha-value>)",
          5: "rgb(var(--c-chart-5) / <alpha-value>)",
          6: "rgb(var(--c-chart-6) / <alpha-value>)",
        },
        border: "var(--surface-border)",
        input: "rgb(var(--c-input-border) / 0.55)",
        ring: "rgb(var(--c-accent) / <alpha-value>)",
      },
      borderRadius: {
        "3xl": "1.5rem",
        "2xl": "1.25rem",
        xl: "0.875rem",
        lg: "var(--radius)",
        md: "calc(var(--radius) - 4px)",
        sm: "calc(var(--radius) - 8px)",
      },
    },
  },
  plugins: [],
};
export default config;
