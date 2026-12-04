# Banking Transaction Processing System

## Start PostgreSQL

Prerequisite: Docker Desktop.

Copy `.env.example` to `.env`, then set the database name, user, and password. PostgreSQL is exposed on host port `5432` by default.

```powershell
Copy-Item .env.example .env
docker compose up -d
```

On first startup with an empty volume, Compose loads `db/schema.sql` and `db/seed.sql`. The seed creates 20 customers and 100 accounts; `ACC1001` starts active with a balance of `51000.00`.

Connect using the values configured in the container:

```powershell
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

In `psql`, verify the seed:

```sql
SELECT count(*) FROM customer;
SELECT count(*) FROM account;
SELECT account_id, balance, status FROM account WHERE account_id = 'ACC1001';
```

The schema and seed scripts run only when the `pgdata` volume is empty.
