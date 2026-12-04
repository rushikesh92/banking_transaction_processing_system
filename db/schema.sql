-- Banking Transaction System - schema (PostgreSQL 16)

CREATE TABLE customer (
    customer_id BIGSERIAL    PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    email       VARCHAR(150),
    phone       VARCHAR(20),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_customer_email UNIQUE (email)
);

CREATE TABLE account (
    account_id  VARCHAR(20)   PRIMARY KEY,                
    customer_id BIGINT        NOT NULL REFERENCES customer (customer_id),
    balance     NUMERIC(19,2) NOT NULL DEFAULT 0,
    status      VARCHAR(10)   NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_account_balance CHECK (balance >= 0),
    CONSTRAINT chk_account_status  CHECK (status IN ('ACTIVE', 'INACTIVE', 'FROZEN', 'CLOSED'))
);

CREATE TABLE transactions (
    transaction_id      VARCHAR(40)   PRIMARY KEY,           
    type                VARCHAR(12)   NOT NULL,
    channel             VARCHAR(10),
    source_account      VARCHAR(20),
    destination_account VARCHAR(20),
    amount              NUMERIC(19,2),
    status              VARCHAR(10)   NOT NULL,
    reason_code         VARCHAR(40),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    completed_at        TIMESTAMPTZ,
    CONSTRAINT chk_txn_type    CHECK (type    IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),
    CONSTRAINT chk_txn_channel CHECK (channel IS NULL OR channel IN ('ATM', 'INTERNET', 'MOBILE', 'BRANCH')),
    CONSTRAINT chk_txn_status  CHECK (status  IN ('PROCESSING', 'SUCCESS', 'FAILED', 'REJECTED')),
    CONSTRAINT chk_txn_amount CHECK (
        status = 'REJECTED' OR (amount IS NOT NULL AND amount > 0)
    ),
    CONSTRAINT chk_txn_accounts CHECK (
        status = 'REJECTED' OR (
            (type = 'DEPOSIT'    AND source_account IS NULL     AND destination_account IS NOT NULL) OR
            (type = 'WITHDRAWAL' AND source_account IS NOT NULL AND destination_account IS NULL)     OR
            (type = 'TRANSFER'   AND source_account IS NOT NULL AND destination_account IS NOT NULL
                                 AND source_account <> destination_account)
        )
    ),
    CONSTRAINT chk_txn_reason CHECK (
        status NOT IN ('REJECTED', 'FAILED') OR reason_code IS NOT NULL
    )
);


CREATE TABLE transaction_audit (
    audit_id       BIGSERIAL    PRIMARY KEY,
    transaction_id VARCHAR(40)  NOT NULL REFERENCES transactions (transaction_id),
    event_type     VARCHAR(30)  NOT NULL,
    outcome        VARCHAR(10)  NOT NULL,
    thread_name    VARCHAR(100),
    duration_ms    BIGINT,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    details        VARCHAR(500)
);

-- One row per REJECTED or FAILED transaction (so report 2 sees both).
CREATE TABLE failed_transaction (
    failed_id      BIGSERIAL    PRIMARY KEY,
    transaction_id VARCHAR(40)  NOT NULL REFERENCES transactions (transaction_id),
    error_category VARCHAR(20)  NOT NULL,
    reason_code    VARCHAR(40)  NOT NULL,
    reason_message VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_failed_txn UNIQUE (transaction_id),
    CONSTRAINT chk_failed_category CHECK (error_category IN ('VALIDATION', 'BUSINESS_RULE', 'TECHNICAL'))
);


CREATE INDEX idx_account_customer       ON account (customer_id);                 -- customer-history join
CREATE INDEX idx_txn_source_account     ON transactions (source_account);         -- per-account history, volume reports
CREATE INDEX idx_txn_destination_account ON transactions (destination_account);   -- per-account history, volume reports
CREATE INDEX idx_txn_type_created       ON transactions (type, created_at);       -- daily-by-type report
CREATE INDEX idx_failed_reason          ON failed_transaction (reason_code);      -- failures grouped by reason