# Banking Transaction Processing System

A Java and PostgreSQL application for processing basic bank transactions. It supports deposits, withdrawals, and transfers, with transaction records and persisted audit outcomes.

Status: **Day 2** - concurrency-safe deposits, withdrawals, and transfers with ordered row locking, idempotent claims, committed rejections, failed transaction recording, deadlock retries, and persisted audit events. REST and JWT authentication are planned for Day 3.

## implementation

- Java 17, Spring Boot 3, PostgreSQL 16, and JDBC.
- Customer and account records with account status and non-negative, two-decimal balances.
- Deposit, withdrawal, and transfer operations using `BigDecimal` and database transactions.
- Validation for transaction shape, amount, account status, account existence, and available funds.
- Transaction IDs are unique. Reusing an ID returns the stored outcome and records a duplicate audit event.
- Business-rule rejections are stored with a reason; audit events are stored separately from application logs.
- A command-line demo exercises successful operations, rejections, and a repeated transaction ID.


## Technology

- Java 17+
- Spring Boot 3
- PostgreSQL 16
- Spring JDBC
- Maven
- JUnit 5 and Testcontainers for database integration tests

## Run locally

You need JDK 17 or newer, Maven 3.9 or newer, and Docker.

Create a local environment file and set a PostgreSQL password:

```powershell
Copy-Item .env.example .env
```

Start PostgreSQL:

```powershell
docker compose up -d
```

On its first start with an empty data volume, PostgreSQL loads `db/schema.sql` and `db/seed.sql`.

To recreate the sample database, remove the existing volume and start again. This deletes the database data:

```powershell
docker compose down -v
docker compose up -d
```

Set the connection variables using the values from `.env`, then run the demo:

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/<POSTGRES_DB>"
$env:DB_USER = "<POSTGRES_USER>"
$env:DB_PASSWORD = "<POSTGRES_PASSWORD>"
Set-Location backend
mvn spring-boot:run "-Dspring-boot.run.profiles=demo"
```

The demo changes sample account balances and adds transaction and audit records each time it runs.

## Run tests

```powershell
Set-Location backend
mvn test
```

Integration tests use Testcontainers and require Docker. They load the same schema file used by Docker Compose. Alternatively, set `TEST_DB_URL`, `TEST_DB_USER`, and `TEST_DB_PASSWORD` to use a disposable PostgreSQL database; the integration tests clear tables in that database.

### Prove the concurrency tests can fail (T14)

In `AccountRepository.findByIdForUpdate`, temporarily remove `+ " FOR UPDATE"`, run `mvn test`, and confirm `ConcurrentWithdrawalIT` fails. Restore the line afterward. Likewise, removing `.sorted()` from `TransactionService.transfer` should make `TransferDeadlockIT` fail.

## Repository layout

```text
db/        PostgreSQL schema and development seed data
backend/   Spring Boot application, domain model, repositories, services, and tests
```
