import type { Config } from 'tailwindcss';

export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      fontFamily: {
        sans: ['Be Vietnam Pro', 'Segoe UI', 'system-ui', 'sans-serif'],
      },
      colors: {
        brand: {
          DEFAULT: '#d9480f',
          dark: '#b23a08',
          soft: '#fff4ed',
        },
        price: '#d1242f',
        ink: '#1c1917',
        muted: '#78716c',
        line: '#e7e5e4',
        canvas: '#f4f4f2',
      },
      borderRadius: {
        card: '8px',
      },
      boxShadow: {
        card: '0 1px 2px rgba(28, 25, 23, 0.04)',
        lift: '0 6px 18px -6px rgba(28, 25, 23, 0.12)',
      },
    },
  },
  plugins: [],
} satisfies Config;
