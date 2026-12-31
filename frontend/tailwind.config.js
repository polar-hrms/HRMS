import defaultTheme from 'tailwindcss/defaultTheme'

// Compact enterprise density (docs/DESIGN_SYSTEM.md, Section 3.6).
// The spacing scale is 0.72x the Tailwind default (4px -> 2.88px per unit),
// i.e. 0.9x of the earlier 0.8x compact pass, and the font-size scale is
// explicitly compacted to the same 0.9x step. Existing utilities such as
// `p-4`, `gap-3`, `text-sm` and `text-2xl` all render at the compact size
// without page-level overrides or a CSS zoom/scale hack.
const compactSpacing = Object.fromEntries(
  Object.entries(defaultTheme.spacing).map(([key, value]) => {
    if (key === 'px') {
      return [key, '1px']
    }
    const match = /^(-?[\d.]+)rem$/.exec(value)
    if (!match) {
      return [key, value]
    }
    const scaled = Number(match[1]) * 0.72
    return [key, `${Number(scaled.toFixed(4))}rem`]
  }),
)

/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    spacing: compactSpacing,
    fontSize: {
      xs: ['0.625rem', { lineHeight: '0.875rem' }], // 10px / 14px
      sm: ['0.6875rem', { lineHeight: '0.9375rem' }], // 11px / 15px
      base: ['0.75rem', { lineHeight: '1.0625rem' }], // 12px / 17px
      lg: ['0.8125rem', { lineHeight: '1.125rem' }], // 13px / 18px
      xl: ['0.875rem', { lineHeight: '1.1875rem' }], // 14px / 19px
      '2xl': ['1.0625rem', { lineHeight: '1.3125rem' }], // 17px / 21px
      '3xl': ['1.25rem', { lineHeight: '1.5rem' }], // 20px / 24px
      '4xl': ['1.5625rem', { lineHeight: '1.75rem' }], // 25px / 28px
      '5xl': ['2rem', { lineHeight: '2.25rem' }],
      '6xl': ['2.5rem', { lineHeight: '1' }],
      '7xl': ['3rem', { lineHeight: '1' }],
      '8xl': ['3.5rem', { lineHeight: '1' }],
      '9xl': ['4.5rem', { lineHeight: '1' }],
    },
    extend: {
      colors: {
        brand: {
          navy: '#013D94',
          orange: '#FD6E09',
          'orange-strong': '#C2410C',
          sidebar: '#061A40',
        },
        surface: {
          bg: '#F8FAFC',
          white: '#FFFFFF',
          muted: '#F1F5F9',
          hover: '#F8FAFC',
        },
        text: {
          primary: '#0F172A',
          secondary: '#475569',
          muted: '#64748B',
        },
        border: {
          default: '#E2E8F0',
          subtle: '#F1F5F9',
        },
      },
      fontFamily: {
        sans: ['"Plus Jakarta Sans"', '-apple-system', 'BlinkMacSystemFont', '"Segoe UI"', 'sans-serif'],
      },
      backgroundImage: {
        'brand-gradient': 'linear-gradient(90deg, #013D94 0%, #C2410C 100%)',
      },
    },
  },
  plugins: [],
}
