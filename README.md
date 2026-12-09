# TraceBack

[![Java](https://img.shields.io/badge/Java-23-007396?logo=openjdk&logoColor=white)](services/traceback-api)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.0-6DB33F?logo=springboot&logoColor=white)](services/traceback-api)
[![FastAPI](https://img.shields.io/badge/FastAPI-Python-009688?logo=fastapi&logoColor=white)](services/ai-service)
[![React](https://img.shields.io/badge/React-TypeScript-61DAFB?logo=react&logoColor=black)](web/dashboard)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)](docker-compose.yml)

TraceBack is a log observability and incident investigation platform that detects service anomalies deterministically and uses AI on demand to explain likely root causes.

## Overview

Modern services emit high volumes of logs, making it slow to separate real incidents from normal traffic noise and trace why an outage started. TraceBack ingests structured application logs, normalizes recurring message patterns, aggregates per-minute metrics, and opens incidents using statistical baselines rather than LLM guesses. When an engineer clicks to investigate an incident, a separate FastAPI service sends redacted evidence to Gemini and stores the structured diagnosis.

## Key Features

- **Authenticated Batch Ingestion:** Accepts validated JSON log batches at `POST /api/v1/logs` with `X-API-Key` SHA-256 verification and per-key rate limiting.
- **Deterministic Log Fingerprinting:** Normalizes dynamic values (UUIDs, timestamps, IPv4s, hex IDs, numbers) into service-scoped SHA-256 `template_hash` values while preserving raw messages.
- **Per-Minute Metrics & Anomaly Detection:** Aggregates traffic, error rates, and p50/p95 latencies into `metrics_minute` and evaluates `ERROR_RATE` and `LATENCY_P95` against rolling baselines.
- **Automated Incident Lifecycle:** Opens incidents after 3 consecutive breaching minutes, freezes baseline statistics, auto-closes after 5 consecutive healthy minutes, and tracks checkpoints for restart catch-up.
- **On-Demand AI Investigation:** Calls Gemini once per incident only on manual user trigger, validates structured JSON output with evidence citations, and caches results in PostgreSQL.
- **Demo Shop Traffic & Failure Simulator:** Spring Boot sample storefront with controllable failure scenarios (`PAYMENT_GATEWAY_TIMEOUT`, `PAYMENT_HTTP_500`, `ELEVATED_PAYMENT_FAILURE_RATE`, `SLOW_CHECKOUT`, `REFUND_FAILURE`).
- **Developer Dashboard:** React + TypeScript interface behind Nginx with HTTP Basic sign-in, incident overview, server-side filtering/pagination, and manual AI investigation controls.

## System Architecture

```text
+--------------------+   POST /api/v1/logs (X-API-Key)   +---------------------+
|  Demo Shop (:8081) | ---------------------------------> | TraceBack API       |
+--------------------+                                    | (:8080)             |
                                                          |                     |
+--------------------+   /api/* (HTTP Basic via Nginx)    | - Ingestion & Parse |
| Dashboard (:3000)  | ---------------------------------> | - Metrics & Detect  |
+--------------------+                                    | - Incidents API     |
                                                          +----------+----------+
                                                                     |
                         +-------------------------------------------+
                         |                                           |
                         v                                           v
               +-------------------+             POST /investigate   +-------------------+
               | PostgreSQL 16     |             (X-AI-Service-Token)| AI Service (:8000)|
               | (:5433)           | <------------------------------ |                   |
               +-------------------+   GET /internal/v1/.../evidence +---------+---------+
                                       (X-Internal-Token)                      |
                                                                               v
                                                                     +-------------------+
                                                                     | Gemini API        |
                                                                     +-------------------+
```

Demo Shop ships batched logs to TraceBack API, which persists events, aggregates minute metrics, and runs deterministic detection against PostgreSQL. The React Dashboard reads incidents through Nginx, and manual investigation requests flow from TraceBack API to the Python AI service, which fetches redacted evidence back from the internal Java API before querying Gemini.

## Tech Stack

| Layer | Technologies |
| --- | --- |
| **Frontend** | React 19, TypeScript, Vite, Lucide Icons, Nginx |
| **Backend** | Java 23, Spring Boot 4.2.0, Maven, Spring WebMVC, Spring Data JPA, Jakarta Validation |
| **AI** | Python 3.12, FastAPI, Uvicorn, httpx, Pydantic, Gemini REST API |
| **Database** | PostgreSQL 16, Flyway Migrations |
| **DevOps & Testing** | Docker, Docker Compose, JUnit 5, MockMvc, pytest, Vitest |

## Project Structure

```text
TRACEBACK/
├── docs/design.md              # Architecture and API specifications
├── services/
│   ├── traceback-api/          # Java ingestion, metrics, detection, incident & internal APIs
│   ├── ai-service/             # Python FastAPI service for single-shot Gemini investigation
│   └── demo-shop/              # Java shopping service with failure scenarios & log shipper
├── web/dashboard/              # React + TypeScript UI and Nginx reverse-proxy container
├── docker-compose.yml          # Local multi-container runtime definition
└── .env.example                # Environment variable template (never commit .env)
```

## Getting Started

**Prerequisites:** Docker Desktop (with Docker Compose) and, for local non-container test runs, Java 23, Python 3.12+, and Node.js.

1. Copy `.env.example` to `.env` and set local credentials (`DASHBOARD_ADMIN_USER`, `DASHBOARD_ADMIN_PASSWORD`, `INTERNAL_API_TOKEN`, `AI_SERVICE_TOKEN`, `TRACEBACK_API_KEY`).
2. Add your Gemini key from Google AI Studio to `GEMINI_API_KEY=` in `.env` (leave blank if only testing ingestion and detection).
3. Build and start all services:

```powershell
docker compose up -d --build
```

4. Provision a SHA-256 hash of `TRACEBACK_API_KEY` in `api_keys` so Demo Shop batches are accepted, then open:
   - **Dashboard:** `http://localhost:3000`
   - **TraceBack API Health:** `http://localhost:8080/actuator/health`
   - **AI Service Health:** `http://localhost:8000/health`
   - **Demo Shop Health:** `http://localhost:8081/health`
5. Stop containers safely without deleting PostgreSQL data: `docker compose down`.

## How It Works

1. **Ingestion & Fingerprinting:** TraceBack API validates batches, checks `X-API-Key`, and assigns a deterministic SHA-256 `template_hash` per `(service, normalized_message)`.
2. **Aggregation:** Every 60 seconds, completed minutes are aggregated into `metrics_minute` (total, failed, 4xx, 5xx, p50, p95).
3. **Deterministic Detection:** `AnomalyDetector` compares 3 consecutive completed minutes against a rolling baseline (`baselineWindowMinutes=60`, `minHistoryMinutes=30`, `minEventsPerMinute=20`). Detection never uses an LLM.
4. **AI Investigation (Advisory Only):** When a user clicks **Run AI Investigation**, Java calls the Python service outside any DB transaction. Python fetches a bounded, redacted evidence packet from `/internal/v1/incidents/{id}/evidence`, sends one prompt to Gemini, validates the JSON schema and citations, and Java caches the result in `analyses`.

## Testing

```powershell
# Java backend unit + PostgreSQL integration tests (requires running postgres container)
cd services\traceback-api; .\mvnw.cmd clean test

# Demo Shop tests
cd services\demo-shop; .\mvnw.cmd clean test

# Python AI service tests (mocked HTTP / Gemini calls)
cd services\ai-service; python -m pytest -v

# Frontend tests and production build
cd web\dashboard; npm test; npm run build
```

## Security

- Plaintext API keys are never stored or logged; `api_keys` stores only lowercase SHA-256 hex digests.
- Internal endpoints (`/internal/v1/**`) and AI endpoints use `X-Internal-Token` and `X-AI-Service-Token` validated with constant-time `MessageDigest.isEqual` / `hmac.compare_digest`.
- Dashboard routes use HTTP Basic auth over Nginx reverse proxy; credentials stay in React memory only and internal tokens never reach the browser.
- Log messages are redacted for bearer tokens, basic auth, URL credentials, and provider API keys before reaching Gemini, and LLM output is treated as untrusted data validated against a strict Pydantic schema.
- All runtime containers run as non-root users, and `.env` is excluded from Git.
