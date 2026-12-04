# Banking Transaction Processing System

## Prerequisites

- Docker Desktop
- JDK 17+ (23 is fine)
- Maven 3.10+

## Database

Copy `.env.example` to `.env` and set `POSTGRES_PASSWORD`.

```powershell
docker compose up -d
```

First startup loads `db/schema.sql` and `db/seed.sql` (20 customers, 100 accounts). `ACC1001` is ACTIVE with balance 10000. `ACC1094` is CLOSED, `ACC1095` is FROZEN, `ACC1096` to `ACC1100` are INACTIVE.

Those scripts run only when the data volume is empty. To load them again:

```powershell
docker compose down -v
docker compose up -d
```

Connect with the user and database from `.env`:

```powershell
docker compose exec postgres psql -U banking -d banking
```
