# TraceBack

TraceBack reads application logs, detects problems, and explains the likely cause in plain words.

## Architecture

TraceBack uses a modular architecture across four components:

- `services/traceback-api`: Ingests logs, validates requests, authenticates API keys, and stores events in PostgreSQL.
- `services/demo-shop`: Sample application that generates logs (planned).
- `services/ai-service`: Python FastAPI service for incident investigation and explanation (planned).
- `web/dashboard`: React, TypeScript, and Vite dashboard (planned).

The AI service never reads PostgreSQL directly. It reads data only through the Java internal API.

## Technology stack

- **Backend:** Java 23, Spring Boot 4.2.0, Maven
- **Database:** PostgreSQL 16, Flyway migrations, Spring Data JPA
- **AI Service (planned):** Python 3.11+, FastAPI
- **Dashboard (planned):** React, TypeScript, Vite
- **Local Runtime:** Docker Compose

## Implementation status

**Implemented:**
- PostgreSQL 16 Docker Compose setup and Flyway schema (`api_keys`, `log_events`, `metrics_minute`, `incidents`, `detection_checkpoints`).
- `POST /api/v1/logs` batch log ingestion with Bean Validation and UTC timestamp window checks.
- `X-API-Key` SHA-256 authentication and per-key rate limiting (60 requests per minute).
- Deterministic log fingerprinting (`template_hash` scoped by service).
- Scheduled per-minute metrics aggregation (`metrics_minute`) and deterministic anomaly detection (`ERROR_RATE`, `LATENCY_P95`) with missed-minute catch-up.
- Read-only Incident API (`GET /api/v1/incidents` and `GET /api/v1/incidents/{id}`) with HTTP Basic authentication.
- Generic JSON error responses (`400`, `401`, `404`, `413`, `429`, `500`) without stack traces.
- Unit and integration tests against PostgreSQL.

**Planned:**
- Log redaction and `log_templates` storage.
- Incident feedback, evidence packets, and internal API for AI investigation.
- `demo-shop` log generator, `ai-service`, and `web/dashboard`.

## Prerequisites

- Java 23
- Docker Desktop with Docker Compose

## Local setup

1. Copy `.env.example` to `.env` in the repository root.
2. Replace the placeholder values in `.env` with your local values. Never commit `.env`.
3. Start PostgreSQL:

```cmd
docker compose up -d postgres
```

4. Wait until the container reports `(healthy)`:

```cmd
docker compose ps
```

5. Start `traceback-api`:

```cmd
cd services\traceback-api
.\mvnw.cmd spring-boot:run
```

## Send a sample log batch

> **Note:** Insert a SHA-256 hashed API key into `api_keys` before sending requests. Never log or commit raw keys.

Send an authenticated batch to `POST /api/v1/logs`:

```cmd
curl -X POST http://localhost:8080/api/v1/logs ^
  -H "Content-Type: application/json" ^
  -H "X-API-Key: <your-api-key>" ^
  -d "{\"logs\":[{\"timestamp\":\"2026-12-09T09:00:00Z\",\"service\":\"demo-shop\",\"level\":\"ERROR\",\"message\":\"Timeout calling gateway\",\"httpStatus\":504,\"durationMs\":5000}]}"
```

The API returns HTTP `202` with `{"accepted":1}`.

## Query incidents (Dashboard API)

> **Warning:** HTTP Basic authentication sends credentials on each request. Always use HTTPS in remote deployments.

Log ingestion uses `X-API-Key`. The Dashboard Incident API uses HTTP Basic authentication configured via `DASHBOARD_ADMIN_USER` and `DASHBOARD_ADMIN_PASSWORD` in `.env`.

Endpoints:
- `GET /api/v1/incidents`: Lists incidents sorted by `openedAt` descending. Optional filters: `service`, `status` (`OPEN`, `CLOSED`), `severity` (`WARNING`, `CRITICAL`). Pagination: `page` (default `0`), `size` (default `20`, max `100`).
- `GET /api/v1/incidents/{id}`: Returns one incident by UUID, including `observedValue` from its opening minute.

Example requests:

```cmd
curl -u <admin-user>:<admin-password> "http://localhost:8080/api/v1/incidents?status=open&page=0&size=20"
curl -u <admin-user>:<admin-password> "http://localhost:8080/api/v1/incidents/<incident-uuid>"
```

## Run tests

Ensure the PostgreSQL container is running, then run the Maven test suite:

```cmd
cd services\traceback-api
.\mvnw.cmd clean test
```
