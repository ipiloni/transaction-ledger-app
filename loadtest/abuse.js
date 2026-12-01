// Application-layer abuse while legitimate users keep working, with the default rate limits.
// The point is the "legit" scenario: its thresholds must hold while attackers are shed.
import http from 'k6/http';
import { sleep } from 'k6';
import { BASE_URL, JSON_HEADERS, RUN_ID, authHeaders, expectStatus, transactionBody, userToken } from './lib.js';

const ATTACK_RATE = Number(__ENV.ATTACK_RATE || 500);
const DURATION = __ENV.DURATION || '1m';

// A clean rejection for an attacker: per-client limit (429) or global load shedding (503).
const REJECTED = [429, 503];

function attack(exec, rate) {
  return { executor: 'constant-arrival-rate', rate, timeUnit: '1s', duration: DURATION,
    preAllocatedVUs: 100, maxVUs: 600, exec };
}

// ROLE=legit or ROLE=attack runs one side only. run.sh starts them in separate containers so the
// legitimate client has its own IP, as it would in reality.
const ROLE = __ENV.ROLE || 'all';
const LEGIT = ['legit'];

const allScenarios = {
  // One create + one list every 2 s = 60 requests/min, half of the 120/min per-user budget.
  legit: { executor: 'constant-arrival-rate', rate: 1, timeUnit: '2s', duration: DURATION,
    preAllocatedVUs: 5, exec: 'legit' },
  floodWithStolenToken: attack('floodWithStolenToken', ATTACK_RATE),
  bruteForceLogin: attack('bruteForceLogin', 50),
  forgedTokens: attack('forgedTokens', ATTACK_RATE),
  junkPayloads: attack('junkPayloads', 100),
};

const allThresholds = {
  legit: {
    'checks{scenario:legit}': ['rate>0.99'],
    'http_req_duration{scenario:legit}': ['p(95)<500'],
  },
  // Attackers must be rejected, and cheaply.
  floodWithStolenToken: {
    'checks{scenario:floodWithStolenToken}': ['rate>0.99'],
    'http_req_duration{scenario:floodWithStolenToken}': ['p(95)<100'],
  },
  bruteForceLogin: { 'checks{scenario:bruteForceLogin}': ['rate>0.99'] },
  forgedTokens: {
    'checks{scenario:forgedTokens}': ['rate>0.99'],
    'http_req_duration{scenario:forgedTokens}': ['p(95)<100'],
  },
  junkPayloads: { 'checks{scenario:junkPayloads}': ['rate>0.99'] },
};

const selected = Object.keys(allScenarios)
  .filter((name) => ROLE === 'all' || (ROLE === 'legit') === LEGIT.includes(name));

export const options = {
  scenarios: Object.fromEntries(selected.map((name) => [name, allScenarios[name]])),
  thresholds: Object.assign({}, ...selected.map((name) => allThresholds[name])),
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
  return ROLE === 'legit'
    ? { legit: userToken(`legit-${RUN_ID}@example.com`) }
    : { attacker: userToken(`attacker-${RUN_ID}@example.com`) };
}

// A normal customer, from its own IP.
export function legit(data) {
  const created = http.post(`${BASE_URL}/api/v1/transactions`, transactionBody(__ITER), authHeaders(data.legit));
  if (!expectStatus(created, 'legit create', [201])) console.warn(`legit create got ${created.status} ${created.body}`);
  const listed = http.get(`${BASE_URL}/api/v1/transactions?size=20`, authHeaders(data.legit));
  if (!expectStatus(listed, 'legit list', [200])) console.warn(`legit list got ${listed.status} ${listed.body}`);
  sleep(0.1);
}

// A valid but abused token: only its own budget is consumed, then 429.
export function floodWithStolenToken(data) {
  const response = http.get(`${BASE_URL}/api/v1/transactions?size=100`, authHeaders(data.attacker));
  expectStatus(response, 'stolen token flood', REJECTED.concat(200));
}

// Password guessing: the per-IP auth budget runs out and BCrypt is no longer invoked.
export function bruteForceLogin() {
  const response = http.post(`${BASE_URL}/api/v1/auth/login`,
    JSON.stringify({ email: `victim-${RUN_ID}@example.com`, password: `guess-${__ITER}-xxxxxx` }),
    { headers: JSON_HEADERS });
  expectStatus(response, 'brute force', REJECTED.concat(401));
}

// Forged / garbage JWTs from one source: rejected by signature verification (401) or, once the
// source exceeds its per-IP budget, before even verifying them (429).
export function forgedTokens() {
  const forged = 'eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDAifQ.'
    + `forged${__ITER}`;
  const response = http.get(`${BASE_URL}/api/v1/transactions`, authHeaders(forged));
  expectStatus(response, 'forged token', REJECTED.concat(401));
}

// Oversized and malformed bodies: rejected before deserialization or validation.
export function junkPayloads(data) {
  const oversized = http.post(`${BASE_URL}/api/v1/transactions`, 'x'.repeat(64 * 1024), authHeaders(data.attacker));
  expectStatus(oversized, 'oversized body', REJECTED.concat(413));
  const nested = http.post(`${BASE_URL}/api/v1/transactions`, '['.repeat(5000), authHeaders(data.attacker));
  expectStatus(nested, 'deep nesting', REJECTED.concat(400));
}
