-- Users who can log in
CREATE TABLE users (
    id            BIGSERIAL    PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- One wallet per user. "version" drives JPA optimistic locking.
CREATE TABLE wallets (
    id         BIGSERIAL     PRIMARY KEY,
    user_id    BIGINT        NOT NULL UNIQUE REFERENCES users (id),
    currency   VARCHAR(3)    NOT NULL DEFAULT 'INR',
    balance    NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (balance >= 0),
    version    BIGINT        NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);

-- Completed transfers. The unique key stops the same payment being made twice.
CREATE TABLE transfers (
    id              BIGSERIAL     PRIMARY KEY,
    from_wallet_id  BIGINT        NOT NULL REFERENCES wallets (id),
    to_wallet_id    BIGINT        NOT NULL REFERENCES wallets (id),
    amount          NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    note            VARCHAR(140),
    status          VARCHAR(20)   NOT NULL,
    idempotency_key VARCHAR(64)   NOT NULL,
    created_by      BIGINT        NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_transfers_idempotency UNIQUE (created_by, idempotency_key),
    CONSTRAINT chk_transfers_distinct_wallets CHECK (from_wallet_id <> to_wallet_id)
);

-- Double-entry ledger: append-only, one row per balance change.
CREATE TABLE ledger_entries (
    id            BIGSERIAL     PRIMARY KEY,
    wallet_id     BIGINT        NOT NULL REFERENCES wallets (id),
    transfer_id   BIGINT        REFERENCES transfers (id),
    type          VARCHAR(10)   NOT NULL CHECK (type IN ('DEBIT', 'CREDIT')),
    amount        NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    balance_after NUMERIC(19,2) NOT NULL,
    description   VARCHAR(140)  NOT NULL,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE INDEX idx_ledger_wallet_created ON ledger_entries (wallet_id, created_at DESC, id DESC);
CREATE INDEX idx_transfers_from_wallet ON transfers (from_wallet_id);
CREATE INDEX idx_transfers_to_wallet ON transfers (to_wallet_id);
