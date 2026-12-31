import { fileURLToPath } from 'node:url'
import react from '@vitejs/plugin-react'
import { loadEnv } from 'vite'
import { defineConfig, type Plugin } from 'vitest/config'

// Production CSP for the built app shell. Dev keeps Vite HMR unrestricted.
// Razorpay Checkout needs checkout.js, its api.razorpay.com frame and its
// api/lumberjack connections; the app itself uses Google Fonts.
export const PROD_CSP = [
  "default-src 'self'",
  "script-src 'self' https://checkout.razorpay.com https://api.razorpay.com",
  "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com https://checkout.razorpay.com",
  "font-src 'self' data: https://fonts.gstatic.com https://checkout.razorpay.com",
  "img-src 'self' data: blob: https://*.razorpay.com https://api.razorpay.com https://checkout.razorpay.com",
  "connect-src 'self' https://api.razorpay.com https://lumberjack.razorpay.com https://checkout.razorpay.com",
  "frame-src https://api.razorpay.com https://checkout.razorpay.com",
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'",
].join('; ')

function cspPlugin(): Plugin {
  return {
    name: 'polar-prod-csp',
    apply: 'build',
    transformIndexHtml() {
      return [
        {
          tag: 'meta',
          attrs: { 'http-equiv': 'Content-Security-Policy', content: PROD_CSP },
          injectTo: 'head-prepend',
        },
      ]
    },
  }
}

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const repoRoot = fileURLToPath(new URL('..', import.meta.url))
  const rootEnv = loadEnv(mode, repoRoot, 'FRONTEND_PORT')
  const frontendPort =
    Number(process.env.FRONTEND_PORT || rootEnv.FRONTEND_PORT) || 15173

  return {
    plugins: [react(), cspPlugin()],
    server: {
      port: frontendPort,
      strictPort: true,
    },
    build: {
      rolldownOptions: {
        output: {
          codeSplitting: {
            groups: [
              {
                name: 'vendor-react',
                test: /node_modules[\\/](react|react-dom|scheduler)[\\/]/,
                priority: 30,
              },
              {
                name: 'vendor-router',
                test: /node_modules[\\/](react-router|react-router-dom)[\\/]/,
                priority: 25,
              },
              {
                name: 'vendor-query',
                test: /node_modules[\\/]@tanstack[\\/]/,
                priority: 25,
              },
              {
                name: 'vendor-forms',
                test: /node_modules[\\/](react-hook-form|@hookform|zod)[\\/]/,
                priority: 25,
              },
              {
                name: 'vendor-http',
                test: /node_modules[\\/]axios[\\/]/,
                priority: 25,
              },
              {
                name: 'vendor-icons',
                test: /node_modules[\\/]lucide-react[\\/]/,
                priority: 25,
              },
              {
                name: 'vendor',
                test: /node_modules[\\/]/,
                priority: 10,
              },
            ],
          },
        },
      },
    },
    test: {
      environment: 'jsdom',
      globals: true,
      setupFiles: './src/test/setup.ts',
      exclude: ['**/e2e/**', '**/node_modules/**'],
    },
  }
})
