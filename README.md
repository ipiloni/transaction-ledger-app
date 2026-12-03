# Transaction Ledger

A secure ledger for recording and reviewing financial transactions: a REST API and a Vue web app. Users register, sign in and can only ever see their own data.

**Backend:** Java 21, Spring Boot 4.2, Spring Security (OAuth2 resource server, HS256 JWT), Spring Data JPA / Hibernate 7, PostgreSQL 17, Resilience4j, Springdoc (OpenAPI 3.0), JUnit 5, Mockito, Testcontainers, JaCoCo, Gradle (Kotlin DSL).

**Frontend:** Vue 3 (`<script setup>`, TypeScript), Vite, Tailwind CSS 4, Pinia, Vue Router, Vitest, Playwright, served by nginx.

## Contents

- [Quick start (Docker)](#quick-start-docker)
- [Running locally](#running-locally)
- [Tests and coverage](#tests-and-coverage)
- [API](#api)
- [Error model](#error-model)
- [Architecture](#architecture)
- [Frontend](#frontend)
- [Security](#security)
- [Data and validation rules](#data-and-validation-rules)
- [Pagination: offset vs keyset](#pagination-offset-vs-keyset)
- [Resilience and limits](#resilience-and-limits)
- [Load testing](#load-testing)
- [Configuration](#configuration)
- [Third-party data](#third-party-data)

## Quick start (Docker)

```bash
docker compose up -d --build
```

No `.env` is needed: compose uses the values in `.env.example`. This is a demo app, so its database password and JWT secret are fixed, public values; copy `.env.example` to `.env` to change them (always do so for anything real).

- Web app: http://localhost:3000 (nginx serves the app and proxies `/api` to the backend)
- API: http://localhost:8080 (published on `127.0.0.1` only; other machines use the web app's `/api`)
- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI spec: http://localhost:8080/v3/api-docs
- Health: http://localhost:8080/actuator/health

**Demo account.** On startup the backend creates a ready-made account (unless its email already exists), so the app can be tried without registering: **`alex.doe@example.com` / `Ledger-Demo-2026`** (a reserved example domain, so it can never belong to a real mailbox), with six saved recipients and about 50 transactions spread over the last six months (salary, rent, bills, groceries and a few one-offs in EUR, USD and GBP), enough to try the date filter, sorting, paging and the totals. It is created through the same services as any request, so it obeys every rule; the only shortcut is that each transaction is moved back to its date with an `UPDATE` right after it is recorded, since the API always stamps the current time. The account is created only when its email does not exist yet, so a volume made before this history was added keeps the old, shorter one: recreate it with `docker compose down -v` to get the new one. Turn it off with `DEMO_DATA_ENABLED=false`; change its password with `DEMO_USER_PASSWORD`.

PostgreSQL keeps its data in the `ledger-pgdata` volume. It is only reachable from `127.0.0.1`. `docker compose down -v` removes the volume.

`POSTGRES_DB`, `POSTGRES_USER` and `POSTGRES_PASSWORD` are applied only when that volume is first created. If you change them afterwards, the existing database keeps the old credentials: postgres stays unhealthy (its healthcheck logs in as the configured user) and the backend does not start. Recreate the volume with `docker compose down -v` (this deletes the data) or set the old values back. The same applies to a volume created by an older version of the schema: `schema.sql` creates what is missing but never alters existing tables, and Hibernate's `validate` stops the backend if a column is missing, so recreate the volume.

## Running locally

Requires JDK 21, plus Docker for the database and the tests.

```bash
docker compose up -d postgres
./gradlew :backend:bootRun
```

The schema is created from `backend/src/main/resources/schema.sql` on startup. The script is idempotent. Hibernate runs with `ddl-auto=validate`, so it checks the schema but never changes it.

The frontend needs Node 24. Vite proxies `/api` to `API_URL` (default `http://localhost:8080`), so the browser stays on one origin just like behind nginx:

```bash
cd frontend
npm ci
npm run dev        # http://localhost:5173
```

## Tests and coverage

```bash
./gradlew clean test     # unit + integration tests (needs a running Docker daemon)
./gradlew build          # also enforces the coverage thresholds
```

- The coverage report is written to `backend/build/reports/jacoco/test/html/index.html`.
- `check` fails below **90% line / 85% branch** coverage.
- **CI** (`.github/workflows/ci.yml`) runs on every push to `main` and every pull request: the backend tests and jar (and a check that the committed `openapi.yaml` still matches the code), the frontend typecheck, lint, tests and build, and `docker compose build`. Coverage thresholds and the Playwright suite run locally.
- Integration tests run against a real PostgreSQL 17 via Testcontainers. There is no in-memory database. All of them share one cached Spring context and truncate the tables before each test, so they don't depend on execution order.

| Area | What is covered |
|---|---|
| Unit (JUnit 5 + Mockito) | services, ownership assignment, idempotency branches, precision policy, JWT issue/validation, validators, error mapping, circuit breaker, rate limiter, request filters |
| Database | schema, every constraint (PK, FK, unique, check), index definitions, the plans (`EXPLAIN`) of the SQL Hibernate really sends for every sort, with and without the direction filter, and of its page count; numeric round-trips, rollback |
| API (MockMvc) | every edge case for amount, currency, IBAN, description, direction, pagination, dates and auth; the direction filter; the summary (per-currency sums, owner only, date range); the CSV export (every page, filters and order, owner only, formula-like text, the 10,000-row limit, JSON errors even when only CSV is accepted, cookie session); status codes and the uniform error body |
| Rate limiting (own context, tiny budgets) | per-IP login limit even with the right password, forged tokens cut per IP before verification, one token over many IPs cut per user, other clients unaffected |
| CORS and headers | allowed vs unknown origin (preflight and actual request), disallowed methods and headers, exposed headers, security headers on success and on every kind of error, HSTS only over HTTPS, Swagger UI unaffected by the API CSP |
| Security | BOLA in both directions, smuggled owner fields and query parameters, foreign ids, a token matrix (missing, expired, wrong key, tampered, `alg: none`, wrong issuer, non-UUID subject), no sessions, interleaved users |
| Concurrency and atomicity | simultaneous registrations with one email, parallel writes by different users, parallel retries with one idempotency key; a failure at COMMIT (after the INSERT ran) leaves no row behind and the retry with the same key succeeds |
| Recipients and demo data | save, list by name, duplicate IBAN (409), the 100 cap, ownership (another user's id is 404), the saved name kept on new transactions, the demo seeder creating its data once |
| Passwords and session | common-password table (case, NFKC, probing, sizing), email-in-password rule, change password, session cookie attributes, CSRF required for cookie writes only, logout |

Frontend:

```bash
cd frontend
npm run typecheck && npm run lint
npm run test:coverage   # Vitest unit + component tests; fails below 85% lines / 80% branches
npm run build           # also fails if src/api/schema.ts no longer matches ../openapi.yaml

# End-to-end against the real stack (desktop and phone viewports, no retries).
# The suite registers several accounts, so give it a larger login budget:
RATE_LIMIT_AUTH_PER_MINUTE=1000 docker compose up -d --build
npx playwright install chromium   # or PW_CHANNEL=chrome to use an installed Chrome
npm run test:e2e
```

- Vitest: validation rules with the backend's edge cases, the API client (errors, CSRF header, exact amounts, 401 handling), stores, router guards, the table (the ascending / descending / normal sort cycle, day groups by date and currency groups by amount), every step of the new-transaction form (inline errors, server errors sent back to the right step, one idempotency key per payload), the amount field key by key (grouping, decimals, Backspace, paste, every limit and its message), recipients, the calendar (months, limits, keyboard), the received / sent filter, the money-in-and-out card (exact net, period switch), the password toggle, the input filters, the unavailable screen and its recovery, the CSV export (the request follows the filters, the file name, success and refusal messages, the download itself), the shell that stays mounted with its sliding tab indicator, and every screen flow.
- Playwright (every journey on a desktop and a phone viewport): register with a common password refused inline; record payments and income in EUR and JPY that appear without a reload; save a recipient on the way and reuse it; sort (ascending, descending, normal), filter by direction and by date in the calendar, and page; a third decimal refused with its message; change the password, sign out and hit a guarded route; the demo account with its six months of history and the money-in-and-out card; export to CSV, read the downloaded file (BOM, header, a formula kept as text, quoting) and export again with a filter; no screen scrolls sideways and phones get the bottom bar.

## API

All endpoints except register, login and logout require authentication: `Authorization: Bearer <token>` for API clients, or the session cookie set by login for browsers (see [Security](#security)).

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/auth/register` | Create an account (201) |
| `POST` | `/api/v1/auth/login` | Get a JWT (200); also sets the session cookie |
| `POST` | `/api/v1/auth/logout` | Clear the session cookie (204) |
| `GET` | `/api/v1/users/me` | Current user profile |
| `PUT` | `/api/v1/users/me/password` | Change the password (204) |
| `GET` | `/api/v1/currencies` | Supported currencies and their decimal places |
| `POST` | `/api/v1/transactions` | Record a transaction (201; 200 on idempotent replay) |
| `GET` | `/api/v1/transactions` | Paginated history with an optional date range and direction |
| `GET` | `/api/v1/transactions/export` | The filtered history (all pages) as a CSV file, at most 10,000 rows |
| `GET` | `/api/v1/transactions/summary` | Received and sent totals per currency, in an optional date range |
| `GET` | `/api/v1/transactions/{id}` | One transaction (404 if missing **or** not yours) |
| `GET` | `/api/v1/recipients` | Saved recipients, sorted by name |
| `POST` | `/api/v1/recipients` | Save a recipient (201; 409 if that IBAN is already saved) |
| `DELETE` | `/api/v1/recipients/{id}` | Remove a saved recipient (204; 404 if missing **or** not yours) |

`postman_collection.json` contains every request. The login request stores the token automatically. Login also sets the browser session cookie, which Postman keeps and sends like a browser would, so "List without token (401)" turns the cookie jar off for that request: with the cookie it would be a valid session and get 200.

### Example session

```bash
API=http://localhost:8080

curl -s -X POST $API/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"fullName":"Jane Doe","email":"jane.doe@example.com","password":"correct-horse-battery"}'

TOKEN=$(curl -s -X POST $API/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"jane.doe@example.com","password":"correct-horse-battery"}' | jq -r .accessToken)

curl -s -X POST $API/api/v1/transactions \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"direction":"DEBIT","amount":1250.50,"currency":"EUR",
       "description":"Monthly rent payment","counterpartyIban":"DE89 3704 0044 0532 0130 00"}'
# 201 {"id":"…","direction":"DEBIT","amount":1250.50,"currency":"EUR","description":"Monthly rent payment",
#      "counterpartyIban":"DE89370400440532013000","createdAt":"2026-12-01T09:00:00.123456Z"}

curl -s "$API/api/v1/transactions?page=0&size=20&from=2026-01-01T00:00:00Z&to=2026-12-31T23:59:59Z&sort=createdAt,desc" \
  -H "Authorization: Bearer $TOKEN"
# {"content":[…],"page":0,"size":20,"totalElements":1,"totalPages":1,"first":true,"last":true}
```

### History query parameters

| Parameter | Default | Rules |
|---|---|---|
| `page` | `0` | ≥ 0. A page past the end returns empty `content`. |
| `size` | `20` | 1 to 100. Out-of-range values return `400`; they are never silently clamped. |
| `from`, `to` | none | ISO-8601 instants. Offsets (`+02:00`) are converted to UTC. **Both bounds are inclusive.** Each bound is optional. `from > to` returns `400 INVALID_DATE_RANGE`. |
| `direction` | none | `CREDIT` (received) or `DEBIT` (sent) only; both when omitted. |
| `sort` | `createdAt,desc` | One of `createdAt,desc`, `createdAt,asc`, `amount,desc`, `amount,asc`. `amount` orders by the **signed** amount (received positive, sent negative), **within each currency** (currencies alphabetically): 120 USD is neither more nor less than 100 EUR without an exchange rate, so amounts in different currencies are never compared. Ties go newest first, then by id, so pages are stable. |

### CSV export

`GET /transactions/export` takes the history's `from`, `to`, `direction` and `sort` and returns **every** matching transaction, not one page, as `text/csv` (`Content-Disposition: attachment`):

```
date,direction,amount,signed_amount,currency,description,counterparty_iban,counterparty_name,id
2026-12-01T09:00:00Z,DEBIT,1250.50,-1250.50,EUR,"Rent, December",GB82WEST12345698765432,Northside Lettings,3f1c…
```

- **Format:** RFC 4180 (comma, CRLF, quotes doubled), UTF-8 with a byte order mark so Excel keeps accents. Amounts keep the currency's decimals with a dot and are written from the `BigDecimal`, never a double; `signed_amount` makes a column you can simply sum. Dates are UTC instants, like the API.
- **Formula injection (CWE-1236):** a description is free text, and a spreadsheet runs a cell starting with `=`, `+`, `-`, `@`, tab or CR. Those cells get a leading apostrophe (OWASP's advice), so `=HYPERLINK(…)` shows as text. Numbers the server writes itself are never touched.
- **Complete or refused, in one query:** a single statement reads at most 10,001 rows (one consistent snapshot, no count and no pages). A 10,001st row means more than 10,000 match: `422 EXPORT_TOO_LARGE` (narrow the dates), returned before anything is sent, so a failure is a JSON error, never a cut-off file. The CSV is then encoded straight into the response instead of being built as one string first.
- **Security:** the same owner filter as the history (another user's rows can never appear), the same validation of every parameter, the session cookie or a Bearer token, `no-store` and `nosniff`. It is a read, so no CSRF token is needed, and `SameSite=Strict` keeps the cookie off cross-site requests. The per-user rate limit and the bulkhead cap how many exports run at once.
- **In the app:** *Export CSV* sits at the end of the Activity filter bar, so it acts on what the filters show: same dates, direction and order. The file is named after them (`ledger-transactions-2026-06-01-to-2026-11-30-received.csv`). It is disabled when nothing matches, and a refusal comes back as a toast with the server's message.

`GET /transactions/summary` takes the same optional `from` / `to` and returns, per currency, the received and sent sums and counts (`{"currencies":[{"currency":"EUR","received":2850.00,"sent":1230.34,"receivedCount":1,"sentCount":7}]}`). The database adds them up in one `GROUP BY` over the history index; currencies are never added together.

### Idempotency

You can send an optional `Idempotency-Key` header (8–64 characters from `[A-Za-z0-9_-]`, e.g. a UUID) on `POST /transactions`:

- **Same key, same payload:** the original transaction comes back with `200` and `Idempotent-Replayed: true`. No duplicate is created, even when retries race each other.
- **Same key, different payload:** `422 IDEMPOTENCY_KEY_REUSED`.
- **Scope:** keys are per user.

## Error model

Every error, whether it comes from validation, security, the servlet container, rate limiting or an outage, has the same body:

```json
{ "code": "VALIDATION_FAILED", "statusCode": 400,
  "message": "amount: must be greater than 0; currency: must be a supported ISO 4217 currency code",
  "errors": [
    { "field": "amount", "message": "must be greater than 0" },
    { "field": "currency", "message": "must be a supported ISO 4217 currency code" } ],
  "timestamp": "2026-12-01T09:00:00Z" }
```

`errors` lists every rejected field and appears only when the error is about specific fields (body validation, a bad query parameter or header, a wrong current password); `message` reads the same list as text. Clients should branch on `code` and take field messages from `errors`, never by parsing `message`. Messages are fixed or built from our own constraint texts. They never contain stack traces, SQL, class names or internal details. The `X-Request-Id` response header carries a correlation id that also appears on every server log line.

| Code | Status | When |
|---|---|---|
| `VALIDATION_FAILED` | 400 | Field validation failed |
| `MALFORMED_REQUEST` | 400 | Invalid JSON, wrong JSON type, unknown field, rejected URL |
| `INVALID_PARAMETER` | 400 | Bad query, path or header parameter |
| `INVALID_DATE_RANGE` | 400 | `from` is after `to` |
| `CURRENT_PASSWORD_INCORRECT` | 400 | Password change with a wrong current password (not a 401, so the session survives) |
| `UNAUTHORIZED` | 401 | Missing, invalid or expired token |
| `INVALID_CREDENTIALS` | 401 | Wrong email or password |
| `FORBIDDEN` | 403 | Authenticated but not allowed |
| `CORS_ORIGIN_NOT_ALLOWED` | 403 | Browser request from an origin, method or header outside the CORS policy |
| `CSRF_TOKEN_INVALID` | 403 | Cookie-authenticated write without a matching `X-XSRF-TOKEN` header |
| `TRANSACTION_NOT_FOUND` / `RECIPIENT_NOT_FOUND` / `RESOURCE_NOT_FOUND` | 404 | Unknown or foreign transaction or recipient / unknown path |
| `METHOD_NOT_ALLOWED` | 405 | |
| `NOT_ACCEPTABLE` | 406 | Client does not accept JSON |
| `EMAIL_ALREADY_REGISTERED` | 409 | |
| `RECIPIENT_ALREADY_SAVED` | 409 | That IBAN is already one of the user's recipients |
| `PAYLOAD_TOO_LARGE` | 413 | Body over 16 KB |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Body is not `application/json` |
| `IDEMPOTENCY_KEY_REUSED` | 422 | |
| `RECIPIENT_LIMIT_REACHED` | 422 | 100 recipients already saved |
| `EXPORT_TOO_LARGE` | 422 | A CSV export would hold more than 10,000 rows |
| `TOO_MANY_REQUESTS` | 429 | Rate limit hit (`Retry-After` set) |
| `INTERNAL_ERROR` | 500 | Unexpected failure |
| `SERVICE_OVERLOADED` | 503 | Load shed: too many requests in flight (`Retry-After: 5`) |
| `SERVICE_UNAVAILABLE` | 503 | Database down or circuit open (`Retry-After: 30`) |

## Architecture

```
browser ──► nginx (frontend container, :3000)
              ├── /         built Vue app (static, CSP 'self')
              └── /api/*  ──► Spring Boot backend (:8080) ──► PostgreSQL 17
```

nginx puts the app and the API on one origin, so the session cookie is first-party and no CORS is involved. It overwrites `X-Forwarded-For` with the real peer address and the backend trusts it only from private-network proxies (`SERVER_REQUEST_HEADER_FORWARDED_STRATEGY=web-server`), so per-IP rate limits still apply per client and a client cannot spoof its IP. This was checked with separate client containers.

```
backend/src/main/java/com/ipiloni/transactionledgerapp
├── controller   *Api interfaces (HTTP contract + OpenAPI docs) and thin controllers implementing them
├── service      use cases and transaction boundaries
├── repository   Spring Data interfaces (owner-scoped queries only)
├── entity       JPA entities (User, Transaction, TransactionDirection, Recipient)
├── dto          request/response records, sort whitelist, validation patterns
├── validation   @Iban, @IsoCurrency and @NotCommonPassword constraints
├── security     JWT issuing, session cookie, CSRF, user lookup, 401/403 handlers
├── exception    ErrorCode catalogue, ApiException, ErrorResponse, GlobalExceptionHandler
├── web          request-id, rate-limit and load-shedding filters, error writer, /error controller
└── config       security, OpenAPI, resilience, Jackson and application properties
```

Design decisions:

- **No extra repository abstraction.** The Spring Data interfaces already are the persistence port. JPA hides the vendor, and every query is derived from its method name except the summary's `GROUP BY`, written in JPQL with bound parameters (no native SQL). Moving to another database means a new `schema.sql` and dialect, not code changes. Interfaces are only added when a second implementation actually exists.
- **One error catalogue.** `ErrorCode` holds each error's status, client message and log level. `ApiException` is the only custom exception. `ErrorResponseWriter` is the only place that builds error bodies and logs failures, and every error path (MVC, security, filters, container) goes through it.
- **Append-only ledger.** `Transaction` has no setters. `direction` (DEBIT/CREDIT) carries the sign, so amounts stay strictly positive and balances can be computed.
- **Contract separated from behavior.** Each controller implements an `*Api` interface (`TransactionApi`, `AuthApi`, `UserApi`) that holds the routes, parameters, validation and every OpenAPI annotation. Controllers only contain the logic. The contract is also exported to `openapi.yaml` at the repository root on every test run, so it is versioned, reviewable in diffs and ready for frontend client generation.
- **Recipients are a convenience, not a dependency.** A user can save counterparties (name and IBAN) to record transactions with them faster. When a transaction's IBAN is a saved recipient, its name is copied onto the entry (`counterpartyName`), so the history still reads "Sent to Northside Lettings" after the recipient is renamed or deleted. Transactions never reference the recipients table.
- **Owner-scoped repositories.** `TransactionRepository` and `RecipientRepository` extend the bare `Repository` rather than `JpaRepository`. That way `findAll()` / `findById()` simply don't exist, so the code can't read data without an owner filter by mistake.

## Frontend

```
frontend/src
├── styles/theme.css   the only place for colours, fonts, radii, shadows and motion
├── api/               fetch client, endpoints, types generated from ../openapi.yaml
├── validation/        client rules mirroring the backend (amount, IBAN mod-97, description, password)
├── stores/            Pinia: auth session, the new-transaction dialog, toasts
├── composables/       useForm, useTransactions (state ↔ URL), useRecipients, useCurrencies
├── components/ui/     AppIcon, BaseButton, BaseField, BaseInput, BaseSelect, BaseDialog, BaseTable, BasePagination, ToastHost
├── components/record/ the new-transaction flow: counterparty, amount, review and confirmation steps
├── components/        transaction table and filters, recipient dialog, password checklist
├── layouts/, views/   app shell and account menu; home, activity, recipients, account, login, register, not found
└── router/            lazy routes and guards (auth-only → /login?redirect=…, guest-only → /)
```

- **Theming.** `theme.css` declares Tailwind 4 `@theme` tokens: white `#FFFFFF`, sky `#C6D7FF`, primary `#3C32F9` and near-black ink, with every other shade derived by `color-mix()`. Components only use these tokens, so changing a value there restyles the whole app. Motion durations live there too and drop to 0 under `prefers-reduced-motion`. Fonts (Geist, Geist Mono) are self-hosted.
- **Navigation.** One shell (top bar, bottom bar, the new-transaction dialog) stays mounted for every signed-in screen; only the content changes, so the bars never blink. On desktop the top bar holds the brand, the screens (icon and label on one row) and the account menu; actions sit in the section they change ("New transaction" above the activity, "Add recipient" on Recipients). On phones and tablets a bottom tab bar holds the screens on either side of a round "New" button: an indicator slides to the active tab and the screens slide left or right like a pager, following the tab order.
- **Screens.** *Home*: money in and out over the last 30 days, 90 days or 12 months (received, sent and net per currency, with a bar splitting what moved), then the latest movements next to the saved and recent counterparties, each one tap away from a new transaction. "Recent" comes from the last 20 transactions, read in the background (never delaying the recipients) and cached until a new transaction is recorded or another account signs in. *Activity*: the full statement. *Recipients*: saved counterparties, to add, remove (with an inline confirmation) or record with. *Account*: profile, password and sign-out.
- **One table format.** Every table is `BaseTable`: sortable headers with `aria-sort` and an icon on every sortable column (a neutral up/down pair, or the active direction's arrow); each click sorts ascending, then descending, then back to the normal order (newest first), loading skeleton, empty and error states, a real `<table>` from `md` up and compact cards on phones (title and amount on one line, the rest labelled), with `BasePagination` where the list is paged.
- **New transaction.** A three-step dialog (a bottom sheet on phones): the counterparty (search saved and recent ones, or type an IBAN, validated as it is typed, with an option to save it), then whether it was paid or received with the amount and currency. The amount is typed like in a banking app: thousands separators as you type, the decimals small and raised with their zeros shown, `.` or `,` jumping to them; a key past a limit (15 digits, or the currency's decimals) is explained under the field with a short shake instead of being silently ignored, then the description and a review. Server errors go back to the step they concern. One `Idempotency-Key` per payload: a retry of the same entry reuses it, a change gets a new one. After saving, every list refreshes without a page reload.
- **Activity.** The date range is picked in the app's own calendar (weeks from Monday, the range shaded, days outside it disabled, full keyboard support), and *All / Received / Sent* narrows the list to one direction. Sorting, paging, the date range and the direction are server-side and live in the URL, so a reload or a shared link keeps them. When sorted by date, rows are grouped by day; when sorted by amount, by currency; each row says who the other party was ("Sent to Northside Lettings", "Received from Acme Studio").
- **Exact amounts.** JSON numbers like `12345678901234.56` lose precision as JavaScript doubles, so the client reads `amount` as a string and sends the validated digits back unquoted.
- **Input.** Every form validates as the backend does before sending. On top of that, text fields cannot grow past their limit and keystrokes that can never be valid are dropped as they are typed (only letters, digits and spaces in an IBAN; digits and one separator in an amount), so junk never reaches a request. Password fields have a show/hide button. The backend still checks everything: the browser is not a security boundary.
- **Errors.** One client maps the uniform error body: every entry of its `errors` list goes inline under the matching field, a 401 returns to sign-in with a "session expired" message, and other errors (403, 409, 422, 429 with `Retry-After`, 5xx, network) are shown where the action happened (in the form or the list) or as toasts. If the service is down when the app loads, the session cannot even be checked, so instead of guessing "signed out" the app shows an *unavailable* screen with the reason and *Try again*, which opens the screen that was asked for once the service answers. To see them on a running stack: stop the database (`docker compose stop postgres`) and open Activity from inside the app (503 in the list, with *Try again*) or reload the page (the unavailable screen); delete the `__Host-ledger_session` cookie in the browser's dev tools and navigate (401, back to sign-in); delete the `XSRF-TOKEN` cookie and save a recipient (403); save an IBAN that is already a recipient (409); sign in with a wrong password eleven times in a minute (429).
- **Contract.** `npm run gen:api` regenerates `src/api/schema.ts` from `openapi.yaml`, and the build fails if they drift apart.

## Security

- **Authentication:** stateless JWT (HS256) issued by `/auth/login`, with a 1-hour default lifetime.
  - The token's `sub` claim is the user's UUID. The email is not embedded in it.
  - Validation checks the signature with our key and the HS256 algorithm only (so `alg: none` is rejected), plus expiry (30 s clock skew), issuer and a UUID-shaped subject.
  - The signing secret comes from `JWT_SECRET` (a public demo value by default). Startup fails if it is shorter than 32 bytes.
- **Passwords** are stored as BCrypt hashes. They must be 12–72 characters and at most 72 bytes in UTF-8, because BCrypt ignores anything past 72 bytes. Login goes through Spring's `DaoAuthenticationProvider`, which does a dummy hash for unknown emails so timing does not reveal which accounts exist. Wrong-email and wrong-password responses are identical.
  - On registration and on password change, the password must not be one of the 100,000 most common passwords (OWASP ASVS 2.1.7, NIST 800-63B) and must not contain the email's local part (4+ characters).
  - The list is the NCSC top 100k from SecLists (MIT licence, `backend/src/main/resources/security/`). Only the 1,197 entries that could pass the length policy are loaded, as 64-bit FNV-1a hashes in an open-addressing `long[]` table: an O(1) lookup that allocates nothing. Entries and candidates are normalized the same way (NFKC, lower case), so `PASSWORD123…` and full-width variants match too.
  - Changing the password needs the current one and uses the strict per-IP login budget. Tokens issued before the change stay valid until they expire (1 h by default); there is no revocation list.
- **BOLA prevention:**
  - The owner always comes from the validated token. No endpoint accepts a user id, and unknown JSON fields such as `userId` are rejected.
  - Every read filters by owner in SQL.
  - Another user's transaction id returns the same 404 as a missing one.
- **Input hardening:**
  - Whitelist validation for IBAN, currency, direction, email, UUIDs, sort, page/size, dates and idempotency keys. Descriptions use a character-class whitelist that rejects control characters and NUL bytes.
  - All queries use bound parameters.
  - Jackson rejects numbers sent as strings, enum ordinals, trailing tokens, deep nesting and oversized values.
- **Transport and session:**
  - No server-side sessions. Browsers keep the JWT in a `__Host-ledger_session` cookie that is `HttpOnly`, `Secure`, `SameSite=Strict` and `Path=/`, so scripts can never read it. Any `Authorization` header rules out the cookie (a non-Bearer one leaves the request unauthenticated), which keeps the CSRF exemption for header clients from ever covering a cookie-authenticated request, and the cookie is ignored on `/auth/*` so an expired one cannot block a new login. Logout expires the cookie.
  - CSRF uses a double-submit token (`XSRF-TOKEN` cookie, `X-XSRF-TOKEN` header). It is required only for writes authenticated by the cookie; Bearer clients and login/register are not affected, and the token cookie is only issued to browser sessions.
  - CORS allows only `CORS_ALLOWED_ORIGINS`, the methods `GET`/`POST`/`PUT`/`DELETE`/`OPTIONS` and the headers `Authorization`, `Content-Type`, `Idempotency-Key`, `X-Request-Id` and `X-XSRF-TOKEN`. There are no credentials (cookies), and preflights are cached for 1 h. It exposes `Location`, `Retry-After`, `Idempotent-Replayed` and `X-Request-Id` to the frontend. Anything else gets `403 CORS_ORIGIN_NOT_ALLOWED` in the uniform error format.
  - Security headers on API responses:
    - `X-Content-Type-Options: nosniff`, `Cache-Control: no-store`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`;
    - `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'` (API paths only, so Swagger UI still works);
    - `Strict-Transport-Security` over HTTPS. Behind a TLS-terminating proxy, enable `server.request.header.forwarded.strategy` so requests are seen as secure.
  - Errors written before Spring Security runs (rate limits, oversized bodies, load shedding) set `nosniff` and `no-store` themselves.
  - Swagger, the API spec and `/actuator/health` are the only public endpoints besides auth.
- **Logging:**
  - One line per failure: code, status, method, path and exception class. Never bodies, tokens, passwords, emails or IBANs.
  - Failures an attacker can trigger at volume (429, 413, 401 on bad tokens, load shedding) log at DEBUG. One log line per rejected request would turn a flood into a logging flood, as the load tests showed. Failed logins (audit events) stay at INFO.
  - Exceptions, including third-party ones, are logged as a one-frame summary, never as full stack traces.
  - Every line carries the request id.

## Data and validation rules

| Field | Rules |
|---|---|
| `amount` | Required and `> 0`. At most 15 integer digits. **Decimals may not exceed the currency's minor units** (EUR 2, JPY 0, KWD 3, CLF 4). Amounts are never rounded or truncated. Scientific notation (`1E+3`) is accepted. Storage is `NUMERIC(19,4)`, and responses use the currency's scale (`1250.50`). |
| `currency` | Trimmed and upper-cased, then checked against an **allowlist of active ISO 4217 currencies** (`IsoCurrencyValidator.SUPPORTED`). The JVM still knows withdrawn currencies (`DEM`, `FRF`, `ITL`…) and units without minor units (`XAU`, `XDR`), so its own list is not a safe whitelist. Adding a currency is a product decision, reviewed like code. |
| `counterpartyIban` | All whitespace removed, then upper-cased. The country must be in the SWIFT IBAN registry (`IbanRegistry`, reference data kept in code because it is identical in every environment) and the length must match that country (e.g. DE 22, ES 24, FR 27). The value must also match `^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$` and pass the ISO 7064 mod-97 checksum. The checks run cheapest first and allocate nothing: one table read per request, about 0.17 µs in total, measured the same as before the country check was added. **A valid IBAN does not prove the bank account exists or is active.** |
| `description` | Required. **Unicode NFC-normalized**, then trimmed, 1–255 characters. Unicode letters, marks, digits, punctuation, symbols and spaces are allowed; control characters are not. |
| `direction` | `DEBIT` (money out) or `CREDIT` (money in). |
| `email` | Trimmed and lower-cased, at most 254 characters, unique (`uk_users_email`). |
| `fullName` | Account holder's name at registration. NFC-normalized and trimmed, 2–100 characters: letters, marks, spaces, apostrophes, dots and hyphens, starting with a letter. |
| recipient `name` / `iban` | Name: NFC-normalized, 1–100 characters of the same set as descriptions. IBAN: the same rules as `counterpartyIban`; unique per user (`uk_recipients_user_iban`). |

**Unicode normalization:** the same visible text can arrive composed (`é` = U+00E9) or decomposed (`e` + U+0301), depending on the client. Without normalization, the same description would be stored differently, count differently against length limits, and make an idempotent retry from another device look like a different payload (`422`). Descriptions are therefore normalized to **NFC**, which never changes meaning: `m²` stays `m²`. Passwords are normalized to **NFKC**, as recommended by NIST SP 800-63B, so the same password typed on another device or keyboard still matches. They are not trimmed. Already-normalized input, which includes all ASCII, passes a fast check and is returned untouched.

The database enforces the same rules again with `NOT NULL`, `CHECK` constraints (positive amount, currency/IBAN formats, non-blank description, direction values, lower-case email), the foreign key and the unique constraints. All timestamps are `timestamptz`, stored and returned in UTC with microsecond precision.

`from`/`to` filters must lie between `0001-01-01T00:00:00Z` and `9999-12-31T23:59:59.999999Z` (PostgreSQL `timestamptz` range), otherwise `400 INVALID_PARAMETER`.

**Indexing:** `ix_transactions_user_created (user_id, created_at DESC, id DESC) INCLUDE (direction)` matches the history query: `WHERE user_id = ? AND created_at BETWEEN ? AND ? ORDER BY created_at DESC, id DESC`. It covers the filter, the range scan and the full ordering, so no sort step is needed, and with `direction` included the page count of a received/sent filter is an index-only scan too (it read the whole table before). A test captures the SQL Hibernate really sends for every sort and its count, and checks their plans with `EXPLAIN`.

Sorting by amount orders on `signed_amount`, a column the database generates from `direction` and `amount` (so it can never disagree with them). It has no index of its own: the owner's rows in the range are found through the index above and sorted. Measured on 1.2 million rows with 200,000 for one user, an index on `(user_id, currency, signed_amount DESC, …)` took `amount,desc` from about 75 ms to 0.2 ms but did nothing for `amount,asc` (a mixed-direction order it cannot serve), while every insert paid to maintain it. Without it, both directions cost about the same as the page count that runs anyway, and for histories of ordinary size the difference is not measurable.

## Pagination: offset vs keyset

The API uses **offset pagination** (`page`/`size`) with deterministic ordering:

- **Offset:** simple, allows jumping to any page and gives `totalElements`/`totalPages`, which a paginated table needs. The costs are that the database still walks the skipped rows (deep pages get slower) and that pages can shift if new rows arrive between requests. The count query adds a second round trip.
- **Keyset/cursor** (`WHERE (created_at, id) < (:lastCreatedAt, :lastId)`): constant cost at any depth and stable under concurrent inserts. The trade-off is no random page access and no cheap total count.

Each page therefore runs two queries: the rows, and a `COUNT` for "1–20 of 1,234". The count is an index-only scan of the owner's range (about 20 ms for 200,000 rows of one user) and is skipped when the page itself shows it is the last one. Dropping it would mean dropping the total from the table.

The page size is capped at 100 and `page` at 1,000, so no request can make the database walk more than 100,000 skipped rows; past that, narrowing the dates or reversing the sort reaches the rest. The index already ends in `(created_at, id)`, so offset is the right default.

### Response times by history size

Measured on the Docker stack (backend limited to 1 vCPU / 512 MB) for users holding 5,000, 50,000 and 500,000 transactions spread over three years. The browser only ever receives the visible page (20 rows by default), so what grows with the history is the database's work: sorting, counting the total and summing the totals. Medians of repeated runs.

In the browser, from the click until the table shows the new rows:

| Action | 5,000 | 50,000 | 500,000 |
|---|---|---|---|
| Open Home (totals and latest movements) | 0.10 s | 0.11 s | 0.10 s |
| Open Activity | 0.11 s | 0.10 s | 0.16 s |
| Sort by amount | 0.08 s | 0.12 s | 0.60 s |
| Sort by date | 0.08 s | 0.08 s | 0.13 s |
| Next page | 0.09 s | 0.07 s | 0.16 s |

The API alone, in milliseconds:

| Request | 5,000 | 50,000 | 500,000 |
|---|---|---|---|
| List, newest first | 12 | 16 | 54 |
| List, sorted by amount | 16 | 53 | 548 |
| List, received only | 14 | 31 | 289 |
| Page 1,000 of 50 rows, by date | 15 | 34 | 89 |
| Page 1,000 of 50 rows, by amount | 22 | 175 | 2,093 |
| Totals for 30 days (Home) | 10 | 11 | 20 |
| Totals for 12 months | 10 | 20 | 127 |
| CSV export of everything | 37 (5,000 rows) | 45 (refused, over 10,000) | 43 (refused) |

Up to 50,000 transactions, far more than a personal account gathers in years, every screen answers in about a tenth of a second. At 500,000, date order stays fast because it is served by the index, while amount order sorts the whole history on each request. If accounts of that size had to be served, an index on `(user_id, currency, signed_amount DESC, created_at DESC, id DESC)` brings that order down to milliseconds with no other change.

## Resilience and limits

Requests go through cheap-to-expensive layers, so abuse is rejected as early and as cheaply as possible:

```
request ─► RequestIdFilter ─► RequestGuardFilter ─► LoadSheddingFilter ─► Spring Security (JWT) ─► UserRateLimitFilter ─► controller ─► bulkhead ─► circuit breaker ─► database
            correlation id     413 body size          503 if more than        401 bad/missing      429 per user           validation   503 if DB    503 if DB
                               429 per IP             64 requests in flight   token                                                    saturated    failing
```

- **Per-IP limits** (`RequestGuardFilter`) apply *before* the token is verified: 10 req/min on `/auth/*`, which protects BCrypt CPU and slows brute force, and 600 req/min on the rest of the API. A single source flooding forged tokens or junk is cut for the cost of a map lookup. Clients behind a shared NAT share this budget, so tune `RATE_LIMIT_IP_PER_MINUTE` for your audience.
- **Load shedding** (`LoadSheddingFilter`): at most 64 API requests are processed at once. The excess gets `503 SERVICE_OVERLOADED` immediately, so admitted requests stay fast and memory stays bounded. Virtual threads are enabled, and without this cap they remove all backpressure: in the first load test every request queued for a database connection while holding its memory, and the JVM died of `OutOfMemoryError`. The bulkhead below does not replace it: it only bounds service calls, while token checks, JSON parsing and requests waiting for a bulkhead slot happen before it. Re-run with this filter removed and the bulkhead kept, the stress test below still ended in `OutOfMemoryError`, a container restart and failed recovery.
- **Per-user limit** (`UserRateLimitFilter`): 120 req/min per authenticated user, which also covers a stolen token used from many IPs.
- **Bulkhead** (Resilience4j, in `DatabaseCircuitBreakerAspect`): at most 10 concurrent service calls, the pool size, waiting at most 500 ms. Requests therefore never queue inside the connection pool, and overload is never mistaken for a database outage. Overload gets `SERVICE_OVERLOADED`, not an open circuit.
- **Circuit breaker:**
  - It wraps every service call, *outside* the database transaction.
  - It opens when at least 50% of the last 20 calls (minimum 10) failed **because of the database**, meaning connection, timeout or transaction-infrastructure errors. Validation errors and conflicts never count.
  - While open, requests fail in milliseconds with `503 SERVICE_UNAVAILABLE` and `Retry-After: 30`. After 30 s, 3 trial calls decide whether it closes again.
  - The fallback never fabricates data. In a ledger, an empty history or a fake "accepted" write would be worse than an honest 503.
- **Configuration:** all thresholds live in `app.resilience.*` and `app.rate-limit.*` and can be overridden with environment variables (see [Configuration](#configuration)), so no code changes are needed.
- **Timeouts:** 3 s to get a connection, 5 s server-side statement timeout, 10 s socket timeout, and a pool of 10 connections.
- **Request limits:** 16 KB body, 8 KB headers, 4 KB JSON strings, nesting depth 10. Tomcat keeps its NIO default of 8192 open connections with a 5 s keep-alive. Capping connections lower let a flood of idle keep-alive connections lock legitimate clients out during the tests.
- **State:** the limiters live in memory per instance, in a bounded cache of 10k clients (Caffeine), so a flood of distinct IPs cannot exhaust memory.
- **Container:**
  - The runtime image is JRE-only and runs as a non-root user with a read-only filesystem.
  - Limits: 512 MB memory and 1 CPU (`BACKEND_CPUS`). The heap is 50% of the limit, and metaspace, code cache and direct memory are capped, so the process stays at about 400–480 MB under any load. The JVM exits on OOM.
  - Logs go to stdout and are rotated by Docker: 3 × 10 MB per service.

## Load testing

[k6](https://k6.io) scripts in `loadtest/` run in Docker against the compose stack, so nothing needs to be installed. Each script defines **pass/fail thresholds**, and `run.sh` exits non-zero if any threshold fails.

```bash
# capacity and stress need the per-client limits raised, otherwise they throttle the single load generator
RATE_LIMIT_AUTH_PER_MINUTE=100000 RATE_LIMIT_IP_PER_MINUTE=10000000 RATE_LIMIT_USER_PER_MINUTE=1000000 \
  docker compose up -d --build
loadtest/run.sh capacity -e RATE=600     # sustained mixed reads/writes from 50 users
loadtest/run.sh stress -e PEAK=3000      # spike far beyond capacity, then check recovery

docker compose up -d --force-recreate backend   # production limits
loadtest/run.sh abuse                    # attackers and a legitimate client, from different IPs
```

Results below were measured on a single developer machine: Docker Desktop on Windows, with the backend limited to **1 vCPU / 512 MB** and PostgreSQL and the load generator on the same host. They show behavior and relative gains, not production capacity.

**Capacity (`capacity.js`)**: 600 req/s plateau, 25% writes, 70% reads, 5% lookups of a missing id.

| | p95 create | p95 list | errors |
|---|---|---|---|
| warm JVM | 3.3 ms | 2.0 ms | 0.07% (shed 503s) |
| cold JVM, first minutes after start | 106 ms | 101 ms | 1.5% |

A freshly started JVM is much slower until the JIT warms up. In production, warm instances up before they receive traffic (readiness gating, a warm-up job, or CDS/AOT caches).

**Stress (`stress.js`)**: ramp to a 3000 req/s target, hold it for 1 minute, then check that a normal client is served again.

| | before the fixes | after |
|---|---|---|
| Container restarts | 1 (`OutOfMemoryError: Java heap space`) | 0 |
| Circuit breaker opened by load | twice (about 60 s of full outage) | never |
| Responses that are neither served nor cleanly shed | 63,914 (timeouts) | 0 |
| p99 latency during the spike | 10 s (client timeout) | 1.4 s |
| Normal client right after the spike | 58% success | 100% success, p95 7 ms |
| Peak memory | 512 / 512 MB | about 480 / 512 MB |

The fixes were the in-flight limit, the bulkhead, the memory caps and lowering the log level of flood-prone rejections.

**Abuse (`abuse.js`)**: production limits. Attackers flood with a valid-but-abused token, forged tokens, password guessing and oversized or deeply nested payloads. Meanwhile a legitimate client on another IP keeps recording and listing transactions (60 req/min).

| Backend | Hostile traffic | Attackers rejected | Legitimate client |
|---|---|---|---|
| 1 vCPU | ~725 req/s | 100% (median 0.24 ms) | 100% OK, p95 122 ms ✅ |
| 1 vCPU | ~1200 req/s | 100% (median 0.21 ms) | 98.3% OK, p95 637 ms ❌ |
| 2 vCPU | ~1220 req/s | 100% (median 0.22 ms) | 100% OK, p95 32 ms ✅ |

**What this does and does not prove.** The service rejects application-layer abuse cheaply. It stays up and correct under overload, without crashes, outages or unbounded memory, and it recovers on its own. Legitimate users keep being served until the instance's CPU is saturated just by rejecting traffic. On 1 vCPU that happens at around 1000 hostile req/s; doubling the CPU removes the problem at that volume.

**A single application instance cannot be DDoS-proof on its own.** A volumetric attack (L3/L4 floods, millions of requests from botnets of distinct IPs) saturates the network or CPU before any Java code runs. That has to be absorbed upstream by a CDN/WAF/anti-DDoS service, plus a load balancer or gateway enforcing connection and rate limits, with several replicas behind it. The application-level protections here are the last layer of that defense in depth, not a substitute for it.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/ledger` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `ledger` / `ledger` | Database credentials |
| `DB_POOL_SIZE` | `10` | Hikari pool size |
| `JWT_SECRET` | demo value | HS256 key, at least 32 bytes. Set your own for any real deployment |
| `JWT_TTL` | `PT1H` | Token lifetime (ISO-8601 duration) |
| `JWT_ISSUER` | `transaction-ledger-app` | `iss` claim |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated frontend origins |
| `RATE_LIMIT_AUTH_PER_MINUTE` | `10` | Requests/min per IP on `/auth/*` |
| `RATE_LIMIT_IP_PER_MINUTE` | `600` | Requests/min per IP on the rest of the API (before authentication) |
| `RATE_LIMIT_USER_PER_MINUTE` | `120` | Requests/min per authenticated user |
| `MAX_IN_FLIGHT_REQUESTS` | `64` | API requests processed at once before load shedding |
| `BULKHEAD_MAX_CONCURRENT_CALLS` / `BULKHEAD_MAX_WAIT` | `10` / `500ms` | Concurrent service calls and how long an extra one may wait |
| `CB_FAILURE_RATE_THRESHOLD`, `CB_SLIDING_WINDOW_SIZE`, `CB_MINIMUM_NUMBER_OF_CALLS`, `CB_WAIT_IN_OPEN_STATE`, `CB_PERMITTED_CALLS_IN_HALF_OPEN` | `50`, `20`, `10`, `30s`, `3` | Circuit breaker |
| `SERVER_PORT` | `8080` | HTTP port |
| `DEMO_DATA_ENABLED` / `DEMO_USER_PASSWORD` | `true` / `Ledger-Demo-2026` | Create the demo account on startup, and its password |
| `SERVER_REQUEST_HEADER_FORWARDED_STRATEGY` | `none` | `web-server` behind a trusted proxy (set in compose): client IP and scheme come from `X-Forwarded-*` sent by private-network proxies only |

Docker Compose reads an optional `.env` (see `.env.example`; every variable has a default): `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT`, `BACKEND_PORT`, `BACKEND_CPUS`, `FRONTEND_PORT` (default `3000`), `JWT_SECRET`, `JWT_TTL`, `CORS_ALLOWED_ORIGINS`, and the rate-limit and in-flight variables above. The frontend container is non-root nginx with a read-only filesystem, 64 MB of memory and half a CPU.

The `test` profile (`application-test.yml`) uses a test-only secret, and its datasource is always replaced by the Testcontainers database, so tests can never reach a real one. In production, consider `springdoc.api-docs.enabled=false`.

## Third-party data

`backend/src/main/resources/security/common-passwords.txt` is the NCSC "100k most used passwords" list from [SecLists](https://github.com/danielmiessler/SecLists), MIT licence (copy alongside it).
