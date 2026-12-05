-- banking transaction system - schema (PostgreSQL 16)

CREATE TABLE customer (
  customer_id BIGSERIAL PRIMARY KEY,
  name        VARCHAR(100) NOT NULL,
  email       VARCHAR(150) UNIQUE,
  phone       VARCHAR(20),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE account (
  account_id  VARCHAR(20) PRIMARY KEY,
  customer_id BIGINT NOT NULL REFERENCES customer(customer_id),
  balance     NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (balance >= 0),
  status      VARCHAR(10) NOT NULL DEFAULT 'ACTIVE'
              CHECK (status IN ('ACTIVE','INACTIVE','FROZEN','CLOSED')),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE app_user (
  user_id       BIGSERIAL PRIMARY KEY,
  username      VARCHAR(50) NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,  
  role          VARCHAR(10) NOT NULL CHECK (role IN ('CUSTOMER','ADMIN')),
  customer_id   BIGINT REFERENCES customer(customer_id),
  enabled       BOOLEAN NOT NULL DEFAULT true,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK ((role = 'CUSTOMER') = (customer_id IS NOT NULL))
);

CREATE TABLE transactions (
  transaction_id      VARCHAR(40) PRIMARY KEY,   
  type                VARCHAR(12) NOT NULL CHECK (type IN ('DEPOSIT','WITHDRAWAL','TRANSFER')),
  channel             VARCHAR(10) NOT NULL CHECK (channel IN ('ATM','INTERNET','MOBILE','BRANCH')),
  source_account      VARCHAR(20),
  destination_account VARCHAR(20),
  amount              NUMERIC(19,2),
  status              VARCHAR(10) NOT NULL
                      CHECK (status IN ('PROCESSING','SUCCESS','FAILED','REJECTED')),
  reason_code         VARCHAR(40),
  initiated_by        BIGINT REFERENCES app_user(user_id),  
  created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
  completed_at        TIMESTAMPTZ,
  CONSTRAINT ck_success_shape CHECK (status <> 'SUCCESS' OR (
    amount IS NOT NULL AND amount > 0 AND (
      (type = 'DEPOSIT'    AND source_account IS NULL AND destination_account IS NOT NULL) OR
      (type = 'WITHDRAWAL' AND source_account IS NOT NULL AND destination_account IS NULL) OR
      (type = 'TRANSFER'   AND source_account IS NOT NULL AND destination_account IS NOT NULL
                           AND source_account <> destination_account)))),
  CONSTRAINT ck_reason CHECK (status IN ('SUCCESS','PROCESSING') OR reason_code IS NOT NULL)
);

CREATE TABLE transaction_audit (
  audit_id       BIGSERIAL PRIMARY KEY,
  transaction_id VARCHAR(40) NOT NULL REFERENCES transactions(transaction_id),
  event_type     VARCHAR(30) NOT NULL,  
  outcome        VARCHAR(10) NOT NULL,
  thread_name    VARCHAR(80),
  duration_ms    INTEGER,
  details        VARCHAR(500),
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE failed_transaction (
  failed_id      BIGSERIAL PRIMARY KEY,
  transaction_id VARCHAR(40) NOT NULL UNIQUE REFERENCES transactions(transaction_id),
  error_category VARCHAR(30) NOT NULL,  
  reason_code    VARCHAR(40) NOT NULL,
  reason_message VARCHAR(300),
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ix_account_customer  ON account (customer_id);
CREATE INDEX ix_txn_source        ON transactions (source_account);
CREATE INDEX ix_txn_destination   ON transactions (destination_account);
CREATE INDEX ix_txn_type_created  ON transactions (type, created_at);
CREATE INDEX ix_failed_reason     ON failed_transaction (reason_code);
CREATE INDEX ix_audit_txn         ON transaction_audit (transaction_id);
