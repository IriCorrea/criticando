/** @type {import('tailwindcss').Config} */
export default {
  content: ["./index.html", "./src/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: {
        canvas: "var(--color-paper)",
        surface: "var(--color-surface)",
        nav: "var(--color-nav)",
        parchment: "var(--color-parchment)",
        ink: "var(--color-ink)",
        "ink-soft": "var(--color-ink-soft)",
        subtle: "var(--color-subtle)",
        muted: "var(--color-muted)",
        line: "var(--color-line)",
        accent: "var(--color-brand)",
        "accent-hover": "var(--color-brand-hover)",
        "success-bg": "var(--color-success-bg)",
        "success-ink": "var(--color-success-ink)",
        "error-bg": "var(--color-error-bg)",
        "error-ink": "var(--color-error-ink)",
        "warning-bg": "var(--color-warning-bg)",
        "warning-ink": "var(--color-warning-ink)",
      },
      fontFamily: {
        sans: ["Inter", "ui-sans-serif", "system-ui", "sans-serif"],
        brand: ["Fredoka", "ui-sans-serif", "sans-serif"],
        display: ["Manrope", "ui-sans-serif", "sans-serif"],
        mono: ["Roboto Mono", "ui-monospace", "SFMono-Regular", "monospace"],
      },
      boxShadow: {
        card: "0 18px 48px rgb(28 25 23 / 8%)",
        paper: "0 4px 16px rgb(110 93 84 / 7%)",
      },
    },
  },
  plugins: [],
};
