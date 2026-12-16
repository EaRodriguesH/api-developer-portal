# API Developer Portal

[English](#english) | [Português](#português)

---

## English

Full-stack API Developer Portal built with **Java 21**, **Spring Boot 3.5**, **PostgreSQL 16**, **Redis 7**, **Flyway**, **OpenAPI 3**, and **Angular 21**.

It manages developer applications, API key issuance and rotation with grace periods, distributed rate limiting and monthly quotas backed by an atomic Redis Lua script, usage metering, and HMAC-SHA256 signed webhooks with exponential backoff retries and dead-letter requeue.

### Key Capabilities

- **API Key Lifecycle**: Cryptographically random keys (`dp_live_...`), stored only as SHA-256 hashes (plaintext shown once at creation/rotation), zero-downtime key rotation with configurable grace window, and instant revocation.
- **Distributed Rate Limit & Monthly Quota**: Atomic Redis Lua script enforces both per-minute rate limits and monthly quotas across instances, returning `X-RateLimit-Limit`, `X-RateLimit-Remaining`, `X-Quota-Limit`, and `X-Quota-Used` headers (and `429 Too Many Requests` with `Retry-After` when exceeded).
- **Usage Metering**: Records every gateway call with status code, latency, endpoint, and API key attribution, aggregated per application and per key.
- **Signed Webhooks with Retry & DLQ**: Outbound deliveries signed with `X-Portal-Signature` (`sha256=<hmac>`) and `X-Portal-Timestamp`, exponential backoff retries, HTTP I/O executed outside DB transactions, SSRF protection blocking private/loopback addresses by default, and manual dead-letter requeue.
- **Admin Security**: Default-deny `X-Admin-Key` filter with constant-time comparison and path traversal / URL encoding normalization (`UrlPathHelper`).
- **Angular 21 Portal**: Manage apps, issue/rotate/revoke keys, simulate metered gateway calls, inspect usage metrics, register webhook endpoints, and monitor/requeue deliveries.

### Architecture

```text
Angular 21 UI (Nginx :4296)
        │
        ▼ /api/*
Spring Boot 3.5 API (:8080)
  ├── AdminAuthFilter (X-Admin-Key, default-deny)
  ├── GatewayController (X-Api-Key metered calls)
  ├── RedisQuotaRateLimiter (atomic Lua script) ──► Redis 7
  ├── DeveloperPortalService (JPA + Flyway)     ──► PostgreSQL 16
  └── WebhookDispatcherService (HMAC-SHA256 + retry/DLQ)
```

### Quick Start (Docker Compose)

1. Copy `.env.example` to `.env` and set strong values for `POSTGRES_PASSWORD` and `APP_ADMIN_KEY`:

```powershell
Copy-Item .env.example .env
```

2. Start all services:

```powershell
docker compose up -d --build
```

3. Open the portal at `http://localhost:4296` and OpenAPI UI at `http://localhost:4296/api/v1/apps` (or backend directly via Swagger UI when exposed).

### Running Tests Locally

**Backend (unit & API slice tests, offline with H2 + in-memory limiter):**

```powershell
cd backend
.\mvnw.cmd -B clean verify
```

**Backend integration test (real PostgreSQL 16 + Redis 7):**

```powershell
docker run -d --name devportal-pg -e POSTGRES_DB=devportal_it -e POSTGRES_USER=devportal -e POSTGRES_PASSWORD=devportal_it_password -p 127.0.0.1:5450:5432 postgres:16-alpine
docker run -d --name devportal-redis -p 127.0.0.1:6381:6379 redis:7-alpine

$env:SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:5450/devportal_it"
$env:SPRING_DATASOURCE_USERNAME="devportal"
$env:SPRING_DATASOURCE_PASSWORD="devportal_it_password"
$env:SPRING_DATA_REDIS_HOST="127.0.0.1"
$env:SPRING_DATA_REDIS_PORT="6381"
.\mvnw.cmd -B test -Dtest=DeveloperPortalRedisPostgresIT

docker rm -f devportal-pg devportal-redis
```

**Frontend (Angular 21 + Vitest):**

```powershell
cd frontend
npm ci
npm test
npm run build
```

### Main Endpoints

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/api/v1/apps` | `X-Admin-Key` | Create developer application with rate/quota limits |
| `GET` | `/api/v1/apps` | `X-Admin-Key` | List developer applications |
| `POST` | `/api/v1/apps/{id}/keys` | `X-Admin-Key` | Issue new API key (plaintext returned once) |
| `POST` | `/api/v1/apps/{id}/keys/{keyId}/rotate` | `X-Admin-Key` | Rotate API key with grace period |
| `DELETE` | `/api/v1/apps/{id}/keys/{keyId}` | `X-Admin-Key` | Revoke API key immediately |
| `GET` | `/api/v1/apps/{id}/usage` | `X-Admin-Key` | Usage summary (total, 2xx, 429, avg latency) |
| `POST` | `/api/v1/apps/{id}/webhooks` | `X-Admin-Key` | Register webhook endpoint (returns signing secret once) |
| `GET` | `/api/v1/apps/{id}/webhooks/deliveries` | `X-Admin-Key` | List webhook deliveries and retry status |
| `POST` | `/api/v1/webhooks/dispatch` | `X-Admin-Key` | Trigger pending webhook dispatch batch |
| `POST` | `/api/v1/webhooks/requeue-dead-letters` | `X-Admin-Key` | Requeue dead-letter webhook deliveries |
| `POST` | `/api/v1/gateway/call` | `X-Api-Key` | Metered API call enforced by Redis rate limit & quota |

### License

MIT — see [LICENSE](LICENSE).

---

## Português

Portal de Desenvolvedores de API full-stack construído com **Java 21**, **Spring Boot 3.5**, **PostgreSQL 16**, **Redis 7**, **Flyway**, **OpenAPI 3** e **Angular 21**.

Gerencia aplicações de clientes, emissão e rotação de chaves de API com janela de transição (grace period), rate limit distribuído e cota mensal via script Lua atômico no Redis, medição de uso por chave/aplicação e webhooks assinados com HMAC-SHA256, retentativas com backoff exponencial e fila de dead-letter com reenfileiramento.

### Funcionalidades Principais

- **Ciclo de Vida de Chaves de API**: Geração criptográfica (`dp_live_...`), armazenamento apenas do hash SHA-256 (segredo exibido uma única vez), rotação sem indisponibilidade com período de carência configurável e revogação imediata.
- **Rate Limit Distribuído e Cota Mensal**: Script Lua atômico no Redis garante limites por minuto e cota mensal entre múltiplas instâncias, retornando cabeçalhos `X-RateLimit-Limit`, `X-RateLimit-Remaining`, `X-Quota-Limit`, `X-Quota-Used` e `429 Too Many Requests` com `Retry-After`.
- **Medição de Uso**: Registra cada chamada no gateway com código HTTP, latência, recurso e chave utilizada, com agregação por aplicação e por chave.
- **Webhooks Assinados com Retry e DLQ**: Entregas assinadas com `X-Portal-Signature` (`sha256=<hmac>`) e `X-Portal-Timestamp`, retentativas com backoff exponencial, chamadas HTTP executadas fora da transação de banco, proteção contra SSRF bloqueando IPs privados/loopback por padrão e reenfileiramento manual de dead-letters.
- **Segurança Administrativa**: Filtro default-deny com `X-Admin-Key`, comparação em tempo constante e normalização de URL contra bypass por encoding/path traversal (`UrlPathHelper`).
- **Painel Angular 21**: Cadastro de aplicações, emissão/rotação/revogação de chaves, simulador de chamadas medidas no gateway, métricas de uso, registro de webhooks e monitoramento/reenfileiramento de entregas.

### Como Subir com Docker Compose

1. Copie `.env.example` para `.env` e defina valores fortes para `POSTGRES_PASSWORD` e `APP_ADMIN_KEY`:

```powershell
Copy-Item .env.example .env
```

2. Suba a stack completa:

```powershell
docker compose up -d --build
```

3. Acesse o painel em `http://localhost:4296`.

### Testes Locais

- **Backend (unitários e slice, offline):** `cd backend; .\mvnw.cmd -B clean verify`
- **Backend integração (PostgreSQL 16 + Redis 7 reais):** veja os comandos na seção em inglês acima (`DeveloperPortalRedisPostgresIT`).
- **Frontend (Angular 21 + Vitest):** `cd frontend; npm ci; npm test; npm run build`

### Licença

MIT — veja [LICENSE](LICENSE).
