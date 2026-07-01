# hcm-auth-service

The authentication, authorisation, tenant lifecycle, and platform-admin
service for the HCM SaaS. Sits behind the API gateway and is the only
service that touches the shared `hcm.*` schema (tenants, users, roles,
permissions, audit, billing).

## What's in it

| Area | What you get |
|---|---|
| **Tenant registration** | One POST creates the tenant, dedicated Postgres schema, ORG_ADMIN user, sends welcome + verification email, publishes `TenantCreatedEvent` for sibling services. |
| **Authentication** | Password (Argon2id, BCrypt back-compat) · email-OTP MFA · TOTP MFA (Google Authenticator) · backup codes · account lockout · login-attempt audit. |
| **JWT** | RS256, JWKS endpoint at `/api/auth/.well-known/jwks.json` so other services verify locally. 15-min access · 7-day refresh in an httpOnly cookie · refresh rotation · reuse detection · JTI revocation list (Redis). |
| **RBAC** | Seeded system roles + permissions; tenant-customisable roles with plan-gated permissions. |
| **Super-admin** | Cross-tenant dashboard, status mutations (suspend / activate / cancel), platform analytics, audit-log search. |
| **Billing lifecycle** | Subscription history (append-only), Razorpay stub, trial → past-due → suspended cron, 30-day default trial with 7-day grace. |
| **Email outbox** | Reliable HTML mail via Thymeleaf templates, branded with each tenant's logo, retried on SMTP outages. |
| **Sessions** | List active devices + last-used + UA + IP, revoke individual or other-devices, logout-all-devices. |
| **Security** | HSTS · CSP · X-Frame-Options · Permissions-Policy · CORS allowlist · Bucket4j rate limiting (login / signup / forgot-password) with Redis backend when available. |
| **Audit** | `audit_logs` table + Spring `AuditEvent`s; Kafka publisher when `kafka.enabled=true`. |
| **Observability** | Spring Actuator (`/actuator/health`, `/actuator/info`); Springdoc Swagger UI at `/swagger-ui.html`. |

## Quick start

### Option A — Docker compose (everything)

```bash
cp .env.example .env
# edit .env for your local secrets
docker compose up -d
docker compose logs -f auth
```

That spins up Postgres, Redis, MinIO, Zookeeper, Kafka, Eureka, and the auth
service. The first start runs all Flyway migrations (V1…V9).

### Option B — Run from source

```bash
mvn clean install
# Postgres + Redis must be reachable on localhost
mvn spring-boot:run
```

### First-time setup

Once the service is up, create the platform's first SUPER_ADMIN:

```bash
curl -X POST http://localhost:8082/api/auth/platform/setup \
  -H "Content-Type: application/json" \
  -d '{
    "firstName": "Owner",
    "lastName":  "Surname",
    "email":     "owner@hcmplatform.com",
    "password":  "ChangeThisIn14Chars!",
    "setupKey":  "hcm-setup-2024"
  }'
```

After that, change `platform.setup-key` and consider removing the endpoint
behind a profile.

## Configuration

Every setting in `application.properties` is overridable by env var using
Spring Boot's relaxed binding (`JWT_RSA_PRIVATE_KEY_PEM_FILE` ↔
`jwt.rsa.private-key-pem-file`). The most important ones:

| Property | Default | Notes |
|---|---|---|
| `jwt.rsa.private-key-pem-file` | empty | Path to a PEM-encoded RSA private key. Without it an ephemeral keypair is generated at boot (dev only). |
| `jwt.rsa.public-key-pem-file`  | empty | Companion public key. |
| `jwt.access-token-expiry-ms`   | 900000 | 15 min per spec §7. Refresh via `/api/v1/auth/refresh`. |
| `jwt.refresh-token-expiry-ms`  | 604800000 | 7 days. |
| `redis.enabled`                | `false` | Turn on once Redis is reachable — enables distributed rate limiting + JTI revocation. |
| `kafka.enabled`                | `false` | Publishes `AuditEvent` and `TenantCreatedEvent` to topics when on. |
| `security.cookie.secure`       | `false` | **Must** be `true` over HTTPS in prod. |
| `security.cors.allowed-origin-patterns` | `localhost + *.localhost + *.hcmplatform.com` | Comma-separated. |
| `trial.grace-days`             | 7 | Days a trial sits in `PAST_DUE` before auto-suspend. |
| `razorpay.enabled`             | `false` | When off, Razorpay calls return stub IDs so registration works without keys. |

## Endpoint map

```
Public (no JWT, rate-limited):
  POST   /api/auth/tenant/register             tenant + admin signup
  POST   /api/auth/tenant/login                email + password
  POST   /api/auth/tenant/mfa/verify           OTP / TOTP / backup code
  POST   /api/auth/tenant/refresh              cookie-based, no body
  POST   /api/auth/tenant/forgot-password
  POST   /api/auth/tenant/reset-password
  POST   /api/auth/tenant/verify-email
  POST   /api/auth/tenant/resend-verification
  GET    /api/auth/tenant/branding/public/{subdomain}    branded login page

  POST   /api/auth/platform/setup              first super-admin (one-time)
  POST   /api/auth/platform/login
  POST   /api/auth/platform/mfa/verify
  POST   /api/auth/platform/refresh

  GET    /api/auth/.well-known/jwks.json       RS256 public keys

Authenticated:
  GET    /api/auth/me                          current user info
  PATCH  /api/auth/me                          name / phone
  POST   /api/auth/me/mfa/enable               email-MFA toggle
  POST   /api/auth/me/mfa/disable
  POST   /api/auth/me/totp/setup               TOTP shared secret + QR
  POST   /api/auth/me/totp/confirm             activate after verifying code
  POST   /api/auth/me/totp/disable
  POST   /api/auth/me/totp/backup-codes/regenerate

  POST   /api/auth/tenant/logout
  POST   /api/auth/logout-all-devices

  GET    /api/auth/tenant/sessions
  DELETE /api/auth/tenant/sessions/{id}
  POST   /api/auth/tenant/sessions/revoke-others

  GET    /api/auth/tenant/rbac/roles           list system + custom roles
  POST   /api/auth/tenant/rbac/roles           create custom role
  PUT    /api/auth/tenant/rbac/roles/{id}
  DELETE /api/auth/tenant/rbac/roles/{id}
  PUT    /api/auth/tenant/rbac/roles/{id}/permissions
  GET    /api/auth/tenant/rbac/permissions

Super admin (ROLE_SUPER_ADMIN / ROLE_PRODUCT_MANAGER):
  GET    /api/auth/platform/admin/tenants
  GET    /api/auth/platform/admin/tenants/stats
  GET    /api/auth/platform/admin/tenants/{id}
  PUT    /api/auth/platform/admin/tenants/{id}/status
  GET    /api/auth/platform/admin/audit-logs

Service-to-service (Bearer token of the calling user):
  POST   /api/auth/internal/users
  PATCH  /api/auth/internal/users/{uuid}/status
  GET    /api/auth/internal/tenants/{tenantUuid}/capacity
  PUT    /api/auth/internal/tenants/{tenantUuid}/employee-count
  POST   /api/auth/internal/notifications/send
```

The full, generated schema is browseable at
`http://localhost:8082/swagger-ui.html`.

## Database

Schema-per-tenant. The shared `hcm` schema holds:
`tenants · users · roles · permissions · role_permissions · user_roles ·
otp_tokens · refresh_tokens · email_outbox · audit_logs · login_attempts ·
subscription_history`.

Each tenant additionally gets a `tenant_<slug>_<suffix>` schema with employee
data (created by the employee-service on first request).

Migration files live under `src/main/resources/db/migration/`. Current head
is V9 (TOTP fields).

## Production checklist

- [ ] Replace ephemeral JWT keypair with a managed one (KMS-stored PEM).
- [ ] `redis.enabled=true` (multi-instance rate limiting + JTI revocation).
- [ ] `security.cookie.secure=true` and a real HTTPS terminator.
- [ ] Fill `razorpay.*` and `kafka.*`.
- [ ] Rotate or remove `platform.setup-key`.
- [ ] Real SMTP credentials and a production `notifications.from-address`.
- [ ] Strong `crypto.aes.key` (employee-service) — DO NOT rotate without
      planning a re-encryption migration.

## Where to look in the code

```
src/main/java/com/hcm/auth/
├── audit/         AuditAction enum · AuditLog entity + repo · AuditService
│                  · AuditEventListener · LoginAttempt · KafkaAuditPublisher (gated)
├── billing/       SubscriptionHistory · TenantLifecycleService · TrialExpirationJob
│                  · RazorpayService stub
├── commons/       BaseEntity · HashUtil · OtpService · TokenService · TenantSchemaService
├── config/        SecurityConfig · OpenApiConfig · RedisConfig · AsyncConfig · JpaConfig
├── controller/    tenant + platform auth · sessions · branding · super-admin
│                  · internal · email verification · TOTP · MeController · logout-all
├── dto/           request + response shapes
├── entity/        Tenant · User · Role · Permission · OtpToken · RefreshToken
├── event/         TenantCreatedEvent · KafkaTenantEventPublisher
├── exception/     custom exceptions + GlobalExceptionHandler
├── notification/  Thymeleaf email outbox (queue + scheduler)
├── ratelimit/     Bucket4j policy + filter + Redis-backed limiter
├── repository/    JPA repos
├── security/      Jwt provider · auth filter · RsaKeyProvider · JtiRevocationStore
│                  · TenantContextHolder · mfa/TotpService
├── service/       interfaces
└── serviceImpl/   TenantAuth · PlatformAuth · Rbac
```

## What's NOT here yet (out of scope, tracked for later)

- Unit / integration tests with Testcontainers (spec deliverable #7).
- Kafka consumers in sibling services that listen for `TenantCreatedEvent`
  (today the employee-service provisions lazily on first request).
- Real Razorpay webhook handling (only payment-method capture is wired).
- Argon2 → Argon2 rehash on login (passwords already compare; rehash on
  match is a small follow-up).
