// Sustained realistic load: many users mixing reads and writes at a fixed arrival rate.
// Pass/fail is decided by the thresholds below, not by eyeballing the output.
//
// Needs the stack started with raised rate limits (see loadtest/run.sh), otherwise the
// per-user and per-IP limits would (correctly) throttle the load generator itself.
import http from 'k6/http';
import { BASE_URL, RUN_ID, authHeaders, expectStatus, transactionBody, userToken } from './lib.js';

const USERS = Number(__ENV.USERS || 50);
// The 404 probes are expected answers, not failures.
http.setResponseCallback(http.expectedStatuses(200, 201, 404));
const RATE = Number(__ENV.RATE || 300); // requests per second at plateau

export const options = {
  scenarios: {
    mixed: {
      executor: 'ramping-arrival-rate',
      startRate: 10,
      timeUnit: '1s',
      preAllocatedVUs: 100,
      maxVUs: 500,
      stages: [
        { target: RATE, duration: '30s' },
        { target: RATE, duration: __ENV.DURATION || '2m' },
        { target: 0, duration: '10s' },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{op:list}': ['p(95)<300', 'p(99)<800'],
    'http_req_duration{op:create}': ['p(95)<300', 'p(99)<800'],
    'http_req_duration{op:get}': ['p(95)<200'],
    checks: ['rate>0.99'],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
  const tokens = [];
  for (let i = 0; i < USERS; i++) {
    tokens.push(userToken(`capacity-${RUN_ID}-${i}@example.com`));
  }
  return { tokens };
}

export default function (data) {
  const token = data.tokens[__ITER % data.tokens.length];
  const roll = Math.random();
  if (roll < 0.25) {
    const created = http.post(`${BASE_URL}/api/v1/transactions`, transactionBody(__ITER),
      { ...authHeaders(token), tags: { op: 'create' } });
    expectStatus(created, 'create', [201]);
  } else if (roll < 0.95) {
    const page = Math.floor(Math.random() * 3);
    const listed = http.get(`${BASE_URL}/api/v1/transactions?page=${page}&size=20`,
      { ...authHeaders(token), tags: { op: 'list' } });
    expectStatus(listed, 'list', [200]);
  } else {
    const missing = http.get(`${BASE_URL}/api/v1/transactions/00000000-0000-0000-0000-000000000000`,
      { ...authHeaders(token), tags: { op: 'get' } });
    expectStatus(missing, 'get', [404]);
  }
}
