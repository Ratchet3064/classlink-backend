# classlink-backend

Spring Boot API for ClassLink. Shared rules: at the end of this file. Design: `docs/architecture.md`.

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
exam/  material/  notification/  report/  audit/  ai/  demo/  health/
```

Inside a feature package:
- `Xxx.java`: JPA entity. Tenant entities extend `common.TenantScopedEntity`.
- `XxxRepository.java`: Spring Data interface. Derived queries or JPQL only.
- `XxxService.java`: business rules, `@Transactional`, ownership checks, audit calls.
  `open-in-view` is off, so lazy relations can't load after the transaction: public service
  methods that return data with relations build the **DTO inside the transaction** (see
  `CourseService`, `StudentService`). Methods other services reuse may return entities.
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
- **Jobs for every institute:** `@Scheduled` method that loops over `findByActiveTrue()` and calls a
  `@Transactional` service inside `TenantContext.runAs(id, ...)`, with try/catch + log per institute.
  Set `zone = "Asia/Colombo"`. Make it safe to repeat. See `fee/FeeScheduler`; test it by building
  it with a fixed `Clock` (`FeeSchedulerTest`).
- **Locking:** running numbers and anything two counters could do at once call
  `InstituteService.lockCurrent()` **first** in the transaction, before reading the rows they change.
  Changes to one session or its attendance start with `SessionService.lockVisible(user, id)` instead
  (it also checks that the teacher owns the class). When both are needed: institute first, then session.
- **Notifications:** create them with a `NotificationService` method (one per kind of notice, texts
  in one place) inside the transaction of the change itself; never send email directly, it goes out
  after commit through `EmailSender`. Logs get user ids, never email addresses or notice text.
  A new kind of notice needs a `NotificationType` and a link in the frontend's `features/notifications/links.ts`.
- **Sessions:** only `SessionGenerator` creates them. Never change `scheduled_date`/`scheduled_start`:
  they stop a moved session from being created again. Anything that changes a class's timetable, hall or
  active flag must call `syncCourse` (under the institute lock).
- **Security:** every controller method has `@PreAuthorize` (`permitAll()` for public ones, which
  are also listed in `SecurityConfig`). Passwords: BCrypt. Auth: JWT in the `CL_SESSION` httpOnly
  cookie; `JwtAuthFilter` reloads the user each request. Get the user with
  `@AuthenticationPrincipal CurrentUser`. Role check: `hasRole('OWNER')` / `hasAnyRole(...)`.
- **CSRF:** on for all POST/PUT/DELETE (cookie `XSRF-TOKEN` -> header `X-XSRF-TOKEN`).
- **Migrations:** `src/main/resources/db/migration/V<n>__<what>.sql`, one per milestone at least.
  Never edit a migration that has been merged to `main`. `ddl-auto` stays `validate`.
- **Errors:** throw `NotFoundException`, `BadRequestException`, etc.; `GlobalExceptionHandler`
  turns them into `{ "status", "message" }` JSON (`ApiError`).
- **Audit:** use `AuditService.record(action, entityType, entityId, old, new, reason)` inside the
  service's transaction for fee waivers, mark edits after release (`MARK_CHANGED`), settings,
  session changes, user changes, e.g.
  `auditService.record("USER_DEACTIVATED", "app_user", id, Map.of("active", true), Map.of("active", false), null)`.
  The actor is taken from the logged-in user. `audit_log` is insert-only.
- **Child lists** (e.g. a class's timetable) are replaced as a whole on save: the form sends
  every row; the entity clears its list and adds the new rows (`orphanRemoval = true`).
- **Ownership** checks live in services: a teacher only gets their own classes
  (`CourseService.findVisible`), a parent only their own children (`TimetableService`).
- **Files:** only `material/FileStorage` reads or writes the upload folder (`APP_UPLOAD_DIR`), under
  `<institute id>/<random UUID>`. Never use a user's file name as a path, and serve files only
  through a controller that checks who may see them.
- **Marks:** no `mark` row = absent (not 0). Results are calculated, never stored. Students and
  parents only see papers with `released_at` set.
- **Reports** (`report/`) are calculated on request from plain JPQL rows (interface projections), grouped
  in Java, never stored. Income is by payment date; attendance counts only closed sessions.
- **AI** (`ai/`): only `ClaudeAiWriter` calls Claude; everything else uses the `AiWriter` interface.
  All instructions live in `Prompts`. Facts sent are minimal (`AiFacts.firstName`, never codes,
  phones, schools, parents or other students' names) and stored as the draft's `input_snapshot`.
  Never call the AI inside a transaction: gather facts in one `TransactionTemplate` step, call the
  writer, then save in a second step that checks again. AI output is only ever an `ai_draft`;
  students and parents see only `APPROVED` drafts. Tests use `support/FakeAiWriter` (`fakeAi` in
  `IntegrationTest`) and never call Claude. The at-risk score is plain code in `RiskRules`.
  `AiDailyLimit.check()` goes in step 1 of every new AI request (429 over the limit).
- **Demo data** (`demo/`): `DemoDataService` clears only institutes with `demo = true` and a demo slug.
  Bulk deletes of tenant data happen only in `tenant/InstituteEraser` (used by the demo rebuild and the
  platform admin's delete). A new tenant table must be added to `InstituteEraser.CLEAR_ORDER`
  (children first). The builder uses the app's entities and services (sessions from `SessionGenerator`),
  never native SQL. Changes that could lock visitors out call `DemoGuard.requireNotDemo()`.
  Texts the builder writes in place of the AI are `ai_draft` rows marked with `markAsDemoExample()`
  (shown as "Demo example", not counted by `AiDailyLimit`).
- **Money:** `BigDecimal` / `DECIMAL(10,2)`. **Dates:** `LocalDate` / `LocalTime`, zone Asia/Colombo.
  Inject `Clock` for "now" so tests can control time. A time that code compares with the Clock (e.g.
  `AiDraft.createdAt` for the daily AI limit) is set from the Clock, never with `@CreationTimestamp`, which
  uses the JVM's own time zone (UTC on GitHub's runners).
- **Config:** all secrets via environment variables / `.env`. Add every new variable to `.env.example`.
- Constructor injection only (no `@Autowired` fields in main code). No Lombok: keep code explicit.
- **Tests:** plain unit tests for pure logic; anything touching the DB or HTTP extends
  `support.IntegrationTest` (shared Testcontainers MySQL, MockMvc). Use its helpers:
  `host("royal.localhost")` to pick the institute, `xsrf()` for POST/PUT/DELETE,
  `createInstitute(uniqueSlug("x"))` for data, `createUser(institute, role, email)`,
  `login(slug, emailOrStudentCode, password)` for a session cookie, and `getAs/postAs/putAs/deleteAs`
  plus `createHall`, `createCourse`, `registerStudent`, `enrollStudent`, `invoiceIds`, `payInvoices`,
  `createDailyCourse` (a class held every day, so there is always a session today), `sessionOn` and
  `scan` for requests. Test institutes have student
  code prefix `TS`, so their first student is `TS-00001`.
  Do NOT use Spring's `csrf()` test helper: it replaces the real CSRF repository for the whole run.

## Deployment

Live at `https://classlink.asell.me` (design: `docs/architecture.md` section 9; server setup: README).
Push to `main` -> `.github/workflows/ci-cd.yml`: tests, and (only when the repo variable `DEPLOY_ENABLED`
is `true`) the backend and edge-nginx images to GHCR as `:<commit>`, tagged `:prod` once the tests pass
("Run workflow" on any branch releases that branch the same way, to try it on the server before merging).
The server's `deploy.sh` (every minute) pulls `:prod`, deploys, health-checks and rolls back by itself;
the workflow's `live` job waits until `/api/health` reports the new commit.
- Server files live in `infra/server/` (installed into `/opt/classlink` by `install.sh`); production
  compose is `infra/docker-compose.prod.yml`, edge nginx is `infra/nginx/` (an image, released like code).
- A new environment variable goes into `.env.example`, `infra/server/production.env.example` and the
  backend service in `infra/docker-compose.prod.yml`.
- Never edit a merged migration, not even a comment: Flyway checksums would stop the live app starting.

## Shared rules (both repos)

> This section is identical in `classlink-frontend/CLAUDE.md` and `classlink-backend/CLAUDE.md`.
> When you change it in one repo, make the same change in the other.

ClassLink is a multi-tenant management system for Sri Lankan tuition institutes.
Docs live in the backend repo: requirements `classlink-backend/docs/spec.md`, design
`classlink-backend/docs/architecture.md`, original brief `classlink-backend/docs/ClassLink.pdf`
(local only, git-ignored). Read them before starting a milestone.

### Layout

```
demo-class-link/                  plain folder, NOT a git repo
├── classlink-frontend/           git repo: React + Vite + TS
├── classlink-backend/            git repo: Spring Boot 3 + Java 17
│   ├── docs/                     spec.md, architecture.md (+ ClassLink.pdf, not in git)
│   └── infra/                    docker-compose.prod.yml, nginx/ (edge), server/ (deploy scripts);
│                                 docker-compose.yml = local MySQL
└── demo-class-link.code-workspace
```

### Stack (fixed: do not change without asking)

- Backend: Spring Boot 3.5, **Java 17**, Maven wrapper, Spring Security (JWT in httpOnly cookie,
  BCrypt), Spring Data JPA (Hibernate 6), Flyway, MySQL 8.
- Frontend: React + Vite + TypeScript, Tailwind, shadcn/ui, TanStack Query, React Router, Recharts.
- Hosting: one AWS EC2 t3.small (2 GB RAM). Everything in Docker Compose (nginx, frontend, backend, MySQL),
  images on GHCR. The server pulls releases itself; GitHub Actions never logs in to it.

### Domain and URLs

- Platform site (landing + institute sign-up): `https://classlink.asell.me`
- Institute: `https://<slug>.classlink.asell.me`, e.g. `royal.classlink.asell.me`
- Dev: platform `http://localhost:5173`, institute `http://royal.localhost:5173`
- The API is always same-origin under `/api`. No CORS.

### Naming

- A tuition class is **"Class" in the UI and all user-facing text**, but **`course` in code and DB**
  (`class` is a Java keyword): entity `Course`, tables `course`, `course_schedule`,
  `course_session`, `enrollment.course_id`, `CourseController`, `/api/courses`,
  frontend `features/courses`.
- Spelling: `enrollment` (two l's) everywhere in code and DB.
- Java package root: `me.asell.classlink`, one sub-package per feature
  (`me.asell.classlink.course`, `.fee`, `.attendance`, `.tenant`, ...).
- DB: snake_case tables and columns, singular table names. API: `/api/<plural-kebab-case>`.
  JSON: camelCase.

### Non-negotiable rules

1. **Tenant isolation.** Every tenant table has `institute_id`; every tenant entity extends
   `TenantScopedEntity` (Hibernate `@TenantId`). Never write native SQL against tenant tables.
   The JWT's `instituteId` must match the subdomain's institute, otherwise 403.
   Any change near tenancy must keep `TenantIsolationTest` green and add cases if needed.
2. **Roles** OWNER, STAFF, TEACHER, STUDENT, PARENT. Every controller method has a
   `@PreAuthorize`. Ownership checks (teacher's own classes, parent's own children) live in services.
3. **Audit.** Sensitive changes (fee waived, marks edited, session cancelled/moved, attendance
   changed after closing, user role or active flag changed) go through `AuditService` (who, when, old, new, reason).
4. **AI.** Only in the places listed in `spec.md` section 5. AI never writes to business
   tables; it only creates `ai_draft` rows. Nothing AI-generated is shown to a student or parent
   unless a teacher approved it. Send the AI the minimum data needed.
5. **Secrets.** Never commit secrets. Use `.env` (git-ignored); keep `.env.example` up to date
   with every variable (dummy values only).
6. **Keep it simple.** The owner must understand and explain every line. Prefer conventional,
   boring code over clever abstractions. No new libraries without a reason stated in the PR/commit.

### Git workflow

- Each repo has `main`. One branch per milestone: `feat/<name>`.
- A feature that touches both repos uses the **same branch name in both**.
- Small, clear commits (`feat: ...`, `fix: ...`, `chore: ...`, `docs: ...`, `test: ...`).
- Merge to `main` only after the milestone is reviewed and approved. Pushing `main` deploys.
- At the end of each milestone, write a short summary of how it works (for the owner to explain).

### Milestones

`feat/setup` -> `feat/auth-tenancy` -> `feat/classes-students` -> `feat/fees` ->
`feat/attendance` -> `feat/notifications` -> `feat/papers-marks` -> `feat/reports` ->
`feat/ai` -> `feat/demo-data` -> `feat/ui-polish` -> `feat/deploy`. All touch both repos
(`feat/ui-polish` only the backend's docs). Details in `spec.md` section 9.
