# API Developer Portal

[English](#english) | [Português](#português)

---

## English

Full-stack API Developer Portal built with **Java 21**, **Spring Boot 3.5**, **PostgreSQL 16**, **Redis 7**, **Flyway**, **OpenAPI 3**, and **Angular 21**.

It manages developer applications, API key issuance and rotation with grace periods, distributed rate limiting and monthly quotas backed by an atomic Redis Lua script, usage metering, and HMAC-SHA256 signed webhooks with exponential backoff retries, lease-based concurrent dispatch, and dead-letter requeue.

### Key Capabilities

- **API Key Lifecycle**: Cryptographically random keys (`dpk_live_...`), stored only as SHA-256 hashes (plaintext shown once at creation/rotation), zero-downtime key rotation with configurable grace window, and instant revocation.
- **Distributed Rate Limit & Monthly Quota**: Atomic Redis Lua script enforces both per-minute rate limits and monthly quotas across instances, returning `X-RateLimit-Limit`, `X-RateLimit-Remaining`, `X-Quota-Limit`, and `X-Quota-Remaining` headers (and `429 Too Many Requests` with `Retry-After` when exceeded).
- **Usage Metering**: Records gateway calls with HTTP status code, measured latency in milliseconds, endpoint, and API key attribution; monthly quota counters (`usedCalls` / `remainingQuota`) count only accepted calls (`< 400`) so `429` rejections never consume quota.
- **Signed Webhooks with Retry & DLQ**: Outbound deliveries carry `X-Portal-Delivery`, `X-Portal-Event`, and `X-Portal-Signature` (`t=<epochSeconds>,v1=<hmacSha256Hex>` computed over `<epochSeconds>.<payload>`). Deliveries are claimed with `IN_PROGRESS` + lease before HTTP I/O (executed outside DB transactions), limit-exceeded alerts are deduplicated per window/month, SSRF protection validates all resolved IPv4/IPv6 addresses at both registration and dispatch time (blocking loopback, RFC 1918, link-local/metadata, `0.0.0.0/8`, CGNAT `100.64.0.0/10`, IPv6 ULA `fc00::/7`, and redirects), and dead-letters can be requeued manually.
- **Admin Security**: Default-deny `X-Admin-Key` filter with constant-time comparison, startup rejection of `<...>` placeholders, and path traversal / URL encoding normalization (`UrlPathHelper`).
- **Angular 21 Portal**: Manage apps, issue/rotate/revoke keys, simulate metered gateway calls, inspect monthly usage totals, register webhook endpoints, and view recent delivery statuses (full recent usage events and dead-letter requeue are available via the REST API).

### Architecture

```text
Angular 21 UI (Nginx :4296)
        │
        ▼ /api/*, /swagger-ui*, /v3/api-docs, /actuator/health
Spring Boot 3.5 API (:8093)
  ├── AdminAuthFilter (X-Admin-Key, default-deny)
  ├── GatewayController (X-API-Key metered calls)
  ├── RedisQuotaRateLimiter (atomic Lua script) ──► Redis 7
  ├── DeveloperPortalService (JPA + Flyway)     ──► PostgreSQL 16
  └── WebhookDispatcherService (HMAC-SHA256 + lease + retry/DLQ)
```

### Quick Start (Docker Compose)

1. Copy `.env.example` to `.env` and replace all `<...>` placeholders with strong values for `POSTGRES_PASSWORD` and `APP_ADMIN_KEY` (minimum 16 chars, recommended 32+):

```powershell
Copy-Item .env.example .env
```

2. Start all services:

```powershell
docker compose up -d --build
```

3. Open the portal at `http://localhost:4296`, Swagger UI at `http://localhost:4296/swagger-ui.html`, and OpenAPI JSON at `http://localhost:4296/v3/api-docs`.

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
| `POST` | `/api/v1/portal/apps` | `X-Admin-Key` | Create developer application with rate/quota limits |
| `GET` | `/api/v1/portal/apps` | `X-Admin-Key` | List developer applications with current-month accepted usage |
| `POST` | `/api/v1/portal/apps/{appCode}/keys` | `X-Admin-Key` | Issue new API key (`dpk_live_...`, plaintext returned once) |
| `GET` | `/api/v1/portal/apps/{appCode}/keys` | `X-Admin-Key` | List API keys for an application |
| `POST` | `/api/v1/portal/keys/{keyId}/rotate` | `X-Admin-Key` | Rotate API key with grace period |
| `POST` | `/api/v1/portal/keys/{keyId}/revoke` | `X-Admin-Key` | Revoke API key immediately |
| `GET` | `/api/v1/portal/apps/{appCode}/usage` | `X-Admin-Key` | Monthly usage summary (`usedCalls`, `monthlyQuota`, `remainingQuota`, `recentEvents`) |
| `POST` | `/api/v1/portal/apps/{appCode}/webhooks` | `X-Admin-Key` | Register webhook endpoint (returns `signingSecret` once) |
| `GET` | `/api/v1/portal/apps/{appCode}/webhooks` | `X-Admin-Key` | List webhook endpoints (masked secret) |
| `GET` | `/api/v1/portal/apps/{appCode}/webhooks/deliveries` | `X-Admin-Key` | List recent webhook deliveries and retry status |
| `POST` | `/api/v1/portal/webhooks/deliveries/dispatch` | `X-Admin-Key` | Trigger pending webhook dispatch batch |
| `POST` | `/api/v1/portal/webhooks/deliveries/requeue-dead-letters` | `X-Admin-Key` | Requeue dead-letter webhook deliveries |
| `GET` | `/api/v1/gateway/data/{resource}` | `X-API-Key` | Metered API call enforced by Redis rate limit & monthly quota |

### Known Limitations

- Webhook `signing_secret` values are stored in plaintext in PostgreSQL so the dispatcher can compute HMAC-SHA256 signatures; in a production deployment, encrypt secrets at rest with KMS / envelope encryption.

### License

MIT — see [LICENSE](LICENSE).

---

## Português

Portal de Desenvolvedores de API full-stack construído com **Java 21**, **Spring Boot 3.5**, **PostgreSQL 16**, **Redis 7**, **Flyway**, **OpenAPI 3** e **Angular 21**.

Gerencia aplicações de clientes, emissão e rotação de chaves de API com janela de transição (grace period), rate limit distribuído e cota mensal via script Lua atômico no Redis, medição de uso por chave/aplicação e webhooks assinados com HMAC-SHA256, retentativas com backoff exponencial, claim com lease contra entregas duplicadas e fila de dead-letter com reenfileiramento.

### Funcionalidades Principais

- **Ciclo de Vida de Chaves de API**: Geração criptográfica (`dpk_live_...`), armazenamento apenas do hash SHA-256 (segredo exibido uma única vez), rotação sem indisponibilidade com período de carência configurável e revogação imediata.
- **Rate Limit Distribuído e Cota Mensal**: Script Lua atômico no Redis garante limites por minuto e cota mensal entre múltiplas instâncias, retornando cabeçalhos `X-RateLimit-Limit`, `X-RateLimit-Remaining`, `X-Quota-Limit`, `X-Quota-Remaining` e `429 Too Many Requests` com `Retry-After`.
- **Medição de Uso**: Registra chamadas no gateway com código HTTP, latência medida em milissegundos, recurso e chave utilizada; os contadores de cota mensal (`usedCalls` / `remainingQuota`) contabilizam apenas chamadas aceitas (`< 400`), sem descontar rejeições `429`.
- **Webhooks Assinados com Retry e DLQ**: Entregas enviam `X-Portal-Delivery`, `X-Portal-Event` e `X-Portal-Signature` (`t=<epochSeconds>,v1=<hmacSha256Hex>` sobre `<epochSeconds>.<payload>`), com claim `IN_PROGRESS` + lease antes do HTTP (fora da transação de banco), deduplicação de alertas de limite por janela/mês, proteção SSRF validando todos os IPs IPv4/IPv6 no cadastro e no envio (bloqueando loopback, RFC 1918, link-local/metadata, `0.0.0.0/8`, CGNAT `100.64.0.0/10`, IPv6 ULA `fc00::/7` e redirects) e reenfileiramento manual de dead-letters.
- **Segurança Administrativa**: Filtro default-deny com `X-Admin-Key`, comparação em tempo constante, recusa de placeholders `<...>` no startup e normalização de URL contra bypass por encoding/path traversal (`UrlPathHelper`).
- **Painel Angular 21**: Cadastro de aplicações, emissão/rotação/revogação de chaves, simulador de chamadas medidas no gateway, acompanhamento do resumo mensal de uso, registro de webhooks e visualização do status das entregas recentes (a lista completa de eventos recentes e o reenfileiramento de dead-letters ficam disponíveis via API REST).

### Como Subir com Docker Compose

1. Copie `.env.example` para `.env` e substitua todos os placeholders `<...>` por valores fortes em `POSTGRES_PASSWORD` e `APP_ADMIN_KEY`:

```powershell
Copy-Item .env.example .env
```

2. Suba a stack completa:

```powershell
docker compose up -d --build
```

3. Acesse o painel em `http://localhost:4296` e a documentação OpenAPI em `http://localhost:4296/swagger-ui.html`.

### Testes Locais

- **Backend (unitários e slice, offline):** `cd backend; .\mvnw.cmd -B clean verify`
- **Backend integração (PostgreSQL 16 + Redis 7 reais):** veja os comandos na seção em inglês acima (`DeveloperPortalRedisPostgresIT`).
- **Frontend (Angular 21 + Vitest):** `cd frontend; npm ci; npm test; npm run build`

### Limitações Conhecidas

- O campo `signing_secret` dos webhooks é persistido em texto puro no PostgreSQL para assinar as entregas em HMAC-SHA256; em produção, deve ser cifrado em repouso com KMS / envelope encryption.

### Licença

MIT — veja [LICENSE](LICENSE).
