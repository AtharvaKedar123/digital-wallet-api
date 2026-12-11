# Digital Wallet & Payments API

[![CI](https://github.com/AtharvaKedar123/digital-wallet-api/actions/workflows/ci.yml/badge.svg)](https://github.com/AtharvaKedar123/digital-wallet-api/actions/workflows/ci.yml)
![Java 17](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 3.5](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-7-DC382D?logo=redis&logoColor=white)

A REST API for user wallets, peer-to-peer transfers and transaction history. It focuses on the problems real payment systems face: **two payments hitting the same balance at once**, **a client retrying a payment after a timeout**, and **an audit trail that always adds up**.

## Features

- **JWT authentication** with short-lived access tokens (15 min) and refresh tokens (7 days), BCrypt password hashing
- **Wallets**: create, top up, check balance, paginated transaction history
- **Transfers** that run in a single database transaction: debit, credit, transfer record and ledger entries commit together or not at all
- **Optimistic locking** (`@Version`) so concurrent transfers can never overwrite each other's balance updates, with automatic retry on conflict
- **Double-entry ledger**: every transfer writes a DEBIT and a matching CREDIT; the ledger always reconciles with the balances
- **Idempotency keys** cached in Redis and enforced by a unique database constraint, so a retried request never pays twice
- **Per-user rate limiting** with Redis (fails open if Redis is down, so payments keep working)
- **Consistent error responses**, Bean Validation on every request, OpenAPI / Swagger UI docs
- **37 tests** (unit + integration against real PostgreSQL and Redis), **~94% line coverage**, CI on every push

## Architecture

```mermaid
flowchart LR
    C[Client] -->|HTTPS + JWT| F[Security filters<br/>JWT auth · rate limit]
    F --> API[Controllers<br/>Auth · Wallet · Transfer]
    API --> TS[TransferService<br/>idempotency + retry]
    TS --> TE[TransferExecutor<br/>@Transactional]
    API --> WS[WalletService]
    TE --> PG[(PostgreSQL<br/>users · wallets · transfers · ledger)]
    WS --> PG
    TS --> R[(Redis<br/>idempotency keys)]
    F --> R
```

### How a transfer works

```mermaid
sequenceDiagram
    participant C as Client
    participant S as TransferService
    participant R as Redis
    participant E as TransferExecutor
    participant DB as PostgreSQL
    C->>S: POST /api/v1/transfers (Idempotency-Key)
    S->>R: seen this key?
    alt key already used
        R-->>S: transferId
        S-->>C: 200 original transfer (Idempotent-Replayed: true)
    else new key
        S->>E: execute()  [retried up to 5x on version conflict]
        E->>DB: BEGIN
        E->>DB: debit sender, credit receiver
        E->>DB: INSERT transfer + DEBIT and CREDIT ledger entries
        E->>DB: COMMIT (UPDATE ... WHERE version = ?)
        S->>R: remember key → transferId (24h)
        S-->>C: 201 Created
    end
```

## Tech stack

Java 17 · Spring Boot 3.5 · Spring Security · Spring Data JPA / Hibernate · PostgreSQL 16 · Flyway · Redis · JJWT · springdoc-openapi · JUnit 5 · Mockito · Testcontainers · JaCoCo · Docker · GitHub Actions

## Run it

**With Docker (easiest):**

```bash
git clone https://github.com/AtharvaKedar123/digital-wallet-api.git
cd digital-wallet-api
docker compose up --build
```

**From your IDE:** start only the databases with `docker compose up -d postgres redis`, then run `DigitalWalletApplication`.

Then open Swagger UI at **http://localhost:8080/swagger-ui.html**.

## Try the API

```bash
# 1. Register two users (each call returns an accessToken)
curl -X POST localhost:8080/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"asha@example.com","password":"s3cure-pass","fullName":"Asha"}'

# 2. Create a wallet and add money
curl -X POST localhost:8080/api/v1/wallets -H "Authorization: Bearer $TOKEN"
curl -X POST localhost:8080/api/v1/wallets/me/top-up -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"amount":1000.00}'

# 3. Send money (send the same Idempotency-Key again and you get the same transfer back, not a second payment)
curl -i -X POST localhost:8080/api/v1/transfers -H "Authorization: Bearer $TOKEN" \
  -H 'Idempotency-Key: 7c1f2e9a-demo-0001' -H 'Content-Type: application/json' \
  -d '{"toWalletId":2,"amount":250.00,"note":"Dinner"}'
```

| Method | Path | What it does |
| --- | --- | --- |
| POST | `/api/v1/auth/register` | Create an account, returns tokens |
| POST | `/api/v1/auth/login` | Log in, returns tokens |
| POST | `/api/v1/auth/refresh` | New tokens from a refresh token |
| POST | `/api/v1/wallets` | Create my wallet |
| GET | `/api/v1/wallets/me` | My balance |
| POST | `/api/v1/wallets/me/top-up` | Add money |
| GET | `/api/v1/wallets/me/transactions` | My ledger, newest first (`page`, `size`) |
| POST | `/api/v1/transfers` | Send money (needs `Idempotency-Key`) |
| GET | `/api/v1/transfers/{id}` | One of my transfers |

Errors always look like this:

```json
{ "status": 422, "error": "Unprocessable Entity", "message": "Insufficient funds: balance is 750.00 INR", "path": "/api/v1/transfers" }
```

## Tests

```bash
mvn verify        # needs Docker for Testcontainers; coverage report in target/site/jacoco/index.html
```

| Test | What it proves |
| --- | --- |
| `ConcurrentTransferIntegrationTest` | 40 simultaneous transfers from one wallet never create or lose money; the ledger reconciles exactly. The same key sent 10 times in parallel pays once. |
| `TransferIntegrationTest` | Full flow over HTTP: money moves, retries are replayed, overdrafts return 422, bad input returns 400/404 |
| `AuthIntegrationTest` | Register, login, refresh, 401 without a token, refresh token can't call the API |
| `RateLimitIntegrationTest` | Requests over the per-minute limit get 429 with `Retry-After`, per user |
| `TransferServiceTest` | Retry on optimistic-lock conflict, give up after max attempts, idempotent replay from Redis or DB |
| `TransferExecutorTest` | Ledger entries written correctly; nothing written when funds are insufficient |

If PostgreSQL and Redis are already running locally, `USE_LOCAL_SERVICES=true mvn verify` uses them instead of Testcontainers.

## Design decisions

- **Optimistic over pessimistic locking.** Most transfers don't collide, so we avoid holding row locks; when they do, the loser retries with fresh data. Pessimistic `SELECT ... FOR UPDATE` would be the better choice if one wallet were extremely hot.
- **Retry loop outside the transaction.** `@Transactional` works through a Spring proxy, so `TransferService` calls a separate `TransferExecutor` bean. Each retry gets a brand-new transaction instead of reusing a failed one.
- **Two layers of idempotency.** Redis answers retries fast; the `UNIQUE (created_by, idempotency_key)` constraint guarantees correctness even if Redis is down or two identical requests arrive at the same instant.
- **Ledger, not just a balance.** Balances are derived state; the append-only ledger explains every change and can be reconciled at any time.
- **Money as `BigDecimal` and `NUMERIC(19,2)`**, never `double`.

## What I learned

- Lost updates are easy to create and hard to see; a concurrency test is the only way to be sure they can't happen.
- `@Transactional` self-invocation silently does nothing, which is why the transaction lives in its own bean.
- Idempotency needs a database guarantee, not just a cache.

## Author

**Atharva Kedar** · [Portfolio](https://atharvakedar123.github.io/) · [LinkedIn](https://www.linkedin.com/in/atharva-k-963439259/)
