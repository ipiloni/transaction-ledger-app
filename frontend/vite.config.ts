import { fileURLToPath, URL } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vitest/config'

// In development the API is proxied, so the browser talks to one origin (as it does behind nginx in
// Docker): the session cookie stays first-party and no CORS is involved.
export default defineConfig({
  plugins: [vue(), tailwindcss()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    // changeOrigin must stay false (the string shorthand sets it to true): the backend has to see the
    // browser's own Host, or every request would look cross-origin.
    proxy: { '/api': { target: process.env.API_URL ?? 'http://localhost:8080', changeOrigin: false } },
  },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.ts'],
    restoreMocks: true,
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{ts,vue}'],
      exclude: ['src/api/schema.ts', 'src/main.ts', 'src/**/*.test.ts', 'src/env.d.ts'],
      thresholds: { lines: 85, branches: 80 },
    },
  },
})
