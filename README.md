# Transaction Ledger

A secure REST API for recording and reviewing financial transactions. Users register, log in with a JWT and can only ever see their own data.

**Stack:** Java 21, Spring Boot 4.2, Spring Security (OAuth2 resource server, HS256 JWT), Spring Data JPA / Hibernate 7, PostgreSQL 17, Resilience4j, Springdoc OpenAPI 3, JUnit 5, Mockito, Testcontainers, JaCoCo, Gradle (Kotlin DSL).

## Contents

- [Quick start (Docker)](#quick-start-docker)
- [Running locally](#running-locally)
- [Tests and coverage](#tests-and-coverage)
- [API](#api)
- [Error model](#error-model)
- [Architecture](#architecture)
- [Security](#security)
- [Data and validation rules](#data-and-validation-rules)
- [Pagination: offset vs keyset](#pagination-offset-vs-keyset)
- [Resilience and limits](#resilience-and-limits)
- [Configuration](#configuration)
- [Next steps](#next-steps)

## Quick start (Docker)

```bash
cp .env.example .env
# Edit .env: set POSTGRES_PASSWORD and JWT_SECRET (e.g. `openssl rand -base64 48`)
docker compose up -d --build
```

- API: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI spec: http://localhost:8080/v3/api-docs
- Health: http://localhost:8080/actuator/health

PostgreSQL keeps its data in the `ledger-pgdata` volume. It is only reachable from `127.0.0.1`. `docker compose down -v` removes the volume.

## Running locally

Requires JDK 21, plus Docker for the database and the tests.

```bash
docker compose up -d postgres
export DB_URL=jdbc:postgresql://localhost:5432/ledger DB_USERNAME=ledger DB_PASSWORD=change-me
export JWT_SECRET="$(openssl rand -base64 48)"
./gradlew :backend:bootRun
```

The schema is created from `backend/src/main/resources/schema.sql` on startup. The script is idempotent. Hibernate runs with `ddl-auto=validate`, so it checks the schema but never changes it.

## Tests and coverage

```bash
./gradlew clean test     # unit + integration tests (needs a running Docker daemon)
./gradlew build          # also enforces the coverage thresholds
```

- The coverage report is written to `backend/build/reports/jacoco/test/html/index.html`.
- `check` fails below **90% line / 85% branch** coverage. The current suite measures about 98% line and 94% branch coverage.
- Integration tests run against a real PostgreSQL 17 via Testcontainers. There is no in-memory database. All of them share one cached Spring context and truncate the tables before each test, so they don't depend on execution order.

| Area | What is covered |
|---|---|
| Unit (JUnit 5 + Mockito) | services, ownership assignment, idempotency branches, precision policy, JWT issue/validation, validators, error mapping, circuit breaker, rate limiter, request filters |
| Database | schema, every constraint (PK, FK, unique, check), index definitions, the composite index used by the history query plan (`EXPLAIN`), numeric round-trips, rollback |
| API (MockMvc) | every edge case for amount, currency, IBAN, description, direction, pagination, dates and auth; status codes and the uniform error body |
| Security | BOLA in both directions, smuggled owner fields and query parameters, foreign ids, a token matrix (missing, expired, wrong key, tampered, `alg: none`, wrong issuer, non-UUID subject), no sessions, interleaved users |
| Concurrency | simultaneous registrations with one email, parallel writes by different users, parallel retries with one idempotency key |

## API

All transaction and user endpoints require `Authorization: Bearer <token>`.

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/auth/register` | Create an account (201) |
| `POST` | `/api/v1/auth/login` | Get a JWT (200) |
| `GET` | `/api/v1/users/me` | Current user profile |
| `POST` | `/api/v1/transactions` | Record a transaction (201; 200 on idempotent replay) |
| `GET` | `/api/v1/transactions` | Paginated history with optional date range |
| `GET` | `/api/v1/transactions/{id}` | One transaction (404 if missing **or** not yours) |

`postman_collection.json` contains every request. The login request stores the token automatically.

### Example session

```bash
API=http://localhost:8080

curl -s -X POST $API/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"jane.doe@example.com","password":"correct-horse-battery"}'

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
| `sort` | `createdAt,desc` | One of `createdAt,desc`, `createdAt,asc`, `amount,desc`, `amount,asc`. The transaction id is always appended as a tiebreaker, so pages are stable. |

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
  "timestamp": "2026-12-01T09:00:00Z" }
```

Clients should branch on `code`. Messages are fixed or built from our own constraint texts. They never contain stack traces, SQL, class names or internal details. The `X-Request-Id` response header carries a correlation id that also appears on every server log line.

| Code | Status | When |
|---|---|---|
| `VALIDATION_FAILED` | 400 | Field validation failed |
| `MALFORMED_REQUEST` | 400 | Invalid JSON, wrong JSON type, unknown field, rejected URL |
| `INVALID_PARAMETER` | 400 | Bad query, path or header parameter |
| `INVALID_DATE_RANGE` | 400 | `from` is after `to` |
| `UNAUTHORIZED` | 401 | Missing, invalid or expired token |
| `INVALID_CREDENTIALS` | 401 | Wrong email or password |
| `FORBIDDEN` | 403 | Authenticated but not allowed |
| `TRANSACTION_NOT_FOUND` / `RESOURCE_NOT_FOUND` | 404 | Unknown or foreign transaction / unknown path |
| `METHOD_NOT_ALLOWED` | 405 | |
| `NOT_ACCEPTABLE` | 406 | Client does not accept JSON |
| `EMAIL_ALREADY_REGISTERED` | 409 | |
| `PAYLOAD_TOO_LARGE` | 413 | Body over 16 KB |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Body is not `application/json` |
| `IDEMPOTENCY_KEY_REUSED` | 422 | |
| `TOO_MANY_REQUESTS` | 429 | Rate limit hit (`Retry-After` set) |
| `INTERNAL_ERROR` | 500 | Unexpected failure |
| `SERVICE_UNAVAILABLE` | 503 | Database down or circuit open (`Retry-After` set) |

## Architecture

```
backend/src/main/java/com/ipiloni/transactionledgerapp
├── controller   thin REST controllers (no repository access, owner taken from the JWT)
├── service      use cases and transaction boundaries
├── repository   Spring Data interfaces (owner-scoped queries only)
├── entity       JPA entities (User, Transaction, TransactionDirection)
├── dto          request/response records, sort whitelist, validation patterns
├── validation   @Iban and @IsoCurrency constraints
├── security     JWT issuing, user lookup, 401/403 handlers
├── exception    ErrorCode catalogue, ApiException, ErrorResponse, GlobalExceptionHandler
├── web          request-id and request-guard filters, error writer, /error controller
└── config       security, OpenAPI, resilience, Jackson and application properties
```

Design decisions:

- **No extra repository abstraction.** The Spring Data interfaces already are the persistence port. JPA hides the vendor, and every query is derived (no native SQL). Moving to another database means a new `schema.sql` and dialect, not code changes. Interfaces are only added when a second implementation actually exists.
- **One error catalogue.** `ErrorCode` holds each error's status, client message and log level. `ApiException` is the only custom exception. `ErrorResponseWriter` is the only place that builds error bodies and logs failures, and every error path (MVC, security, filters, container) goes through it.
- **Append-only ledger.** `Transaction` has no setters. `direction` (DEBIT/CREDIT) carries the sign, so amounts stay strictly positive and balances can be computed.
- **Owner-scoped repository.** `TransactionRepository` extends the bare `Repository` rather than `JpaRepository`. That way `findAll()` / `findById()` simply don't exist, so the code can't read data without an owner filter by mistake.

## Security

- **Authentication:** stateless JWT (HS256) issued by `/auth/login`, with a 1-hour default lifetime.
  - The token's `sub` claim is the user's UUID. The email is not embedded in it.
  - Validation checks the signature with our key and the HS256 algorithm only (so `alg: none` is rejected), plus expiry (30 s clock skew), issuer and a UUID-shaped subject.
  - The signing secret comes from `JWT_SECRET`. Startup fails if it is shorter than 32 bytes.
- **Passwords** are stored as BCrypt hashes. They must be 12–72 characters and at most 72 bytes in UTF-8, because BCrypt ignores anything past 72 bytes. Login goes through Spring's `DaoAuthenticationProvider`, which does a dummy hash for unknown emails so timing does not reveal which accounts exist. Wrong-email and wrong-password responses are identical.
- **BOLA prevention:**
  - The owner always comes from the validated token. No endpoint accepts a user id, and unknown JSON fields such as `userId` are rejected.
  - Every read filters by owner in SQL.
  - Another user's transaction id returns the same 404 as a missing one.
- **Input hardening:**
  - Whitelist validation for IBAN, currency, direction, email, UUIDs, sort, page/size, dates and idempotency keys. Descriptions use a character-class whitelist that rejects control characters and NUL bytes.
  - All queries use bound parameters.
  - Jackson rejects numbers sent as strings, enum ordinals, trailing tokens, deep nesting and oversized values.
- **Transport and session:**
  - No HTTP sessions or cookies, so CSRF protection is off. CORS only allows the configured origins.
  - Swagger, the API spec and `/actuator/health` are the only public endpoints besides auth.
- **Logging:**
  - One line per failure: code, status, method, path and exception class. Never bodies, tokens, passwords, emails or IBANs.
  - Exceptions, including third-party ones, are logged as a one-frame summary, never as full stack traces.
  - Every line carries the request id.

## Data and validation rules

| Field | Rules |
|---|---|
| `amount` | Required and `> 0`. At most 15 integer digits. **Decimals may not exceed the currency's minor units** (EUR 2, JPY 0, KWD 3, CLF 4). Amounts are never rounded or truncated. Scientific notation (`1E+3`) is accepted. Storage is `NUMERIC(19,4)`, and responses use the currency's scale (`1250.50`). |
| `currency` | ISO 4217 code that has minor units. Trimmed and upper-cased. Codes without minor units (`XAU`, `XXX`, `XTS`) are unsupported. |
| `counterpartyIban` | All whitespace removed, then upper-cased. Must match `^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$` and pass the ISO 7064 mod-97 checksum. **A valid IBAN does not prove the bank account exists or is active.** |
| `description` | Required, trimmed, 1–255 characters. Unicode letters, marks, digits, punctuation, symbols and spaces are allowed; control characters are not. |
| `direction` | `DEBIT` (money out) or `CREDIT` (money in). |
| `email` | Trimmed and lower-cased, at most 254 characters, unique (`uk_users_email`). |

The database enforces the same rules again with `NOT NULL`, `CHECK` constraints (positive amount, currency/IBAN formats, non-blank description, direction values, lower-case email), the foreign key and the unique constraints. All timestamps are `timestamptz`, stored and returned in UTC with microsecond precision.

**Indexing:** `ix_transactions_user_created (user_id, created_at DESC, id DESC)` matches the history query: `WHERE user_id = ? AND created_at BETWEEN ? AND ? ORDER BY created_at DESC, id DESC`. It covers the filter, the range scan and the full ordering, so no sort step is needed. A test verifies the plan with `EXPLAIN`. Sorting by amount uses the same index for filtering, then sorts the user's rows in that date range.

## Pagination: offset vs keyset

The API uses **offset pagination** (`page`/`size`) with deterministic ordering:

- **Offset:** simple, allows jumping to any page and gives `totalElements`/`totalPages`, which a paginated table needs. The costs are that the database still walks the skipped rows (deep pages get slower) and that pages can shift if new rows arrive between requests. The count query adds a second round trip.
- **Keyset/cursor** (`WHERE (created_at, id) < (:lastCreatedAt, :lastId)`): constant cost at any depth and stable under concurrent inserts. The trade-off is no random page access and no cheap total count.

The page size is capped at 100 and the index already ends in `(created_at, id)`, so offset is the right default. A `cursor` parameter can be added later without schema changes if histories grow very large.

## Resilience and limits

- **Circuit breaker** (Resilience4j, `config/DatabaseCircuitBreakerAspect`):
  - It wraps every service call, *outside* the database transaction.
  - It opens when at least 50% of the last 20 calls (minimum 10) failed **because of the database**, meaning connection, timeout or transaction-infrastructure errors. Validation errors and conflicts never count.
  - While open, requests fail in milliseconds with `503 SERVICE_UNAVAILABLE` and `Retry-After: 30`. After 30 s, 3 trial calls decide whether it closes again.
  - The fallback never fabricates data. In a ledger, an empty history or a fake "accepted" write would be worse than an honest 503.
- **Timeouts:** 3 s to get a connection, 5 s server-side statement timeout, 10 s socket timeout, and a pool of 10 connections.
- **Rate limiting:**
  - 10 requests/min per IP on `/auth/*`, which protects BCrypt CPU and slows brute force.
  - 120 requests/min per user (or per IP when anonymous) on the rest of the API.
  - The limiters live in memory per instance, in a bounded cache. Behind a load balancer, move this to the gateway or Redis.
- **Request limits:** 16 KB body, 8 KB headers, 4 KB JSON strings, nesting depth 10.
- **Container:**
  - The runtime image is JRE-only and runs as a non-root user with a read-only filesystem.
  - Limits: 512 MB memory and 1 CPU. The heap is 60% of the limit, metaspace is capped, and the JVM exits on OOM.
  - Logs go to stdout and are rotated by Docker: 3 × 10 MB per service.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/ledger` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | (required) | Database credentials |
| `DB_POOL_SIZE` | `10` | Hikari pool size |
| `JWT_SECRET` | (required) | HS256 key, at least 32 bytes |
| `JWT_TTL` | `PT1H` | Token lifetime (ISO-8601 duration) |
| `JWT_ISSUER` | `transaction-ledger-app` | `iss` claim |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated frontend origins |
| `RATE_LIMIT_AUTH_PER_MINUTE` / `RATE_LIMIT_API_PER_MINUTE` | `10` / `120` | Rate limits |
| `SERVER_PORT` | `8080` | HTTP port |

Docker Compose reads `.env` (see `.env.example`): `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT`, `BACKEND_PORT`, `JWT_SECRET`, `JWT_TTL`, `CORS_ALLOWED_ORIGINS`.

The `test` profile (`application-test.yml`) uses a test-only secret, and its datasource is always replaced by the Testcontainers database, so tests can never reach a real one. In production, consider `springdoc.api-docs.enabled=false`.

## Next steps

- `GET /transactions/summary`: per-currency totals by direction, as a single `GROUP BY` on the existing index.
- Keyset pagination (`cursor` parameter), CSV export.
- Refresh tokens and logout (token denylist). Today, access tokens are short-lived and cannot be revoked before they expire.
- Distributed rate limiting (gateway or Redis) when running more than one instance.
- Accounts as a separate entity if one user needs several ledgers.
- A jlink-trimmed runtime image to save roughly 100 MB.
- The frontend (Vue 3 + Tailwind CSS 4) and its service in `docker-compose.yml`.
