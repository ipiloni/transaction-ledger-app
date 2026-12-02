-- Transaction ledger schema (PostgreSQL). Idempotent: safe to run on every startup.
-- Hibernate runs with ddl-auto=validate; this file is the single source of truth.

CREATE TABLE IF NOT EXISTS users (
    id            UUID         PRIMARY KEY,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT ck_users_full_name_not_blank CHECK (btrim(full_name) <> '')
);

CREATE TABLE IF NOT EXISTS transactions (
    id                UUID          PRIMARY KEY,
    user_id           UUID          NOT NULL,
    direction         VARCHAR(6)    NOT NULL,
    amount            NUMERIC(19,4) NOT NULL,
    currency          CHAR(3)       NOT NULL,
    description       VARCHAR(255)  NOT NULL,
    counterparty_iban VARCHAR(34)   NOT NULL,
    counterparty_name VARCHAR(100),
    idempotency_key   VARCHAR(64),
    request_hash      CHAR(64),
    created_at        TIMESTAMPTZ   NOT NULL,
    CONSTRAINT fk_transactions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_transactions_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_transactions_currency_format CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_transactions_description_not_blank CHECK (btrim(description) <> ''),
    CONSTRAINT ck_transactions_iban_format CHECK (counterparty_iban ~ '^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$'),
    CONSTRAINT ck_transactions_idempotency_pair CHECK ((idempotency_key IS NULL) = (request_hash IS NULL))
);

-- History query: WHERE user_id = ? AND created_at BETWEEN ? AND ? ORDER BY created_at DESC, id DESC.
-- Covers the owner filter, the range scan and the full ordering (including the tiebreaker),
-- and is also the index a future keyset-pagination query would use. INCLUDE (direction) lets the page
-- count of a received/sent filter run as an index-only scan instead of reading the table.
CREATE INDEX IF NOT EXISTS ix_transactions_user_created
    ON transactions (user_id, created_at DESC, id DESC) INCLUDE (direction);

-- The amount as it moves the balance: positive when received, negative when sent. Derived by the
-- database, so it can never disagree with direction and amount. Added with ALTER so that databases
-- created before it get it on the next start.
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS signed_amount NUMERIC(19,4)
    GENERATED ALWAYS AS (CASE WHEN direction = 'CREDIT' THEN amount ELSE -amount END) STORED;

-- Order by amount has no index of its own: it sorts the owner's rows in the range found through
-- ix_transactions_user_created. Measured with 200,000 rows for one user: about 70 ms per page, the same
-- order as the page count, and an index could only serve one of the two directions. Dropped from
-- databases created before this decision.
-- ponytail: sort cost grows with one user's history. Add (user_id, currency, signed_amount DESC, created_at DESC, id DESC) if single accounts reach that size.
DROP INDEX IF EXISTS ix_transactions_user_currency_signed;

-- One idempotency key per user; keys of different users never collide.
CREATE UNIQUE INDEX IF NOT EXISTS ux_transactions_user_idempotency_key
    ON transactions (user_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

-- Payees a user saved to record transactions with them faster. One entry per IBAN per user.
CREATE TABLE IF NOT EXISTS recipients (
    id         UUID         PRIMARY KEY,
    user_id    UUID         NOT NULL,
    name       VARCHAR(100) NOT NULL,
    iban       VARCHAR(34)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_recipients_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uk_recipients_user_iban UNIQUE (user_id, iban),
    CONSTRAINT ck_recipients_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_recipients_iban_format CHECK (iban ~ '^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$')
);

-- The recipients list is always read per owner, sorted by name.
CREATE INDEX IF NOT EXISTS ix_recipients_user_name ON recipients (user_id, name);
