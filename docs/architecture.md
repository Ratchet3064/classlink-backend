# ClassLink: Architecture

How ClassLink is built and why. Requirements are in `spec.md`.

## 1. Overview

```
 Browser  https://royal.classlink.asell.me
    |
    |  DNS: Cloudflare, DNS only (A classlink, A *.classlink -> 15.134.52.36)
    v
 +----------- AWS EC2 t3.small, Ubuntu 24.04 (2 GB RAM + 2 GB swap) -----------+
 |  docker compose (/opt/classlink), all images from GHCR                      |
 |   - nginx    : ports 80/443, Let's Encrypt wildcard cert                    |
 |                (classlink.asell.me + *.classlink.asell.me)                   |
 |                /api/... -> backend (Host header passed on), the rest -> frontend
 |   - frontend : nginx serving the React build                                 |
 |   - backend  : Spring Boot 3, Java 17 (also on 127.0.0.1:8080 for admin.sh) |
 |   - mysql    : MySQL 8.4, data on a named volume                             |
 |  systemd timers: deploy.sh every minute, backup.sh every night               |
 +-----------------------------------------------------------------------------+
                         |
                         v  (server-side only, when ANTHROPIC_API_KEY is set)
                   Claude API
```

- **Same origin.** The frontend and the API are served from the same host
  (`royal.classlink.asell.me` and `royal.classlink.asell.me/api`), so there is no CORS, and the auth
  cookie is sent automatically.
- **Two repos.** `classlink-frontend` (React) and `classlink-backend` (Spring Boot + infra).
  A feature that touches both uses the same `feat/<name>` branch name in both.

## 2. Technology

| Layer | Choice | Why |
|---|---|---|
| Frontend | React + Vite + TypeScript | Fast dev server, typed code |
| UI | Tailwind CSS + shadcn/ui | Good-looking accessible components that live in our repo |
| Data fetching | TanStack Query | Caching, loading and error states without hand-written code |
| Routing | React Router | Standard |
| Charts | Recharts | Simple React charts for reports and progress |
| Backend | Spring Boot 3.5, Java 17, Maven (wrapper) | Conventional, well documented |
| Security | Spring Security, JWT (jjwt) in httpOnly cookie, BCrypt | Stateless, safe from XSS token theft |
| Persistence | Spring Data JPA, Hibernate 6, MySQL 8 | `@TenantId` support for multi-tenancy |
| Migrations | Flyway | Schema versioned in git |
| Tests | JUnit 5, Spring Boot Test, Testcontainers (MySQL) | Real database in tests |
| AI | Anthropic Java SDK (`com.anthropic:anthropic-java`) | Official SDK |
| Hosting | One AWS EC2 t3.small; nginx, frontend, backend and MySQL in Docker Compose | Simple and cheap: no RDS, no load balancer |
| CI/CD | GitHub Actions builds images to GHCR; the server pulls them | Push to `main` deploys; GitHub never logs in to the server |

## 3. Multi-tenancy

**Model: one shared database, an `institute_id` column on every tenant table.**

### 3.1 Resolving the tenant from the subdomain

`TenantFilter` (a servlet filter that runs before Spring Security) does this for every request:

1. `/api/health` and `/api/auth/csrf` pass on any host without an institute.
2. Read the host name (`request.getServerName()`, from the `Host` header nginx passes on),
   e.g. `royal.classlink.asell.me`. `HostParser` strips `app.base-domain` (`classlink.asell.me` in prod,
   `localhost` in dev) to get the slug: `royal`. Only one level of subdomain is valid.
3. No slug (the bare base domain) means the **platform site**: only `/api/platform/**`
   (institute sign-up, slug check) is allowed; anything else is 404.
4. Look up the active institute by slug. Unknown slug, or a foreign host, returns **404**.
   `/api/platform/**` is not available on an institute host.
5. Put the institute id into `TenantContext` (a `ThreadLocal`), and **always clear it in
   `finally`** (threads are reused for later requests).

### 3.2 Automatic filtering with Hibernate `@TenantId`

- Every tenant entity extends `TenantScopedEntity`, which has
  `@TenantId @Column(name = "institute_id") Long instituteId`.
- `TenantIdResolver` implements Hibernate's `CurrentTenantIdentifierResolver<Long>` and returns
  the id from `TenantContext`, or the sentinel **`0`** when there is none. No institute has id 0,
  so code running without an institute sees no tenant rows: safe by default.
  It is registered in `config/JpaConfig`.
- Hibernate then adds `where institute_id = ?` to **every** JPQL/HQL/Criteria query and to
  loads by id (`findById`), and sets `institute_id` on every insert. Developers cannot forget it.
- **Limit:** Hibernate does not filter native SQL. Rule: no native queries on tenant tables.
- The `institute` table itself is not tenant-scoped.
- A Hibernate session keeps the tenant it was opened with. **Sign-up** therefore runs in two
  steps: save the institute, then `TenantContext.runAs(newId, ...)` creates the owner in a new
  transaction (new session, new tenant). If the second step fails, the institute is deleted.

### 3.3 Tying the login to the tenant

- The JWT contains `instituteId`. `JwtAuthFilter` compares it with `TenantContext`. If they
  differ, the request gets **403**, even if the token is valid.
- The cookie has **no `Domain` attribute**, so the browser only sends it back to the exact
  subdomain that set it. That is a second layer of isolation.

### 3.4 Tests

`TenantIsolationTest` (Testcontainers MySQL) creates two institutes with data and checks that:
- Repository queries in institute A never return institute B's rows; with no institute, none.
- `findById` of B's row while in A is empty.
- New rows get the current institute's id automatically.
- The same email in A and B is two separate accounts with separate passwords.
- A login cookie from A used on B's subdomain returns 403; A's owner cannot log in on B.
- Unknown subdomains, foreign hosts and institute endpoints on the platform host return 404.

## 4. Authentication and authorization

1. `POST /api/auth/login` with `login` + password (on the institute's subdomain). `login` is an
   email address, or a **student code** (e.g. `RC-00042`, any case) for students, many of whom
   have no email. Contains `@` -> email; otherwise student code -> that student's login.
2. The user is looked up **within the current tenant**, and the password is checked with BCrypt.
   Unknown login, wrong password and deactivated user all get the same 401 message, and an
   unknown login still runs a BCrypt check, so responses don't reveal which emails exist.
3. The backend sets cookie `CL_SESSION=<jwt>`: `HttpOnly; Secure; SameSite=Lax; Path=/`, 8h, no
   `Domain`. `Secure` comes from `APP_COOKIE_SECURE` (false only for local http dev).
   JWT claims: `sub` (user id), `instituteId`, `iat`, `exp`. Signed with HMAC-SHA using
   `JWT_SECRET` (at least 32 bytes; the app refuses to start without it).
4. On each request `JwtAuthFilter` reads the cookie, verifies it, checks the tenant (3.3), then
   **reloads the user from the database** (tenant-filtered). The role and active flag come from
   the database, not the token, so deactivating a user or changing a role works immediately.
   The principal is a `CurrentUser(id, instituteId, role, fullName)`.
5. Every controller method has `@PreAuthorize` (`permitAll()`, `isAuthenticated()`,
   `hasAnyRole('OWNER','STAFF')`, ...). Data-level checks (a teacher only sees their own classes,
   a parent only their own children) are done in the service layer.
6. **CSRF:** because auth uses a cookie, Spring Security's CSRF protection is on, using the
   cookie-to-header pattern (`XSRF-TOKEN` cookie readable by JS, `X-XSRF-TOKEN` header).
   `GET /api/auth/csrf` makes sure the cookie exists; the frontend `api.ts` calls it when needed
   and adds the header to every non-GET request.
7. `POST /api/auth/logout` clears the cookie. Errors are JSON `ApiError`: 401 "Please log in",
   403 for wrong role, wrong institute or bad CSRF token.

## 5. Data model

All tenant tables have `institute_id BIGINT NOT NULL` (FK to `institute`) and an index on it.
Money is `DECIMAL(10,2)` (LKR). Times are stored in Asia/Colombo local date/time.

```
institute 1---* app_user
institute 1---* (every tenant table)

app_user (TEACHER) 1---* course
hall 1---* course
course 1---* course_schedule          (weekly timetable)
course 1---* course_session           (actual dates)
student *---1 app_user (PARENT)       (one parent login, many children)
student 1---1 app_user (STUDENT)      (student's own login, optional)
student 1---* enrollment *---1 course
student 1---* fee_invoice *---1 course
fee_invoice *---1 payment             (one receipt pays many invoices)
course_session 1---* attendance *---1 student
course 1---* paper 1---* mark *---1 student
course 1---* material
app_user 1---* notification
app_user 1---* audit_log (actor)
ai_draft -> course / student / paper  (a paper's drafts are deleted with it)
```

| Table | Key columns | Constraints |
|---|---|---|
| `institute` | id, slug, name, address, phone, show_rank, student_code_prefix, next_student_no, next_receipt_no, created_at | UNIQUE(slug). Not tenant-scoped |
| `app_user` | id, institute_id, email (NULL for a student login without email), password_hash, full_name, phone, role, active, created_at | UNIQUE(institute_id, email) |
| `student` | id, institute_id, user_id, parent_user_id, student_code, full_name, grade, exam_year, school, phone, active | UNIQUE(institute_id, student_code), UNIQUE(user_id) |
| `hall` | id, institute_id, name, capacity | |
| `course` | id, institute_id, name, subject, grade, teacher_id, hall_id (nullable), monthly_fee, active | never deleted, only deactivated |
| `course_schedule` | id, institute_id, course_id, day_of_week, start_time, end_time | |
| `course_session` | id, institute_id, course_id, session_date, start_time, end_time, hall_id, status, moved, note, scheduled_date, scheduled_start | UNIQUE(course_id, scheduled_date, scheduled_start); status: SCHEDULED, CANCELLED, CLOSED |
| `enrollment` | id, institute_id, student_id, course_id, enrolled_on, left_on, status | UNIQUE(student_id, course_id); status: ACTIVE, LEFT (rejoining reuses the row) |
| `fee_invoice` | id, institute_id, student_id, course_id, month, amount, status, waive_reason, payment_id, created_at, overdue_notified_at | UNIQUE(student_id, course_id, month); status: UNPAID, PAID, WAIVED |
| `payment` | id, institute_id, receipt_no, student_id, total, method, paid_at, received_by | UNIQUE(institute_id, receipt_no) |
| `attendance` | id, institute_id, session_id, student_id, status, method, marked_at, marked_by (NULL = nightly job) | UNIQUE(session_id, student_id); status: PRESENT, ABSENT; method: DOOR, MANUAL, AUTO |
| `paper` | id, institute_id, course_id, title, held_on, max_marks, released_at (NULL = not released), created_by, created_at | |
| `mark` | id, institute_id, paper_id, student_id, score DECIMAL(5,1), feedback, updated_at | UNIQUE(paper_id, student_id). No row = absent |
| `material` | id, institute_id, course_id, title, file_name, content_type, size_bytes, storage_key, uploaded_by, created_at | UNIQUE(storage_key). The bytes are on disk, not in the table |
| `notification` | id, institute_id, recipient_user_id, type, title, body, read_at (NULL = unread), created_at | type: ABSENT, ABSENCE_CORRECTED, FEES_OVERDUE, SESSION_CANCELLED, SESSION_MOVED, RESULTS_RELEASED, PROGRESS_SUMMARY |
| `audit_log` | id, institute_id, actor_user_id, action, entity_type, entity_id, old_value (JSON), new_value (JSON), reason, created_at | insert-only |
| `ai_draft` | id, institute_id, type, course_id, student_id, paper_id, month, title, input_snapshot (TEXT holding JSON, like audit_log), content, status, created_by, created_at, reviewed_by, reviewed_at | type: RISK_EXPLANATION, PROGRESS_SUMMARY, FEEDBACK, PAPER; status: DRAFT, APPROVED, REJECTED |

**Student codes** are `<prefix>-<number>`, e.g. `RC-00042`. The prefix is chosen at sign-up.
`StudentCodeService` reads `institute.next_student_no` with `SELECT ... FOR UPDATE` and
increments it in the same transaction that saves the student, so concurrent registrations wait
for each other and never get the same number; a failed registration rolls the counter back too.

**Weekly timetable:** the class form always sends every slot; saving replaces the old
`course_schedule` rows (JPA `orphanRemoval`), which keeps the code simple.

The **audit log** was planned for `feat/fees` but is built in `feat/classes-students`, because
deactivating a user (this milestone) must already be audited.

**Invoices** (`InvoiceService`): one per student, class and month. `month` is stored as `'2026-12'`.
- Three things create them: the nightly job, enrolling a student (this month's invoice, full fee),
  and the "Create invoices" button (at most one month ahead). All are safe to repeat: only missing
  invoices are created, and UNIQUE(student_id, course_id, month) is the safety net.
- Only active enrolments of active students in active classes get one. Free classes (fee 0) and
  months before the student joined are skipped.
- `amount` is a copy of the class fee, so changing the fee later doesn't change old invoices.
- **Overdue** means still UNPAID after the due date: the 10th of the invoice's month, or 7 days after
  the invoice date (`created_at`), whichever is later (`FeeRules`). So a student who joins on the 25th
  of December has until 1 January. It is calculated, not stored.
- Status goes UNPAID -> PAID or UNPAID -> WAIVED, never back. Waiving needs a reason and is audited.

**Payments** (`PaymentService`): one payment is one receipt and pays one or more whole invoices of
one student. Receipt numbers (`R000042`) count up per institute, from `institute.next_receipt_no`.

**One lock for fees and student codes:** creating a month's invoices, paying and waiving first lock
the institute's row (`InstituteService.lockCurrent()`, `SELECT ... FOR UPDATE`). They therefore run
one at a time per institute: two counters can't take money for the same invoice, and two receipts
can't get the same number. Institutes don't wait for each other.

**Nightly job** (`FeeScheduler`, 00:15 Sri Lankan time): for each active institute,
`TenantContext.runAs(id, ...)` creates the current month's missing invoices in its own transaction.
It runs every night, not only on the 1st, so a night when the server was down is caught up the next
night. One institute failing is logged and doesn't stop the others.

**Sessions** (`SessionGenerator`, `SessionService`): a `course_session` is one lesson on a real date,
made from the weekly timetable for the next 4 weeks (28 days).
- Three things create them: the nightly job, saving a class, and the "Create sessions" button. All are
  safe to repeat: only missing sessions are created.
- `scheduled_date` and `scheduled_start` remember the timetable slot a session came from and never
  change. When Saturday's session moves to Sunday, the slot "Saturday" is still taken, so the next run
  doesn't create Saturday's session again.
- **Changing a class's timetable, hall or active flag** updates its coming sessions
  (`syncCourse`): matching ones get the new end time and hall, slots that are gone are deleted, new
  ones are created. Sessions that have started, have marks, or were moved or cancelled are not touched.
- **Cancel and move** need a reason and are audited. They are only possible while the session is
  SCHEDULED and nobody is marked. A move must be to a time still to come, and to a hall that is free
  then. (The weekly timetable itself is not checked for hall clashes.)
- `moved` is a flag, not a status, because a moved session is later closed like any other.

**Attendance** (`AttendanceService`): one row per session and student.
- **Who is expected:** active students enrolled on or before the session's date who hadn't left by then
  (`Enrollment.isExpectedOn`).
- **Scanning** works only on the session's own day. The answer is `MARKED`, `ALREADY_MARKED`,
  `NOT_ENROLLED` or `UNKNOWN_CODE`; the last two save nothing. Unpaid fees only give a warning, and
  teachers don't get it because they have no access to fees.
- **Closing** a session marks every expected student without a mark ABSENT (method AUTO).
- Changing a mark **after** closing is a correction and is audited; before closing it is not.

**Lock for one session:** scan, mark, close, cancel and move first lock the session's row
(`SessionService.lockVisible`, `SELECT ... FOR UPDATE`). So a scan can't slip in while someone
closes the session, and two door screens can't mark a student twice. Different sessions don't wait for
each other. Moving also needs the institute lock (two moves must not take the same hall) and always
takes it first: institute, then session. One fixed order means they can't block each other forever.

**Nightly job** (`SessionScheduler`, 00:30, built like `FeeScheduler`): closes sessions before today
that have at least one mark, then creates the missing sessions. A past session with **no** marks stays
open and is shown as "Not marked": the door screen was probably not used, and closing it would report a
whole class as absent.

**Notifications** (`NotificationService`): one row per message and user, shown under the bell.
- **Who is told what:** closing a session tells the parent of each absent student; a correction
  after closing tells the parent again (absent, or "was present after all"); cancelling or moving a
  session tells every student who was expected and their parents; the nightly fee job (`FeeScheduler`
  -> `OverdueFeeNotifier`) tells the student and the parent once about invoices that have just become
  overdue, and stamps them with `overdue_notified_at` so it never repeats.
- **One notice per login and event:** a parent with two children in a cancelled class gets one
  notice naming both. Missing or deactivated logins get nothing.
- **Same transaction:** notices are saved inside the transaction of the change they describe
  (`Propagation.MANDATORY`). If the change fails, there is no notice either.
- **Email** sits behind the `EmailSender` interface. `EmailNotifier` sends after the transaction
  commits (`@TransactionalEventListener(AFTER_COMMIT)`), so a rolled-back change sends nothing, and
  only to users with an email address. The only implementation, `LogEmailSender`, writes the user id
  and subject to the log (no address, no text). Real email = one more implementation.
- Each user only reaches their own notifications: every query filters by the logged-in user's id.
- Releasing a paper's results tells each student who has a mark and their parent (not absent ones).

**Papers and marks** (`PaperService`): a paper belongs to one class and has a date and a highest mark.
- **Who:** the owner and the class's teacher create papers, enter marks and release; office staff only
  look. Every change first locks the paper's row (`findByIdForUpdate`), so a release can't slip in
  while someone saves the grid.
- **The grid** lists every student expected on the paper's date (`Enrollment.isExpectedOn`, as for
  attendance) plus anyone who already has a mark. It is saved as a whole: unchanged rows are skipped.
- **Absent = no mark row.** A blank score deletes the mark. Absent students are not counted in the
  average, highest, lowest or rank, and are not the same as 0. Feedback needs a score.
- A score is 0 to `max_marks` in half marks (41.5). Lowering `max_marks` below an existing mark is refused.
- **Release** (`released_at`) can't be undone and needs at least one mark. Before it, students and
  parents see nothing of the paper. After it, every change or removal of a mark is audited as
  `MARK_CHANGED` (old and new score and feedback). A paper can be deleted only before release and
  while it has no marks.

**Results** (`ResultService`, `PaperStatistics`): calculated when asked, never stored.
- Per paper: number sat, average (1 decimal), highest, lowest; per student: score, % of `max_marks`,
  class average in %, rank and feedback.
- **Rank** = 1 + the number of students with a better score, so ties share a rank (1, 2, 2, 4).
- Teachers, the office and the owner see every paper with the rank. Students and parents
  (`/api/results/mine`) see released papers only, and the rank only when the owner turned on
  `institute.show_rank` (Settings, audited as `SETTINGS_CHANGED`).
- The progress chart shows percentages, so papers with different highest marks can be compared.

**Materials** (`MaterialService`, `FileStorage`): files for a class (notes, model papers).
- PDF, JPEG or PNG up to 20 MB. The type is read from the file's first bytes (`%PDF-`, the PNG
  signature, `FF D8 FF`), not from its name or the browser's claim. Spring refuses bigger uploads
  (413); nginx allows 25 MB so that Spring, not nginx, gives the message.
- Files are saved as `APP_UPLOAD_DIR/<institute id>/<random UUID>`: the user's file name never
  becomes a path, and each institute has its own folder. On the server the folder is the Docker volume
  `uploads`. Only `FileStorage` touches the disk.
- Download goes through the API (`/api/materials/{id}/file`), never as a static file, so the same
  checks as for the list apply: owner, office, the class's teacher, and students and parents with an
  active enrolment in the class. It is sent as an attachment with `X-Content-Type-Options: nosniff`.
- Deleting removes the row first, then the file.

**Owner reports** (`ReportService`, `GET /api/reports/dashboard`, owner only): the owner's home page.
Calculated on each request from plain JPQL rows and grouped in Java; nothing is stored.
- **Income** is cash received: the amounts of the invoices each payment paid, counted in the month of
  the payment's `paid_at`, per class, for the last 6 months. A December fee paid in January counts in
  January, so the figures match the receipts. Unpaid and waived invoices never count.
- **Unpaid** = UNPAID invoices of this month and earlier, per class; the overdue part uses `FeeRules`.
- **Attendance** = PRESENT ÷ marked students, per week (Monday to Sunday) for 12 weeks, and per class
  for the last 4 weeks against the 4 before. Only **closed** sessions count: an open session has only
  its present students marked and would look like 100 %.
- **Results by class**: papers of the last 6 months with at least one mark; each paper's class average
  in % (absent students left out, `PaperStatistics`), then the average of those per class.
- `ReportService.dashboard(LocalDate)` takes the day, so tests can look at the report "as of" next month.

The at-risk score is **not stored**: `RiskScoreService` calculates it from attendance, invoices
and marks when needed (rules in section 11).

Each milestone adds its tables in a new Flyway migration (`V1__auth_tenancy.sql`,
`V2__classes_students.sql`, ...). Applied migrations are never edited.

## 6. Backend structure

Package `me.asell.classlink`, organised **by feature**:

```
me.asell.classlink
├── ClassLinkApplication
├── config/        SecurityConfig, JpaConfig, ClockConfig, SchedulingConfig
├── common/        TenantScopedEntity, ApiError, GlobalExceptionHandler, exceptions
├── tenant/        TenantContext, TenantFilter, TenantIdResolver, Institute, InstituteService, InstituteController (+ settings)
├── auth/          JwtService, JwtAuthFilter, AuthController, AuthService, CurrentUser
├── user/          AppUser, Role, UserRepository, UserService, UserController
├── student/       Student, StudentCodeService, Enrollment, TimetableService, StudentController
├── course/        Course, Hall, CourseSchedule, CourseController, CourseSession, SessionGenerator, SessionService
├── fee/           FeeInvoice, Payment, InvoiceService, PaymentService, FeeRules, FeeScheduler, MyFeesService
├── attendance/    Attendance, AttendanceService, AttendanceQueryService, SessionScheduler
├── exam/          Paper, Mark, PaperService, PaperStatistics, ResultService, PaperController
├── material/      Material, FileStorage, MaterialService, MaterialController
├── notification/  Notification, NotificationService, EmailSender, LogEmailSender, EmailNotifier
├── report/        ReportService (owner dashboard), ReportController
├── audit/         AuditLog, AuditService, AuditLogController (owner's page)
├── ai/            AiWriter (+ ClaudeAiWriter, UnavailableAiWriter, SampleAiWriter, AiConfig), Prompts,
│                  AiFacts, RiskRules, RiskScoreService, AiDraft, AiDraftService, AiController, RiskController
├── demo/          DemoPlan(s), DemoBuilder, DemoDataService, DemoScheduler, DemoLogins (section 12)
└── health/        HealthController
```

Inside a feature: `Xxx` (entity), `XxxRepository`, `XxxService` (business rules, transactions),
`XxxController` (HTTP only), `dto/` (Java records). Controllers never return entities.

## 7. Frontend structure

```
src/
├── main.tsx, App.tsx
├── routes/            router.tsx, RequireAuth.tsx, RequireRole.tsx
├── lib/               api.ts, queryClient.ts, tenant.ts, utils.ts, theme.ts, toast.ts
├── components/ui/     shadcn/ui components (generated, then owned by us)
├── components/layout/ AppShell (top bar, grouped sidebar, phone menu), nav.ts, ThemeControls
├── features/<name>/   api.ts (TanStack Query hooks), *Page.tsx, components/
└── types/             API types shared between features
```

- `lib/tenant.ts` works out from `window.location.hostname` whether we are on the platform site
  (`classlink.asell.me`) or an institute (`royal.classlink.asell.me`), using `VITE_BASE_DOMAIN`.
- Every API call goes through `lib/api.ts` (relative `/api/...` URLs, cookies included,
  CSRF header added, errors turned into exceptions). File uploads use `apiUpload` (FormData).
- Charts use Recharts (from `feat/papers-marks`: the progress chart in `features/results`).

### Frontend look (`feat/ui-polish`)

- **Layout:** the top bar and the sidebar stay put; only `<main>` scrolls. The sidebar groups pages
  (Teaching, Money, Admin; `nav.ts`) and marks the current page with a black pill. On a phone the same
  list opens in a sheet. The user's name opens a menu with Theme, Change password and Log out.
- **Black and white, colour only for status.** All colours are CSS variables (shadcn tokens) in
  `index.css`. The only colours are the status tokens `--status-good`, `--status-warn`,
  `--status-bad` (and `-soft` backgrounds), used by badges and overdue amounts; red `destructive`
  stays for errors. Charts use `--series-1`, which is the text colour. The door screen keeps its own
  green/amber/red so it can be read from a distance.
- **Dark mode:** `lib/theme.ts` stores Light, Dark or System in `localStorage` (`classlink-theme`;
  System means no key) and puts `class="dark"` on `<html>`; `.dark` in `index.css` switches every token.
  A few lines of script in `index.html` do the same before anything else loads, so a dark page never
  flashes white. This is the only thing the frontend keeps in `localStorage`, and it is not about auth.
- **Print is always light:** the dark tokens only apply on screen (`@media screen`), so receipts, paper
  drafts and student cards print in black on white even from dark mode.
- **Dot grid:** one utility, `bg-dot-grid`, draws a faint dot pattern (CSS `radial-gradient`, fixed
  while scrolling) behind the login and sign-up pages and, fainter, behind the app's content area.
  Everything with content sits on a solid card (`bg-card`), so no dots show behind text, numbers or
  chart lines; page titles are the exception. No dots in print or on the door screen.
- **Shared pieces:** `PageHeader`, `StatCard`, `EmptyState`, `PageLoader`/`SectionLoader` (grey
  skeletons), `TableBox`, `Logo` (the dots "C", in the text colour) and toasts (`toast.success(...)` from
  `lib/toast.ts`, on Base UI's toast) for "saved" moments. No new libraries: the new shadcn parts
  (menu, sheet, skeleton) are built on Base UI, which was already installed.

## 8. Local development

| What | Where |
|---|---|
| MySQL | `docker compose --env-file .env -f infra/docker-compose.yml up -d mysql` (port 3306 on localhost) |
| Backend | `./mvnw spring-boot:run` (port 8080; reads `.env` in the repo root) |
| Frontend | `npm run dev` (port 5173). Vite proxies `/api` to `http://localhost:8080` and keeps the `Host` header |
| Platform site | `http://localhost:5173` |
| Institute | `http://royal.localhost:5173` (browsers resolve `*.localhost` to 127.0.0.1, no hosts file needed) |

## 9. Deployment

Live: `https://classlink.asell.me` (platform site) and `https://<slug>.classlink.asell.me` (institutes),
on one AWS EC2 t3.small in Sydney (Ubuntu 24.04, 2 GB RAM, 30 GB disk, Elastic IP 15.134.52.36).
The server setup steps, in order, are in the backend README ("Deployment").

### 9.1 What runs on the server

`infra/docker-compose.prod.yml` (installed as `/opt/classlink/docker-compose.yml`):

| Service | Image | Memory limit |
|---|---|---|
| `nginx` | `ghcr.io/ratchet3064/classlink-nginx` (built from `infra/nginx/`): TLS, routing, per-IP limits | 64 MB |
| `frontend` | `ghcr.io/ratchet3064/classlink-frontend`: nginx serving the React build | 32 MB |
| `backend` | `ghcr.io/ratchet3064/classlink-backend` | 900 MB |
| `mysql` | `mysql:8.4` | 640 MB |

- **Edge nginx** (`infra/nginx/default.conf`): `classlink.asell.me` and `*.classlink.asell.me` only.
  - HTTP redirects to HTTPS. Any other host name gets no answer, and on HTTPS the handshake is refused.
  - `/api/` goes to the backend with the `Host` header (the tenant) and the visitor's IP in
    `X-Forwarded-For`. It sets that header rather than appending to it, so a visitor can't fake their IP.
  - Everything else goes to the frontend.
  - The containers are looked up through Docker's DNS on each request, so a replaced container is found at once.
  - `/api/platform/admin` always answers 404 from outside.
  - Per-IP limits: login 60 a minute (burst 30), sign-up 10 a minute, slug check 60 a minute. They are
    generous because many users share one IP (mobile carriers, one Wi-Fi in a hall).
- **Certificate:** a Let's Encrypt wildcard certificate for `classlink.asell.me` and
  `*.classlink.asell.me`.
  - certbot runs on the host (snap) with the Cloudflare DNS plugin, so this is the DNS-01 challenge and
    needs no open port.
  - The Cloudflare token can only edit DNS of `asell.me`. It is in `/root/.secrets/cloudflare.ini`
    (root only).
  - certbot's timer renews the certificate. A renewal hook (`infra/server/certbot-reload-nginx.sh`)
    reloads nginx.
  - nginx mounts the whole `/etc/letsencrypt` read-only, because `live/` holds links into `archive/`.
- **Memory for 2 GB RAM:**
  - JVM: `-Xms256m -Xmx512m`, metaspace 192 MB, Serial GC; Hikari pool 5; Tomcat 50 threads.
  - MySQL: `innodb_buffer_pool_size=192M`, `performance_schema=OFF` (saves about 200 MB), 30 connections.
  - The OS: a 2 GB swap file with `vm.swappiness=10` (`infra/server/prepare.sh`).
  - Measured with the demo data loaded: backend about 430 MB, MySQL about 220 MB, the two nginx
    containers about 20 MB.
- **Logs** use Docker's `local` driver: 10 MB × 3 files per container.

> Why not Cloudflare's SSL: Cloudflare's free Universal SSL covers only one level of subdomain
> (`*.asell.me`), not `*.classlink.asell.me`. So the records are DNS-only and nginx terminates TLS.

### 9.2 Continuous deployment ("pull" deploys)

GitHub Actions never logs in to the server: SSH (port 22) is open only to the owner's home IP, and
GitHub holds no SSH key, AWS key or server address.

1. **GitHub Actions** builds images and publishes them to GHCR. This happens only when the repository
   variable `DEPLOY_ENABLED` is `true`, and only on a push to `main` or "Run workflow". Otherwise those
   jobs are skipped, while tests and builds always run.
   - Backend: the backend and edge-nginx images are built while the tests run, pushed as `:<commit>`,
     and tagged `:prod` once the tests pass.
   - Frontend: lint and build, then `dist/version.txt` (the commit) and the image, `:<commit>` and `:prod`.
   - Each image carries the label `org.opencontainers.image.revision=<commit>`.
   - The backend reports its commit in `/api/health` (`version`, from `APP_VERSION`).
2. **The server** (`classlink-deploy.timer`, every minute) runs `infra/server/deploy.sh`:
   1. Pull the three `:prod` images and read their commits. Nothing new means nothing to do.
   2. If the backend changes, back up the database first (`pre-deploy-<commit>.sql.gz`), because Flyway
      migrations only go forward.
   3. Write the commits to `versions.env` (the previous file is kept as `versions.env.prev`) and run
      `docker compose up -d`. Only the changed containers are replaced.
   4. Health check through nginx and TLS on the server itself, for up to 5 minutes: `/api/health`
      must report the new backend commit, and `/version.txt` the new frontend commit.
   5. If it isn't healthy, roll back: the failed commits are written to `failed-releases` (never tried
      again), `versions.env.prev` is restored, and the old containers start again. The run exits as
      failed, which shows in `systemctl status classlink-deploy` and `journalctl -u classlink-deploy`.
3. **GitHub Actions** (the `live` job) waits up to 10 minutes until the public site reports the new
   commit. It prints the time from the push. If the site doesn't switch, the job fails with an error
   that says the server rolled back or didn't pick the release up.

Updating the server's own files (compose file, scripts, timers) is a manual step:
`git pull && sudo infra/server/install.sh` in the server's clone of this repo. A change to the
edge-nginx config is released like code (it is an image).

### 9.3 Backups and restore

- `classlink-backup.timer`, every night at 02:30 Asia/Colombo (before the 03:00 demo rebuild), runs
  `backup.sh`:
  - `db-<date>.sql.gz`: `mysqldump --single-transaction`, run inside the mysql container, so the password
    never appears on a command line.
  - `uploads-<date>.tar.gz`: the `uploads` volume.
  - Both are kept for 14 days in `/opt/classlink/backups` (root only). The 5 newest pre-deploy dumps are kept too.
- **Off-server copy:** an `scp` to the owner's laptop now and then (backend README). Nothing is copied
  to paid storage.
- **Restore:** `restore.sh <db file> [<uploads file>]`. After typing the domain to confirm, it stops the
  backend, recreates the database from the dump, replaces the uploads, starts the backend and waits
  for health.

### 9.4 Platform admin (junk institutes)

- **Command:** `sudo /opt/classlink/admin.sh list | delete <slug>`, on the server only.
- **How it reaches the backend:** it calls `/api/platform/admin/institutes` on `127.0.0.1:8080`.
  The `X-Admin-Token` header carries `APP_ADMIN_TOKEN` from `.env`, passed to curl on stdin so it
  never shows in the process list.
- **Backend side:**
  - `AdminTokenFilter` compares the token in constant time and grants the request `ROLE_PLATFORM_ADMIN`.
  - With no token configured, the admin API doesn't exist (404).
  - nginx hides it from the internet.
- **Delete:**
  - `PlatformAdminService.delete` needs the slug typed twice.
  - It refuses demo institutes.
  - It removes every row with `InstituteEraser` (the same code as the demo rebuild) in one
    transaction, and the files after commit.
- **Sign-up limit:** public sign-ups are limited per IP (`SignUpRateLimit`: `APP_SIGNUP_LIMIT_PER_DAY`,
  default 10 in 24 hours, in memory) on top of nginx's per-minute limit.

## 10. Configuration and secrets

- Never committed. Each repo has `.env.example` listing every variable; real values live in
  `.env` (git-ignored) locally and `/opt/classlink/.env` on the server (root only, made from
  `infra/server/production.env.example`).
- Backend reads `.env` via `spring.config.import=optional:file:.env[.properties]`; Docker
  Compose reads the same keys.
- Backend variables: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD`,
  `JWT_SECRET`, `APP_COOKIE_SECURE`, `APP_BASE_DOMAIN`, `APP_UPLOAD_DIR` (where materials are
  stored; `/data/uploads` in Docker, a named volume), `ANTHROPIC_API_KEY` (empty = AI off),
  `APP_AI_FAKE` (`true` = fixed sample texts instead of the AI, for local demos; never in production),
  `APP_AI_MODEL` (default `claude-sonnet-5-5`), `APP_AI_DAILY_LIMIT` (AI drafts per institute per day,
  default 100), `APP_AI_DEMO_DAILY_LIMIT` (the same for the demo institutes, default 20),
  `APP_DEMO_DATA` (`true` = the public demo institutes, section 12; `true` on the live site),
  `APP_ADMIN_TOKEN` (the platform admin API, section 9.4; empty = off),
  `APP_SIGNUP_LIMIT_PER_DAY` (new institutes per IP in 24 hours, default 10), `APP_VERSION` (the git commit,
  set in the image by CI; `dev` locally).
- Server-only: `REGISTRY` (default `ghcr.io/ratchet3064`); `versions.env` is written by `deploy.sh`.
- Frontend variables: `VITE_BASE_DOMAIN` (public, baked into the build, not a secret).

## 11. AI design

**Who writes the text.** The app only knows the `AiWriter` interface
(`write(type, instructions, factsJson)`). `AiConfig` picks one implementation at start-up:

| Setting | Writer | Effect |
|---|---|---|
| `ANTHROPIC_API_KEY` set | `ClaudeAiWriter` | The **only** class that calls Claude (official Anthropic Java SDK 3.24.0, model from `APP_AI_MODEL`, default `claude-sonnet-5-5`; effort low for short texts and medium for papers, 100 s timeout, one retry). On Sonnet and Opus, server-side refusal fallbacks are on: a request the model declines is retried on a fallback model (Haiku has none). A request that still stops early (declined or cut off) is not saved. Logs only the type and token counts, never the facts or the text. |
| key empty | `UnavailableAiWriter` | `GET /api/ai/status` says unavailable; AI buttons are disabled; AI requests answer 503 "AI is not set up". Everything else works. |
| `APP_AI_FAKE=true` | `SampleAiWriter` | Fixed sample texts, marked "Sample text (no AI was used)", for local demos. |

**Which model, and what it costs.** One setting, `APP_AI_MODEL`, for all four features, at low
effort (papers: medium). The default is **Claude Sonnet 5.5** (`claude-sonnet-5-5`). Prices per
million tokens (input / output): Opus 5.5 $4 / $20, Sonnet 5.5 $2 / $10, Haiku 5.5 $0.10 / $0.50.
A summary or feedback is under 1,000 tokens in and a few hundred out, so **under 1 US cent on Sonnet**
(about 1–2 cents on Opus); a paper draft is more, a few cents. These are estimates until measured with
a real key. Why Sonnet:
- Half the price of Opus, and the tasks are short and well-defined (write a few sentences from
  given facts). The site is public, so cost per visitor click matters.
- It keeps the server-side refusal fallbacks (Haiku 5.5 has none, so a declined request just fails).
- Every text is still reviewed by a teacher before a student or parent sees it, which catches the odd
  weak sentence.
`APP_AI_MODEL=claude-opus-5-5` switches to Opus if the texts aren't good enough (try the same students
with both and compare). `claude-haiku-5-5` also works (fallbacks are then left out), but is not
recommended for texts that go to parents.

Integration tests replace the writer with `support/FakeAiWriter` (`@Primary`), which records what it
was sent, so tests prove which facts reach the AI. No test or CI run calls Claude.

**Daily limit.** `AiDailyLimit` allows `APP_AI_DAILY_LIMIT` (default 100) drafts per institute per day,
and `APP_AI_DEMO_DAILY_LIMIT` (default 20) in the demo institutes, counted from `ai_draft.created_at`
(the demo's pre-written examples don't count). "Day" means the Sri Lankan date: `created_at` and the start of
today both come from the app's `Clock` (Asia/Colombo), so the count starts again at midnight in Colombo
(18:30 UTC), whatever the machine's own time zone is. It is checked in step 1, before the AI is asked; over
the limit the answer is 429 "Today's AI limit for this institute is reached. Try again tomorrow."
Failed calls save nothing, so they don't count. `GET /api/ai/status` also returns `usedToday` and
`dailyLimit`, so the frontend turns the AI buttons off and says why, instead of showing an error.
It keeps the public demo (section 12) from running up the API bill.

**One draft = three steps** (`AiDraftService`, `RiskScoreService.explain`):
1. In a short transaction: check who may ask (`CourseService.findVisible`), gather the facts and turn
   them into JSON (`AiFacts.json`).
2. With **no transaction open**, ask the writer (it can take many seconds; no database connection waits).
3. In a second short transaction: check again what could have changed, then save an `ai_draft` with
   the same JSON as `input_snapshot` and status `DRAFT`.
If the writer fails, nothing is saved and the user gets a 503 message; the rule-based facts still show.

**The facts (minimum data).** All instructions are in `Prompts`: use only the given facts, never
invent anything, call the student only by the first name, plain text. `AiFacts.firstName` skips
initials ("K. A. Kasun Perera" -> "Kasun"). Never sent: full name, student code, phone, school,
parent, or any other student's name (only class averages).

| Type | Asked by | Facts sent | Who sees the text |
|---|---|---|---|
| `RISK_EXPLANATION` (A1) | owner, office, teacher | first name, grade, subjects, the rule reasons | only the person who asked, on the at-risk page, marked "AI explanation"; never students or parents, so not reviewed |
| `PROGRESS_SUMMARY` (A2) | owner, class teacher | first name, subject, grade, month, sessions attended / held (closed sessions of that month), **released** papers of that month (score or absent, %, class average %, the teacher's feedback) | the teacher; after **approval** also the student and parent (My results + `PROGRESS_SUMMARY` notice) |
| `FEEDBACK` (A3) | owner, class teacher | first name, subject, grade, paper title, score, %, class average %, the student's last 5 earlier % in the class | the teacher; "Use" approves it and puts the text in the grid's feedback box; it is saved only when the teacher presses Save marks |
| `PAPER` (A3) | owner, class teacher | subject, grade, exam level, topic, number of questions, highest mark, the teacher's notes | the teacher; once approved it can be printed (with or without the marking guide). It never creates a `paper` row |

**Review.** `PUT /api/ai-drafts/{id}` saves edits; `/approve` (with the final text) and `/reject` are
final. Only the owner and the class's teacher review; the row is locked first, so a double click can't
notify twice. One summary per student, class and month unless the earlier one was rejected.

**At-risk rules** (`RiskRules`, plain code, unit-tested; the AI never decides who is at risk):

| Rule | Points |
|---|---|
| Attendance in closed sessions of the last 4 weeks (at least 2 sessions): below 50 % / below 75 % | 3 / 2 |
| Overdue invoices (`FeeRules`): 1 / 2 or more (owner and office only; teachers never see fees) | 1 / 2 |
| Latest paper sat in the last 3 months below 40 % | 2 |
| Latest paper 15 points or more below the average of the earlier ones (last 3 months) | 1 |

A student is listed from **3 points**. Teachers only see their own classes' attendance and papers.

## 12. Demo institutes

The live site has two public demo institutes, switched on with `APP_DEMO_DATA=true`:
**Vertex Academy** (`vertex`, codes `VA-00001`: 92 students, 6 classes, 4 teachers, 26 weeks of
history, so the 6-month charts are full) and **Prism Tuition** (`prism`, `PT-00001`: 10 students, 1 class, 4 weeks), which shows that
institutes can't see each other. Both are fictional. Their logins are on their login page
(`DemoLogins`, password `classlink-demo`).

- `institute.demo` (V8) marks them. **Only an institute with `demo = true` and one of the two slugs is
  ever cleared**; both slugs are reserved, so nobody can sign up with them.
- `DemoScheduler`: builds a missing demo institute when the app starts, and rebuilds both every night at
  03:00 (after the fee and session jobs), so visitors' changes are gone each morning.
- `DemoDataService.rebuild`: in **one transaction** (a failed build keeps the old data), as that tenant:
  `InstituteEraser` does JPQL bulk deletes of every tenant table in foreign-key order (`CLEAR_ORDER`; a new
  tenant table must be added there, and `InstituteEraserTest` fails if one is missing), each also with
  `where e.instituteId = :institute` as a second guard; then `DemoBuilder`. Material files are deleted
  after the commit. `audit_log` rows are only ever deleted here and when the platform admin deletes a
  junk institute (section 9.4).
- `DemoBuilder` turns a `DemoPlan` (plain data in `DemoPlans`) into rows with the app's own entities and
  services, with dates relative to today and a fixed random seed (same people every night):
  - sessions only from `SessionGenerator`, run "as of" every 4 weeks of the history and then today
  - past sessions closed with attendance; each student is regular, average or slipping, so about 6 are flagged at risk
  - invoices every month, most paid on realistic dates (receipts numbered in date order), a few overdue
  - a paper every two weeks per class, with marks and some teacher comments (after all topics, "Revision: ..." papers); the newest may still be unreleased
  - the office cancels and moves a session next week, and the owner waives one invoice: real service calls, so they are audited and send notices. `AuditService.replayAt` dates their audit rows when they "happened" (the waiver in the first week of the history, the session changes yesterday afternoon) instead of at build time; every real request is dated now (`Clock`). The audit page lists newest first by that time
  - absence, results and overdue notices
  - two small PDF materials (`src/main/resources/demo/`)
- **Pre-written AI examples**, so the AI pages aren't empty: last month's progress summaries for three
  students of Combined Maths - Grade 12 (VA-00001 among them) and one paper draft, approved by the
  class teacher. They are **not written by the AI**: `DemoTexts` fills a template from the same facts a
  real summary gets (`AiDraftService.summaryFacts`). They have `ai_draft.demo_example = true`, show a
  "Demo example" badge instead of the AI badge, and don't count towards the daily limit. Every other
  AI text in the demo is written live by the AI.
- **No lock-outs:** in a demo institute nobody can change or reset a password or deactivate a login
  (`DemoGuard`, 409). Everything else can be changed. One BCrypt hash is shared by all demo accounts,
  so a build takes about 10 seconds.
