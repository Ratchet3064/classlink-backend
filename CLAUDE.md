# classlink-backend

Spring Boot API for ClassLink. Shared rules: `../CLAUDE.md`. Design: `../docs/architecture.md`.

## Stack

Spring Boot 3.5 · **Java 17** · Maven wrapper (`./mvnw`) · Spring Security · Spring Data JPA
(Hibernate 6) · Flyway · MySQL 8 · JUnit 5 + Testcontainers. Docker image `eclipse-temurin:17`.

## Commands

```bash
cp .env.example .env                                              # once, then edit values (JWT_SECRET is required)
docker compose --env-file .env -f infra/docker-compose.yml up -d mysql   # local MySQL
./mvnw spring-boot:run                                            # run on :8080 (reads .env)
./mvnw test                                                       # all tests
./mvnw verify                                                     # what CI runs
./mvnw test -Dtest=HealthControllerTest                           # one test class
docker build -t classlink-backend .                               # build the image
```

Testcontainers tests are skipped when Docker is not available, and always run in CI.

## Package structure

Root package `me.asell.classlink`, one package per feature:

```
config/  common/  tenant/  auth/  user/  student/  course/  fee/  attendance/
exam/  material/  notification/  report/  audit/  ai/  health/
```

Inside a feature package:
- `Xxx.java`: JPA entity. Tenant entities extend `common.TenantScopedEntity`.
- `XxxRepository.java`: Spring Data interface. Derived queries or JPQL only.
- `XxxService.java`: business rules, `@Transactional`, ownership checks, audit calls.
- `XxxController.java`: HTTP only (validate, call service, map to DTO). `@PreAuthorize` on every method.
- `dto/`: Java `record`s for requests and responses. Never return entities from controllers.

## Conventions

- **Naming:** tuition "class" = `course` in code/DB (`Course`, `course`, `course_schedule`,
  `course_session`, `enrollment`, `/api/courses`). Error messages shown to users say "class".
- **Tenancy:** never set `instituteId` by hand and never write native SQL on tenant tables;
  Hibernate `@TenantId` does both. Tenant-related changes need `TenantIsolationTest` cases.
  `TenantContext` holds the current institute id (set by `TenantFilter` from the subdomain).
  With no institute, `TenantIdResolver` returns `0`, so tenant queries return nothing.
  A Hibernate session keeps the tenant it opened with: to act for another institute, use
  `TenantContext.runAs(id, ...)` around a **new** transaction (see `InstituteService.signUp`).
- **Security:** every controller method has `@PreAuthorize` (`permitAll()` for public ones, which
  are also listed in `SecurityConfig`). Passwords: BCrypt. Auth: JWT in the `CL_SESSION` httpOnly
  cookie; `JwtAuthFilter` reloads the user each request. Get the user with
  `@AuthenticationPrincipal CurrentUser`. Role check: `hasRole('OWNER')` / `hasAnyRole(...)`.
- **CSRF:** on for all POST/PUT/DELETE (cookie `XSRF-TOKEN` -> header `X-XSRF-TOKEN`).
- **Migrations:** `src/main/resources/db/migration/V<n>__<what>.sql`, one per milestone at least.
  Never edit a migration that has been merged to `main`. `ddl-auto` stays `validate`.
- **Errors:** throw `NotFoundException`, `BadRequestException`, etc.; `GlobalExceptionHandler`
  turns them into `{ "status", "message" }` JSON (`ApiError`).
- **Audit:** use `AuditService.record(...)` for fee waivers, mark edits, session changes, user changes.
- **Money:** `BigDecimal` / `DECIMAL(10,2)`. **Dates:** `LocalDate` / `LocalTime`, zone Asia/Colombo.
  Inject `Clock` for "now" so tests can control time.
- **Config:** all secrets via environment variables / `.env`. Add every new variable to `.env.example`.
- Constructor injection only (no `@Autowired` fields in main code). No Lombok: keep code explicit.
- **Tests:** plain unit tests for pure logic; anything touching the DB or HTTP extends
  `support.IntegrationTest` (shared Testcontainers MySQL, MockMvc). Use its helpers:
  `host("royal.localhost")` to pick the institute, `xsrf()` for POST/PUT/DELETE,
  `createInstitute(uniqueSlug("x"))` for data, `login(...)` for a session cookie.
  Do NOT use Spring's `csrf()` test helper: it replaces the real CSRF repository for the whole run.

## Deployment

Push to `main` -> `.github/workflows/ci-cd.yml`: tests -> image to `ghcr.io/ratchet3064/classlink-backend`
-> copies `infra/docker-compose.yml` to `/opt/classlink` -> `docker compose pull && up -d` -> checks
`https://class.asell.me/api/health`. The deploy job only runs when the repo variable
`DEPLOY_ENABLED` is `true`. `infra/nginx.conf` is installed on the VPS by hand (see README).
