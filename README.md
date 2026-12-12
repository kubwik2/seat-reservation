# Train Seat Reservation Engine

[![CI](https://github.com/kubwik2/seat-reservation/actions/workflows/ci.yml/badge.svg)](https://github.com/kubwik2/seat-reservation/actions/workflows/ci.yml)

A concurrency-safe, segment-based train seat reservation backend built with **Java 25, Spring Boot 4, Spring `JdbcClient`, and PostgreSQL**.

Instead of relying on in-memory locks or broad table locks, the engine enforces non-overlapping seat bookings directly inside PostgreSQL using `int4range` exclusion constraints (`EXCLUDE USING gist`), timed holds (`HELD` → `CONFIRMED` / `EXPIRED`), and idempotent writes (`Idempotency-Key`).

---

## Key Features

- **Segment-Based Booking Without Overlaps:** A single seat can be booked by different passengers on non-overlapping route segments (e.g., stops `[1, 3)` and `[3, 5)`), while any partial or full overlap (`[2, 4)`) is rejected atomically at the database level with `409 Conflict`.
- **Timed Seat Holds (TTL):** New bookings start in `HELD` status with an expiration timestamp (`expires_at`). Confirmation enforces `expires_at > NOW()` atomically in SQL; a scheduled background job marks overdue holds as `EXPIRED`, immediately releasing seats from active partial indexes.
- **Idempotent Writes (`Idempotency-Key`):** Safe retries on network timeouts return `200 OK` with the original reservation ID instead of booking a second seat. Reusing a key with different booking parameters is rejected with `422 Unprocessable Content`.
- **Raw SQL & Schema-First Design:** No ORM/Hibernate magic — explicit SQL via Spring `JdbcClient`, versioned Flyway migrations (`V1`–`V7`), composite foreign keys enforcing route/train/seat consistency, and RFC 7807 `ProblemDetail` error responses.
- **Verified Under Concurrency & Scale:** Integration and Virtual Threads race-condition tests run against real PostgreSQL via Testcontainers, backed by reproducible `EXPLAIN (ANALYZE, BUFFERS)` benchmarks on ~351k rows.

---

## Reservation Lifecycle

Only `HELD` and `CONFIRMED` rows are indexed by the partial GiST exclusion constraint and the partial availability covering index. Once a booking transitions to `CANCELLED` or `EXPIRED`, the seat segment is immediately available again while full history remains in the table.

```mermaid
stateDiagram-v2
    [*] --> HELD : POST /api/reservations (201 Created)
    HELD --> CONFIRMED : POST /api/reservations/{id}/confirm (before expires_at)
    HELD --> CANCELLED : DELETE /api/reservations/{id}
    HELD --> EXPIRED : Expiration job (expires_at <= NOW())
    CONFIRMED --> CANCELLED : DELETE /api/reservations/{id}

    note right of HELD
        Occupies partial GiST & covering indexes
    end note
    note right of EXPIRED
        Excluded from active partial indexes
    end note
```

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language & Runtime | Java 25 (Virtual Threads for concurrency testing) |
| Framework | Spring Boot 4.2, Spring Web MVC, Spring Validation |
| Data Access | Spring `JdbcClient` (no JPA/Hibernate) |
| Database & Migrations | PostgreSQL 17 (`btree_gist`), Flyway (`V1`–`V7`) |
| API Docs | Springdoc OpenAPI / Swagger UI |
| Testing & CI | JUnit 5, Testcontainers (`@ServiceConnection`), GitHub Actions |

---

## API Endpoints

> Interactive documentation is available at `/swagger-ui.html` when running locally.

| Method | Endpoint | Description | Key Status Codes |
|---|---|---|---|
| `GET` | `/api/trips?fromCode=&toCode=` | Search scheduled trips by origin and destination station codes | `200 OK` |
| `GET` | `/api/trips/{tripId}/seats/available?fromStop=&toStop=` | List seats free across `[fromStop, toStop)` | `200 OK`, `400`, `404` |
| `POST` | `/api/reservations` | Create a timed `HELD` reservation (supports optional `Idempotency-Key` header) | `201 Created`, `200 OK` (replay), `409 Conflict`, `422` |
| `GET` | `/api/reservations/{id}` | Retrieve reservation details and current status | `200 OK`, `404` |
| `POST` | `/api/reservations/{id}/confirm` | Confirm an active, non-expired `HELD` reservation | `200 OK`, `404`, `409 Conflict` |
| `DELETE` | `/api/reservations/{id}` | Cancel an active reservation and free the seat segment | `200 OK`, `404`, `409` |

---

## Database Design & Indexing Strategy

Schema evolution is managed via Flyway (`src/main/resources/db/migration/`):

- **`V1`–`V2` (Core Schema & Seed):** Composite foreign keys (`(trip_id, route_id, train_id)`, `(seat_id, train_id)`, `(route_id, start_stop/end_stop)`) guarantee that a reservation can never reference a seat from another train or a stop outside the trip's route. Includes partial index `idx_reservations_held_expires` on `(expires_at) WHERE status = 'HELD'`.
- **`V3` (Overlap Prevention):** Generated stored column `segment int4range` (`[start_stop, end_stop)`) combined with a partial GiST exclusion constraint:
  ```sql
  EXCLUDE USING gist (trip_id WITH =, seat_id WITH =, segment WITH &&)
  WHERE (status IN ('HELD', 'CONFIRMED'))
  ```
- **`V5` (Idempotency):** Nullable `idempotency_key VARCHAR(128)` with partial unique index `uq_reservations_idempotency_key` (`WHERE idempotency_key IS NOT NULL`). `INSERT ... ON CONFLICT DO NOTHING RETURNING` handles sequential retries, while concurrent identical retries that collide on GiST (`23P01`) safely fall back to lookup by key outside an enclosing transaction (preventing PostgreSQL `25P02` aborted-transaction errors).
- **`V6`–`V7` (Benchmark-Driven Optimization):** Dropped duplicate hold-expiration index (`V6`) and added a partial covering B-tree index `idx_reservations_active_trip_seat` on `(trip_id, seat_id) INCLUDE (segment) WHERE status IN ('HELD', 'CONFIRMED')` (`V7`) to eliminate full table scans during trip-wide availability queries.

---

## Concurrency & Integration Testing

All tests run against a real PostgreSQL container via Testcontainers (Singleton Container + `@ServiceConnection`):

- **Business & lifecycle tests (`ReservationIntegrationTest`):** Adjacent segments (`[1, 3)` + `[3, 5)`), overlapping rejection (`409`), cancellation & rebooking, deterministic hold expiration (both pre-job confirmation rejection and post-job seat release), and `Idempotency-Key` replay (`200`) / payload mismatch (`422`).
- **100 Virtual Threads contention test (`ReservationConcurrencyTest`):** Synchronizes 100 Virtual Threads via `CountDownLatch` to simultaneously book overlapping segments (`[1, 3)` and `[2, 4)`) on the same seat. Verified result: **`1 × 201 Created`**, **`99 × 409 Conflict`**, and exactly **1 active row** in PostgreSQL.
- **Concurrent idempotency race test:** Fires 20 simultaneous identical requests with the same `Idempotency-Key`. Verified result: **`1 × 201 Created`**, **`19 × 200 OK`**, all returning the exact same reservation UUID.

---

## Performance Benchmarks (~351k Rows)

Benchmarked locally against PostgreSQL 17 using [`scripts/benchmark.sql`](scripts/benchmark.sql) with **351,000 synthetic reservations** (250k `CONFIRMED` including 50k with idempotency keys, 100k `EXPIRED`/`CANCELLED`, 1k `HELD`), measured with `EXPLAIN (ANALYZE, BUFFERS)` on warm cache.

### Before vs. After `V7` Covering Index

Initial benchmarking revealed that PostgreSQL ignored the GiST exclusion index for trip-wide availability lookups and fell back to a `Parallel Seq Scan` across all 351k rows. Adding the partial covering B-tree index (`V7`) turned this into an `Index Only Scan`:

| Query | Before (`V6`) | After (`V7`) | Impact |
|---|---|---|---|
| `findAvailableSeats` | `17.336 ms` · `6,644` buffers (`Parallel Seq Scan`) | **`0.157 ms`** · **`11`** buffers (`Index Only Scan`) | **~110× faster**, **604× fewer buffers** |
| `insertHeld` (GiST + 4× FK + `ON CONFLICT`) | `0.284 ms` · `23` buffers | **`0.287 ms`** · **`25`** buffers | Negligible write overhead (`+2` buffers) |
| `expireOverdueHolds` (idle cycle) | `0.045 ms` · `1` buffer | **`0.026 ms`** · **`1`** buffer (`Index Scan`) | Constant-time scan over `HELD` only |

### Storage Footprint (`reservations` at ~351k Rows)

Partial indexes keep historical rows out of hot indexes:

| Object | Type | Size | Scope |
|---|---|---|---|
| `reservations` | Table | `51 MB` | All 351k rows |
| `no_overlapping_active_reservations` | Partial GiST | `24 MB` | Active (`HELD`, `CONFIRMED`) |
| `reservations_pkey` | B-tree | `14 MB` | All 351k UUIDs |
| `idx_reservations_active_trip_seat` | Partial Covering B-tree | `12 MB` | Active (`HELD`, `CONFIRMED`) |
| `uq_reservations_idempotency_key` | Partial Unique B-tree | `2.6 MB` | Non-null keys (50k) |
| `idx_reservations_held_expires` | Partial B-tree | `16 kB` | `HELD` rows only |

---

## Running Locally

### Prerequisites
- Java 25
- Docker & Docker Compose

### Start PostgreSQL & Application
```bash
docker compose up -d
./mvnw spring-boot:run
```
*(On Windows PowerShell use `.\mvnw.cmd spring-boot:run`.)*

Once running, open Swagger UI at **`http://localhost:8080/swagger-ui.html`**.

### Run Tests
```bash
./mvnw test
```
*(Requires Docker running for Testcontainers; does not require `docker compose up`.)*

### Reproduce Benchmarks
1. Start a fresh PostgreSQL instance, let Flyway apply `V1`–`V7`, then stop the Spring Boot application.
2. Execute [`scripts/benchmark.sql`](scripts/benchmark.sql) section by section in `psql` or your SQL IDE.
3. Clean up the synthetic dataset afterward with `docker compose down -v`.