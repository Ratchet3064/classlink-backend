# classlink-backend

REST API for **ClassLink**, a multi-tenant management system for Sri Lankan tuition institutes.
Each institute gets its own subdomain (`royal.classlink.asell.me`), and its data is kept separate
in a shared MySQL database using Hibernate's `@TenantId`.

- Frontend: [classlink-frontend](https://github.com/Ratchet3064/classlink-frontend)
- Live: https://classlink.asell.me

## Documentation

Project documentation for both repos lives in [`docs/`](docs/):

- [`docs/spec.md`](docs/spec.md): requirements, AI features and their guardrails, milestones.
- [`docs/architecture.md`](docs/architecture.md): design: multi-tenancy, security, data model,
  API, deployment.

The original project brief (`docs/ClassLink.pdf`) is kept locally and is not in git.

## Tech

Spring Boot 3.5 · Java 17 · Spring Security · Spring Data JPA (Hibernate 6) · Flyway · MySQL 8 ·
JUnit 5 + Testcontainers · Docker · GitHub Actions · GHCR

## Run locally

Requirements: JDK 17, Docker Desktop.

```bash
cp .env.example .env            # then set the passwords, and JWT_SECRET:
openssl rand -base64 48         #   paste the output as JWT_SECRET=... in .env
docker compose --env-file .env -f infra/docker-compose.yml up -d mysql
./mvnw spring-boot:run
curl http://localhost:8080/api/health      # {"status":"UP","database":"UP"}
```

Then run the frontend (`npm run dev` in classlink-frontend):

1. Open http://localhost:5173 (the platform site) and register an institute, e.g. slug `royal`
   with student code prefix `RC`.
2. Go to http://royal.localhost:5173/login and log in as the owner you just created.
3. As the owner: add a teacher and an office staff member (Staff), a hall (Halls) and a class
   with its weekly timetable (Classes).
4. As staff: register a student with a parent account (Students), enrol them in the class, and
   print the student card. Then log in as the student with their code (`RC-00001`), and as the
   parent with their email, and look at Timetable.
5. Enrolling created this month's invoice. As staff open Collect fees, type `RC-00001` and press
   Enter (a USB QR scanner does the same), take the payment and print the receipt. Fees shows who
   has and hasn't paid; waive an invoice there, then find it in the owner's Audit log. The parent
   sees the result under My fees.
6. As staff open Sessions: every class has its sessions for the next 4 weeks. Open today's Door screen
   and scan or type `RC-00001`, then close the session; whoever wasn't scanned is marked absent. Move
   or cancel another session, and look at the student's Timetable and My attendance. (No session
   today? Add a timetable slot for today to the class.)
7. Log in as the parent of a student who was absent: the bell shows the absence notice. Cancelling or
   moving a session also notifies the class's students and parents. The backend log shows a line per
   email that would have been sent.

## How multi-tenancy works

1. `TenantFilter` reads the host name: `royal.localhost` -> slug `royal` -> institute id, stored in
   `TenantContext` for this request. Unknown institute -> 404.
2. Every tenant entity extends `TenantScopedEntity` (`@TenantId institute_id`). Hibernate asks
   `TenantIdResolver` for the current institute and adds `where institute_id = ?` to every query,
   and fills `institute_id` on every insert.
3. The login token (cookie `CL_SESSION`) contains the institute id. `JwtAuthFilter` returns 403
   if it differs from the subdomain's institute.

`TenantIsolationTest` proves all of this against a real MySQL, including that one institute
can't see or use another's students, classes, halls, teachers or parents.

## Students, codes and logins

- **Student code** `RC-00042`: the institute's prefix (chosen at sign-up) and a running number.
  The counter is a column on the institute row, read with `SELECT ... FOR UPDATE`
  (`InstituteRepository.findByIdForUpdate`), so two registrations at the same moment never get
  the same number. The code is printed with a QR code on the student card.
- **Logins:** students log in with their code, everyone else with their email. A student and a
  parent each have their own login (`app_user` row). A parent can be linked to several students.
- **Registering** a student, their parent and the student's login is one transaction: if anything
  fails (e.g. the parent's email is taken), nothing is saved and no code is used up.

## Fees

- **Invoices** are created every night for the current month (`FeeScheduler`), when a student is
  enrolled, and by a button. Repeating any of these never creates duplicates.
- **Paying** marks one or more invoices of one student as PAID and gives them one receipt with the
  next number of that institute. The institute's row is locked first, so two counters can't take
  money for the same invoice.
- **Overdue** = still unpaid after the 10th of the month or 7 days after the invoice date,
  whichever is later. **Waiving** needs a reason and is written
  to the audit log.

## Sessions and attendance

- **Sessions** are real dates made from the weekly timetable, 4 weeks ahead: every night
  (`SessionScheduler`), when a class is saved, and by a button. Repeating never creates duplicates,
  because each session remembers the timetable slot it came from, even after it is moved.
- **Door screen:** the card's QR code marks the student present. Wrong cards save nothing; unpaid fees
  only give a warning.
- **Closing** a session marks everyone else absent. Forgotten sessions close themselves the next
  night, unless nobody was marked at all.
- **Cancelling, moving,** and correcting attendance after closing are written to the audit log.

## Notifications

- Parents hear about absences (and corrections), students and parents about cancelled and moved
  sessions, and, once per invoice, about overdue fees (nightly, in `FeeScheduler`).
- A notice is saved in the same transaction as the change it describes. Email goes through the
  `EmailSender` interface after the transaction commits; for now it only writes a log line.

## Papers, marks and materials

- The owner and the class's teacher create **papers** and type marks into a grid (whole grid saved at
  once). A blank score means absent: no row, not 0, and not counted in the average or rank.
- **Release results** shows the paper to students and parents and notifies them. After release every
  change to a mark is written to the audit log.
- **Results** (average, highest, lowest, rank, %) are calculated when asked. Students see their rank
  only if the owner turned it on in Settings.
- **Materials** (PDF, JPEG, PNG, at most 20 MB) are stored on disk under
  `APP_UPLOAD_DIR/<institute id>/<random name>` and downloaded only through the API, which checks who
  may see them. Locally that is `./uploads` (git-ignored); on the server the Docker volume `uploads`.

## Owner reports

The owner's home page shows cash received per class and month (by payment date), unpaid and overdue
fees, weekly attendance from closed sessions, and results by class. Everything is calculated on each
request by `ReportService`; nothing is stored.

Details: [`docs/architecture.md`](docs/architecture.md), section 5.

## AI features

Three places use the Claude API (details: [`docs/architecture.md`](docs/architecture.md), section 11):

- **At-risk students:** plain rules (attendance, overdue fees, low or falling marks) give points; from
  3 points a student is listed with the reasons. "Explain with AI" adds a short explanation, for staff only.
- **Progress summaries:** the teacher drafts a summary per student for a month, edits it and approves
  it; only then do the student and parent see it (and get a notice).
- **Feedback and paper drafts:** "Suggest feedback" in the marks grid, and draft papers with a marking
  guide that can be printed once approved.

The AI never changes data: it only writes `ai_draft` rows with the exact facts it was given.
Only `ai/ClaudeAiWriter` calls Claude.

To turn it on, set `ANTHROPIC_API_KEY` in `.env` (on the server in `/opt/classlink/.env`, then
`sudo /opt/classlink/deploy.sh --apply-settings`). Without a key the AI buttons say "AI is not set up" and everything else
works. For a local demo without a key, set `APP_AI_FAKE=true`: the AI buttons then give fixed sample
texts marked "no AI was used". Tests never call Claude (`support/FakeAiWriter`).

Try it locally (with a key or `APP_AI_FAKE=true`):
1. As the owner, open **At-risk students** and press **Explain with AI** on a listed student.
2. As the class teacher, open a class -> **Progress summaries**, pick a month, **Draft summaries**,
   edit one and **Approve and send**; log in as that student's parent: the notice and **My results**
   show the edited text.
3. In a paper's marks grid, press the sparkle next to a saved score, edit and **Use**, then **Save marks**.
4. Class -> **Paper drafts**: draft, approve, print with or without the marking guide.

## Demo institutes

With `APP_DEMO_DATA=true` the backend creates two fictional institutes when it starts (if they
don't exist yet) and rebuilds them every night at 03:00, with dates relative to today:

| Institute | Address | What's in it |
|---|---|---|
| Vertex Academy | https://vertex.classlink.asell.me (locally http://vertex.localhost:5173) | 92 students, 6 classes, 4 teachers, 26 weeks of attendance, fees, papers and marks, and a few approved "Demo example" AI texts |
| Prism Tuition | https://prism.classlink.asell.me (locally http://prism.localhost:5173) | 10 students, 1 class, 4 weeks: shows that institutes are kept apart |

Every login uses the password `classlink-demo`. The login page has a button for each:

| Role | Vertex | Prism |
|---|---|---|
| Owner | `owner@vertex.example` | `owner@prism.example` |
| Office staff | `office@vertex.example` | (the owner takes the fees) |
| Teacher | `teacher@vertex.example` (both Combined Maths classes) | `teacher@prism.example` |
| Student | `VA-00001` | `PT-00001` |
| Parent | `parent@vertex.example` (two children) | `parent@prism.example` |

Visitors may change anything; the night undoes it. Passwords can't be changed and logins can't be
deactivated there, so nobody locks the others out. Only institutes marked as demo are ever rebuilt.
Details: [`docs/architecture.md`](docs/architecture.md), section 12.

## API so far

| Method | Path | Who | What |
|---|---|---|---|
| GET | `/api/health` | anyone, any host | app + database status |
| GET | `/api/auth/csrf` | anyone, any host | issues the `XSRF-TOKEN` cookie |
| POST | `/api/platform/institutes` | anyone, platform host | register an institute + owner |
| GET | `/api/platform/slug-available?slug=` | anyone, platform host | is this subdomain free? |
| GET | `/api/institute` | anyone, institute host | institute name (login page) |
| POST | `/api/auth/login` | anyone, institute host | email or student code + password -> `CL_SESSION` cookie |
| POST | `/api/auth/logout` | anyone | clears the cookie |
| GET | `/api/auth/me` | logged in | current user + institute |
| PUT | `/api/auth/password` | logged in | change own password |
| GET, POST | `/api/users` | OWNER | staff and teacher accounts: list, add |
| PUT | `/api/users/{id}` | OWNER | edit name and phone |
| PUT | `/api/users/{id}/active` | OWNER, STAFF | (de)activate a login (audited). Staff: only students and parents |
| PUT | `/api/users/{id}/password` | OWNER, STAFF | reset someone's password (same rule) |
| GET | `/api/users/teachers` | OWNER, STAFF | active teachers (class form) |
| GET | `/api/users/parents?q=` | OWNER, STAFF | find parents to link to a student |
| GET, POST | `/api/halls` | OWNER, STAFF | halls: list, add |
| PUT, DELETE | `/api/halls/{id}` | OWNER, STAFF | edit; delete only if no class uses it (else 409) |
| GET | `/api/courses` | OWNER, STAFF, TEACHER | classes (a teacher gets only their own) |
| POST | `/api/courses` | OWNER, STAFF | new class with its weekly timetable |
| GET, PUT | `/api/courses/{id}` | read: + own TEACHER; edit: OWNER, STAFF | one class; edit replaces the whole timetable |
| PUT | `/api/courses/{id}/active` | OWNER, STAFF | stop / restart a class (never deleted) |
| GET | `/api/courses/{id}/students` | OWNER, STAFF, own TEACHER | students in the class |
| GET | `/api/students?q=&page=` | OWNER, STAFF | search by name, code or phone, 20 per page |
| POST | `/api/students` | OWNER, STAFF | register: student + optional parent + optional student login |
| GET, PUT | `/api/students/{id}` | OWNER, STAFF | student with parent, login and classes; edit details |
| PUT | `/api/students/{id}/parent` | OWNER, STAFF | link an existing or new parent, or unlink |
| POST | `/api/students/{id}/login` | OWNER, STAFF | create the student's login |
| PUT | `/api/students/{id}/active` | OWNER, STAFF | mark active / inactive |
| POST | `/api/students/{id}/enrollments` | OWNER, STAFF | enrol in a class (rejoins if they had left) |
| PUT | `/api/enrollments/{id}/leave` | OWNER, STAFF | mark as left the class |
| GET | `/api/timetable` | TEACHER, STUDENT, PARENT | the user's own weekly classes |
| POST | `/api/invoices/generate` | OWNER, STAFF | create the missing invoices of a month (`{"month": "2026-12"}`) |
| GET | `/api/invoices?month=&courseId=&status=&q=&page=` | OWNER, STAFF | who has paid and who hasn't, 50 per page |
| GET | `/api/invoices/summary?month=` | OWNER, STAFF | expected, paid, waived and unpaid per class |
| PUT | `/api/invoices/{id}/waive` | OWNER, STAFF | waive an unpaid invoice with a reason (audited) |
| GET | `/api/students/{id}/invoices` | OWNER, STAFF | a student's fee history |
| POST | `/api/payments` | OWNER, STAFF | pay invoices of one student, returns the receipt |
| GET | `/api/payments/{id}` | OWNER, STAFF | a receipt, to print again |
| GET | `/api/fees/mine` | STUDENT, PARENT | own fees, or each child's |
| GET | `/api/sessions?date=&courseId=` | OWNER, STAFF, own TEACHER | one day's sessions, or all of one class |
| GET | `/api/sessions/{id}` | OWNER, STAFF, own TEACHER | one session |
| GET | `/api/sessions/upcoming` | TEACHER, STUDENT, PARENT | own next 2 weeks, with cancelled and moved sessions |
| POST | `/api/sessions/generate` | OWNER, STAFF | create the missing sessions of the next 4 weeks |
| PUT | `/api/sessions/{id}/cancel`, `/move` | OWNER, STAFF | cancel or move, with a reason (audited) |
| POST | `/api/sessions/{id}/scan` | OWNER, STAFF, own TEACHER | door screen: `{"code": "RC-00001"}` |
| GET | `/api/sessions/{id}/attendance` | OWNER, STAFF, own TEACHER | the session's attendance list |
| PUT | `/api/sessions/{id}/attendance/{studentId}` | OWNER, STAFF, own TEACHER | mark by hand (audited once closed) |
| PUT | `/api/sessions/{id}/close` | OWNER, STAFF, own TEACHER | close: everyone not marked becomes absent |
| GET | `/api/students/{id}/attendance` | OWNER, STAFF | a student's attendance per class |
| GET | `/api/attendance/mine` | STUDENT, PARENT | own attendance, or each child's |
| GET | `/api/notifications?page=` | logged in | own notifications, newest first, 20 per page |
| GET | `/api/notifications/unread-count` | logged in | the number on the bell |
| PUT | `/api/notifications/{id}/read`, `/read-all` | logged in | mark own notifications as read |
| GET, POST | `/api/courses/{id}/papers` | read: OWNER, STAFF, own TEACHER; add: OWNER, own TEACHER | a class's papers with statistics |
| GET | `/api/papers/{id}` | OWNER, STAFF, own TEACHER | one paper |
| PUT, DELETE | `/api/papers/{id}` | OWNER, own TEACHER | edit; delete only before release and without marks (else 409) |
| GET, PUT | `/api/papers/{id}/marks` | read: + STAFF; save: OWNER, own TEACHER | the marks grid; save sends every row (`score: null` = absent) |
| PUT | `/api/papers/{id}/release` | OWNER, own TEACHER | release results (notifies, can't be undone) |
| GET | `/api/courses/{id}/students/{studentId}/results` | OWNER, STAFF, own TEACHER | one student's papers in a class (progress chart) |
| GET | `/api/students/{id}/results` | OWNER, STAFF | a student's results in every class |
| GET | `/api/results/mine` | STUDENT, PARENT | released results, own or each child's |
| GET | `/api/courses/{id}/materials` | anyone who may see the class | a class's materials |
| POST | `/api/courses/{id}/materials` | OWNER, own TEACHER | upload (multipart: `title`, `file`) |
| GET | `/api/materials/{id}/file` | as the list | download (attachment) |
| DELETE | `/api/materials/{id}` | OWNER, own TEACHER | delete row and file |
| GET | `/api/materials/mine` | STUDENT, PARENT | materials of own or children's classes |
| PUT | `/api/institute/settings` | OWNER | `{"showRank": true}` (audited) |
| GET | `/api/reports/dashboard` | OWNER | income, unpaid fees, attendance and results for the home page |
| GET | `/api/audit-log?page=` | OWNER | who changed what and why, 50 per page |
| GET | `/api/ai/status` | logged in | `{available, sample}`: is AI set up? |
| GET | `/api/risk` | OWNER, STAFF, TEACHER | at-risk students with points and reasons (teachers: own classes, no fees) |
| POST | `/api/risk/{studentId}/explanation` | OWNER, STAFF, TEACHER | AI explanation for a listed student (staff only) |
| POST | `/api/courses/{id}/students/{studentId}/summaries` | OWNER, own TEACHER | draft a progress summary (`{"month": "2026-12"}`) |
| POST | `/api/papers/{id}/marks/{studentId}/feedback-draft` | OWNER, own TEACHER | suggest feedback for a saved mark |
| POST | `/api/courses/{id}/paper-drafts` | OWNER, own TEACHER | draft a paper (`topic`, `questions`, `maxMarks`, `notes`) |
| GET | `/api/courses/{id}/ai-drafts?type=&month=` | OWNER, own TEACHER | a class's drafts of one type |
| GET, PUT | `/api/ai-drafts/{id}` | OWNER, own TEACHER | one draft; save edits |
| PUT | `/api/ai-drafts/{id}/approve`, `/reject` | OWNER, own TEACHER | final; approving a summary notifies the student and parent |

Errors are always JSON: `{"status": 400, "message": "...", "fieldErrors": {...}}`.
POST/PUT/DELETE need the CSRF header `X-XSRF-TOKEN` (value of the `XSRF-TOKEN` cookie).

## Tests

```bash
./mvnw verify
```

Integration tests start a real MySQL with Testcontainers (skipped if Docker is not running).

## Project structure

```
src/main/java/me/asell/classlink/
  ClassLinkApplication.java
  config/     SecurityConfig (CSRF, URL rules, JWT filter), AdminTokenFilter, JpaConfig, ClockConfig, SchedulingConfig
  common/     TenantScopedEntity, ApiError, GlobalExceptionHandler, exceptions
  tenant/     TenantFilter, TenantContext, TenantIdResolver, HostParser, Institute, sign-up (+ SignUpRateLimit),
              InstituteEraser, PlatformAdminService (list/delete junk institutes, for admin.sh)
  auth/       JwtService, JwtAuthFilter, AuthCookies, AuthService, AuthController
  user/       AppUser, Role, UserService, UserController (staff accounts, reset password)
  audit/      AuditLog, AuditService (who changed what, insert-only)
  course/     Hall, Course (a "Class" in the UI), CourseSchedule (weekly timetable), CourseSession (real dates)
  student/    Student, StudentCodeService, Enrollment, TimetableService, StudentController
  fee/        FeeInvoice, Payment, InvoiceService, PaymentService, FeeScheduler (nightly job)
  attendance/ Attendance, AttendanceService (scan, mark, close), SessionScheduler (nightly job)
  notification/ Notification, NotificationService (all notice texts), EmailSender, LogEmailSender
  exam/       Paper, Mark, PaperService (grid, release), ResultService, PaperStatistics (average, rank)
  material/   Material, MaterialService, FileStorage (the only class that touches the upload folder)
  report/     ReportService (owner dashboard, calculated on request), ReportController
  ai/         AiWriter (ClaudeAiWriter is the only class that calls Claude), Prompts, RiskRules, AiDraftService
  demo/       DemoPlans (what the demo institutes contain), DemoBuilder, DemoDataService, DemoScheduler (03:00)
  health/     HealthController
src/main/resources/
  application.yml
  db/migration/                 Flyway migrations (V1__auth_tenancy.sql, V2__classes_students.sql, ...)
src/test/java/.../support/IntegrationTest.java   shared Testcontainers MySQL + helpers
infra/
  docker-compose.yml            local dev: MySQL (+ optionally the backend image)
  docker-compose.prod.yml       production: nginx, frontend, backend, MySQL (memory limits for 2 GB)
  nginx/                        the edge nginx image: HTTPS, wildcard subdomains, /api -> backend
  server/                       deploy.sh, backup.sh, restore.sh, admin.sh, install.sh, prepare.sh,
                                systemd timers, production.env.example (all installed into /opt/classlink)
Dockerfile                      2-stage build (JDK 17 -> JRE 17)
.github/workflows/ci-cd.yml     test, and (DEPLOY_ENABLED) images to GHCR -> :prod -> wait until live
```

More packages arrive milestone by milestone; see [`docs/architecture.md`](docs/architecture.md).

## Configuration

All settings come from environment variables, listed in `.env.example`. Locally they are read
from `.env` (git-ignored). On the server they are in `/opt/classlink/.env` (from
`infra/server/production.env.example`, root only).

Uploaded materials go to `APP_UPLOAD_DIR` (default `./uploads`). In Docker Compose it is
`/data/uploads`, the named volume `uploads`, so files survive a new image. The nightly backup includes it.

AI: `ANTHROPIC_API_KEY` turns it on; `APP_AI_MODEL` picks the model (default `claude-sonnet-5-5`;
`claude-opus-5-5` for higher quality at twice the price); `APP_AI_DAILY_LIMIT` (default 100) caps the
AI drafts per institute per day, and `APP_AI_DEMO_DAILY_LIMIT` (default 20) the demo institutes'.
The live site also sets `APP_DEMO_DATA=true` for the demo institutes.

Platform: `APP_SIGNUP_LIMIT_PER_DAY` (default 10) new institutes per IP address in 24 hours;
`APP_ADMIN_TOKEN` turns on the admin API that `admin.sh` uses (empty = off).

## Deployment

Live at https://classlink.asell.me on one AWS EC2 t3.small (Sydney, Ubuntu 24.04, 2 GB RAM,
Elastic IP 15.134.52.36). Design and reasons: [`docs/architecture.md`](docs/architecture.md) section 9.

**How a release goes live.** GitHub Actions never logs in to the server (SSH is open only to the
owner's IP).
1. Pushing to `main` runs the tests and, only when the repository variable `DEPLOY_ENABLED` is
   `true`, publishes images to GHCR: `classlink-backend` and `classlink-nginx` from this repo,
   `classlink-frontend` from the frontend repo. Each image is tagged with its commit and `:prod`.
2. On the server, `deploy.sh` runs every minute. It pulls `:prod`, starts what changed (a database
   backup first if the backend changes) and checks the site through HTTPS. If the site isn't healthy
   within 5 minutes, it goes back to the previous versions by itself.
3. The workflow's `live` job waits until the site reports the new commit, and fails with a clear
   message if it doesn't.

On the server:

| Command | What it does |
|---|---|
| `journalctl -u classlink-deploy -f` | watch deploys (and rollbacks) |
| `sudo /opt/classlink/deploy.sh --check` | is everything in place? |
| `sudo /opt/classlink/deploy.sh --apply-settings` | after editing `.env`: restart what uses it |
| `sudo /opt/classlink/backup.sh` | back up now (also every night at 02:30) |
| `sudo /opt/classlink/restore.sh <db-…sql.gz> [<uploads-…tar.gz>]` | put a backup back |
| `sudo /opt/classlink/admin.sh list` / `delete <slug>` | list institutes / delete a junk one |
| `cd ~/classlink-backend && git pull && sudo infra/server/install.sh` | update the server's scripts and compose file after `infra/` changed |

Copy the backups to your laptop now and then (run on the laptop; the folder is root-only, so tar runs
with sudo on the server):

```bash
ssh ubuntu@15.134.52.36 'sudo tar czf - -C /opt/classlink backups' > classlink-backups-$(date +%F).tar.gz
```

### Server setup, in order (by hand, once)

Never paste a secret into a chat, an issue or a commit: you type them only into files on the server.

**A. Prepare the server** (SSH in as `ubuntu`):

```bash
sudo apt-get update && sudo apt-get -y upgrade && sudo apt-get install -y ca-certificates curl git
# Docker, from Docker's official repository
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" | sudo tee /etc/apt/sources.list.d/docker.list
sudo apt-get update && sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo usermod -aG docker ubuntu        # log out and back in once after this
# The code (public repo, read-only clone; add -b feat/deploy to try the branch before it is merged)
git clone https://github.com/Ratchet3064/classlink-backend.git ~/classlink-backend
sudo ~/classlink-backend/infra/server/prepare.sh   # 2 GB swap, swappiness 10
sudo ~/classlink-backend/infra/server/install.sh   # /opt/classlink, scripts, timers
```

**B. Cloudflare token and wildcard certificate.**

1. Cloudflare dashboard → My Profile → API Tokens → Create Token → template "Edit zone DNS".
   - Permissions: Zone · DNS · Edit.
   - Zone Resources: Include · Specific zone · `asell.me`.
   - Optional: Client IP Address Filtering → `15.134.52.36`.
   - Create it, and copy the token (it is shown once).
2. On the server:

```bash
sudo snap install --classic certbot && sudo ln -sf /snap/bin/certbot /usr/bin/certbot
sudo snap set certbot trust-plugin-with-root=ok && sudo snap install certbot-dns-cloudflare
sudo snap connect certbot:plugin certbot-dns-cloudflare
sudo install -d -m 700 /root/.secrets
sudo nano /root/.secrets/cloudflare.ini      # one line: dns_cloudflare_api_token = <paste token>
sudo chmod 600 /root/.secrets/cloudflare.ini
sudo certbot certonly --dns-cloudflare --dns-cloudflare-credentials /root/.secrets/cloudflare.ini \
  --dns-cloudflare-propagation-seconds 30 --cert-name classlink \
  -d classlink.asell.me -d '*.classlink.asell.me'
sudo certbot renew --dry-run                 # auto-renewal works (snap timer)
```

`install.sh` already placed a renewal hook that reloads nginx after each renewal.

**C. Production settings** (`/opt/classlink/.env`):

```bash
sudo cp /opt/classlink/production.env.example /opt/classlink/.env
openssl rand -base64 48   # JWT_SECRET
openssl rand -hex 24      # MYSQL_PASSWORD   (run again for MYSQL_ROOT_PASSWORD)
openssl rand -hex 32      # APP_ADMIN_TOKEN
sudo nano /opt/classlink/.env   # paste each value; paste the Anthropic API key into ANTHROPIC_API_KEY
sudo chmod 600 /opt/classlink/.env && sudo chown root:root /opt/classlink/.env
sudo /opt/classlink/deploy.sh --check   # must say "ready"
```

Use a new Anthropic key made only for this server, with a monthly spend limit in the Anthropic Console.

**D. GitHub (both repos), Settings → Secrets and variables → Actions.**
- **Secrets:** none needed. Delete `VPS_HOST`, `VPS_USER` and `VPS_SSH_KEY` if they exist.
- **Variables:** leave `DEPLOY_ENABLED` unset until step E.

**E. Go live.**
1. In both repos, set the variable `DEPLOY_ENABLED` = `true`.
2. In this repo: Actions → Backend CI/CD → Run workflow, branch `main` (or `feat/deploy` to try the branch
   before merging: "Run workflow" releases from any branch you pick; a push only releases from `main`).
3. When the `release` job is green, open your GitHub profile → Packages → `classlink-backend` and
   `classlink-nginx` → Package settings → Change visibility → **Public**. (The images contain no secrets.)
4. Do the same for the frontend repo (Frontend CI/CD → Run workflow, same branch) and the `classlink-frontend` package.
5. Within about a minute the server deploys (the first start takes about a minute more), and each
   workflow's `live` job turns green. Watch it with `journalctl -u classlink-deploy -f`.
6. Check:
   - https://classlink.asell.me and https://vertex.classlink.asell.me load
   - `sudo /opt/classlink/backup.sh` runs once
   - `sudo /opt/classlink/admin.sh list` shows the institutes

Running costs: only the t3.small, its 30 GB gp3 disk and the Elastic IP. No RDS, load balancer, S3 or
CloudWatch. GHCR and GitHub Actions are free for public repos.

Why Let's Encrypt and not Cloudflare SSL: Cloudflare's free certificate covers only one level of
subdomain (`*.asell.me`), and institutes live two levels down (`royal.classlink.asell.me`).
