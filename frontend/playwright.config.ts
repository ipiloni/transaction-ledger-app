import { defineConfig, devices } from '@playwright/test'

/**
 * End-to-end tests against the real stack (nginx + backend + PostgreSQL), started with docker compose.
 * They register and sign in several times per run, so start the stack with a higher login budget:
 *   RATE_LIMIT_AUTH_PER_MINUTE=1000 docker compose up -d --build
 * PW_CHANNEL=chrome uses an installed Chrome instead of Playwright's downloaded browser.
 */
const channel = process.env.PW_CHANNEL

export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  retries: 0, // a flaky test must fail loudly, not be retried into passing
  workers: 1,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:3000',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'], viewport: { width: 1440, height: 900 }, channel } },
    { name: 'phone', use: { ...devices['Pixel 7'], channel } },
  ],
})
