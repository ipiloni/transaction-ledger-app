// Overload: push far beyond capacity and check the service degrades gracefully.
// Expected: excess requests are shed quickly (503/429), nothing hangs, no 500s,
// and once the spike is over the service answers normally again without a restart.
import http from 'k6/http';
import { sleep } from 'k6';
import { Rate } from 'k6/metrics';
import { BASE_URL, RUN_ID, authHeaders, expectStatus, transactionBody, userToken } from './lib.js';

const USERS = Number(__ENV.USERS || 50);
const PEAK = Number(__ENV.PEAK || 3000);
// Share of responses that are neither served nor cleanly shed (500s, client timeouts, resets).
const unexpected = new Rate('unexpected_responses');

export const options = {
  scenarios: {
    spike: {
      executor: 'ramping-arrival-rate',
      startRate: 100,
      timeUnit: '1s',
      preAllocatedVUs: 500,
      maxVUs: 3000,
      stages: [
        { target: PEAK, duration: '30s' },
        { target: PEAK, duration: '1m' },
        { target: 0, duration: '10s' },
      ],
    },
    recovery: {
      // After the spike: a normal client must get normal answers again.
      executor: 'constant-arrival-rate',
      rate: 20,
      timeUnit: '1s',
      duration: '30s',
      startTime: '1m50s',
      preAllocatedVUs: 20,
      exec: 'recovery',
    },
  },
  thresholds: {
    // Only 200/201/429/503 are acceptable under overload. A single 1-CPU container cannot even
    // accept every connection of a flood, so a small share of client-side timeouts is tolerated.
    unexpected_responses: ['rate<0.01'],
    'http_req_duration{scenario:spike}': ['p(99)<5000'], // shed, do not hang
    'checks{scenario:recovery}': ['rate>0.99'],
    'http_req_duration{scenario:recovery}': ['p(95)<300'],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
  const tokens = [];
  for (let i = 0; i < USERS; i++) {
    tokens.push(userToken(`stress-${RUN_ID}-${i}@example.com`));
  }
  return { tokens };
}

export default function (data) {
  const token = data.tokens[__ITER % data.tokens.length];
  const response = __ITER % 4 === 0
    ? http.post(`${BASE_URL}/api/v1/transactions`, transactionBody(__ITER), { ...authHeaders(token), timeout: '10s' })
    : http.get(`${BASE_URL}/api/v1/transactions?size=20`, { ...authHeaders(token), timeout: '10s' });
  unexpected.add(![200, 201, 429, 503].includes(response.status));
}

export function recovery(data) {
  const listed = http.get(`${BASE_URL}/api/v1/transactions?size=20`, authHeaders(data.tokens[0]));
  expectStatus(listed, 'recovered list', [200]);
  sleep(0.1);
}
