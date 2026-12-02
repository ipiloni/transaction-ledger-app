import http from 'k6/http';
import { check, fail } from 'k6';

export const BASE_URL = __ENV.BASE_URL || 'http://backend:8080';
export const JSON_HEADERS = { 'Content-Type': 'application/json' };
const PASSWORD = 'load-test-password-123';

/** Registers (or reuses) a user and returns its bearer token. Runs in setup(), never under load. */
export function userToken(email) {
  const credentials = JSON.stringify({ email, password: PASSWORD });
  const registration = JSON.stringify({ fullName: 'Load Test', email, password: PASSWORD });
  const registered = http.post(`${BASE_URL}/api/v1/auth/register`, registration, { headers: JSON_HEADERS });
  if (registered.status !== 201 && registered.status !== 409) {
    fail(`register ${email} failed: ${registered.status} ${registered.body}`);
  }
  const login = http.post(`${BASE_URL}/api/v1/auth/login`, credentials, { headers: JSON_HEADERS });
  if (login.status !== 200) {
    fail(`login ${email} failed: ${login.status} ${login.body}`);
  }
  return login.json('accessToken');
}

export function authHeaders(token, extra = {}) {
  return { headers: { ...JSON_HEADERS, Authorization: `Bearer ${token}`, ...extra } };
}

export function transactionBody(i) {
  return JSON.stringify({
    direction: i % 2 === 0 ? 'DEBIT' : 'CREDIT',
    amount: Number(((i % 100000) / 100 + 0.01).toFixed(2)), // a number: strings are rejected by the API
    currency: 'EUR',
    description: `Load test payment ${i}`,
    counterpartyIban: 'DE89370400440532013000',
  });
}

/** Runs a run id into user emails so repeated runs against the same database do not collide. */
export const RUN_ID = __ENV.RUN_ID || `${Date.now()}`;

export function expectStatus(response, name, statuses) {
  return check(response, { [`${name}: status ${statuses.join('/')}`]: (r) => statuses.includes(r.status) });
}
