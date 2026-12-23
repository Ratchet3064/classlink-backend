# ClassLink: Product Specification

Source: `docs/ClassLink.pdf` (the original brief; kept locally, not in git). This document turns the brief into
concrete requirements, and maps each one to the milestone (git branch) that delivers it.

## 1. The problem

Almost every O/L and A/L student in Sri Lanka goes to tuition classes. A popular institute
can have thousands of students, dozens of teachers and classes running seven days a week,
yet many still run on registers, receipt books and Excel sheets:

- Monthly fees are collected by hand and nobody knows exactly who hasn't paid.
- Attendance is marked on paper.
- Parents don't know whether their child attended or how they did in the last paper.
- Teachers spend hours marking and typing results.
- Class cancellations go round a WhatsApp group and half the students never see them.

## 2. The product

**ClassLink** is a multi-tenant web system that tuition institutes sign up for and use to run
classes, fees, attendance and results in one place.

- Each institute gets its own address: `<slug>.classlink.asell.me` (e.g. `royal.classlink.asell.me`).
- `classlink.asell.me` is the platform site: landing page and institute sign-up.
- Many institutes share one system, and **each institute's data is kept fully separate**.

> Naming: a tuition "class" is called **Class** everywhere a user can see it. In code and in
> the database it is called **course** (`Course`, `course` table), because `class` is a Java
> keyword.

## 3. Users and roles

| Role | Who | Can do |
|---|---|---|
| OWNER | Institute owner | Sets up the institute and settings; everything STAFF can do; sees reports on income and performance; manages staff and teacher accounts |
| STAFF | Office staff | Registers students and parents, enrols students in classes, collects fees and prints receipts, waives fees (audited), marks attendance at the door, cancels or moves class sessions |
| TEACHER | Teacher | Sees own classes; marks attendance; uploads materials; creates papers and enters marks (edits audited); sees each student's progress; reviews and approves AI drafts |
| STUDENT | Student | Sees own timetable, class materials, marks, rank (if the institute allows it), payment status, notifications |
| PARENT | Parent / guardian | Sees each linked child's attendance, results, fee payments, approved progress summaries, notifications |

A user has exactly one role inside one institute. The same email address may exist in
different institutes as separate accounts.

## 4. Functional requirements

### 4.1 Institutes and accounts (`feat/auth-tenancy`)
- F1. A new institute signs up on `classlink.asell.me` with a name, a slug (its subdomain) and the
  owner's details. The slug must be unique, lowercase letters/digits/hyphens, and not reserved
  (`www`, `api`, `admin`, `app`, ...).
- F2. Users log in on their institute's subdomain with email and password. Students log in
  with their student code instead of an email.
- F3. A login for institute A can never be used on institute B's subdomain (HTTP 403).
- F4. Logout, "who am I", change password.

### 4.2 Classes, students and enrolment (`feat/classes-students`)
- F5. OWNER/STAFF manage halls (name, capacity).
- F6. OWNER/STAFF manage classes: name, subject, grade, teacher, hall, monthly fee, weekly
  timetable (one or more day + start/end time slots).
- F7. OWNER manages staff and teacher accounts.
- F8. STAFF register a student (name, grade, exam year, school, phone) and optionally a parent
  account. A parent account can be linked to several children (siblings).
- F9. Each student gets a unique student code (e.g. `RC-00042`; the prefix is chosen by the owner
  at sign-up) and a printable card with a QR code of that code.
- F10. STAFF enrol a student in one or more classes, and can mark an enrolment as left.

### 4.3 Fees (`feat/fees`)
- F11. Each month, an invoice is created for every active enrolment (student x class x month)
  at the class's monthly fee.
  It is overdue when still unpaid after the 10th of its month or 7 days after the invoice date,
  whichever is later.
- F12. STAFF record a payment at the counter for one or more invoices; the system produces a
  receipt with a receipt number that can be printed.
- F13. Paid / unpaid lists per class and per month; a student's fee history.
- F14. OWNER/STAFF can waive an invoice with a reason. **This is written to the audit log.**

### 4.4 Attendance and class changes (`feat/attendance`)
- F15. Class sessions (actual dates) are generated from the weekly timetable.
- F16. A door screen marks attendance fast: scan the student card's QR code or type the student
  code. It confirms with the student's name and warns if they are not enrolled or have unpaid fees.
  A student who is not in the class is **not** marked; one with unpaid fees is marked, with a warning.
- F17. When a session is closed, enrolled students not marked present are marked absent.
  If staff forget, the session closes by itself the next night, but only if at least one student was
  marked. Attendance is Present or Absent (no "late"); the time of arrival is stored and shown.
- F18. STAFF/OWNER can cancel or move a session (new date, time or hall).

### 4.5 Notifications (`feat/notifications`)
- F19. Parents are notified when their child misses a class.
- F20. Parents and students are notified when fees are overdue.
- F21. When a session is cancelled or moved, **every enrolled student and their parent** is notified.
- F22. Notifications appear in the app (bell icon and list). Email delivery sits behind an
  interface and can be switched on; SMS is future work.

Decisions for `feat/notifications`:
- Overdue fees are reported **once per invoice**, the night after the due date, in one notice per
  child listing the overdue classes. There are no repeated reminders; My fees keeps showing them.
- When staff correct attendance after closing, the parent gets a follow-up ("was present after all",
  or an absence notice), so no wrong message is left standing.
- Email is an interface whose only implementation writes to the server log; the app's own list is
  the real channel for now. Only students and parents get notices.

### 4.6 Papers, marks and materials (`feat/papers-marks`)
- F23. Teachers create papers for a class (title, date, max marks).
- F24. Teachers enter marks in a grid, with optional per-student feedback. **Editing a saved mark
  is written to the audit log** (old value, new value, who, when).
- F25. Teachers see each student's results over time (chart) and the class average.
- F26. Students see their own results; they also see their rank in the class only if the
  institute setting `show_rank` is on.
- F27. Teachers upload class materials (PDFs, images); enrolled students can download them.

Decisions for `feat/papers-marks`:
- **Release step:** students and parents see a paper's marks only after the teacher presses
  "Release results", which notifies them and can't be undone. Marks can be changed freely before
  release; **after release every change or removal is audited** (this is how F24 is met).
- **Blank = absent:** no mark means "did not sit". It is shown as "Absent", is not 0, and is left out
  of the average, highest, lowest and rank. Ties share a rank (1, 2, 2, 4).
- **Who changes things:** the class's teacher and the owner create papers, enter marks and upload
  materials. Office staff can look but not change.
- **Files on disk:** materials (PDF, JPEG, PNG, at most 20 MB) are stored in a folder on the server
  (a Docker volume on the VPS), never in the database, and downloaded only through the API, which
  checks who may see them.

### 4.7 Reports (`feat/reports`)
- F28. OWNER dashboard: income per class (per month), unpaid fees, attendance trends, results by class.

Decisions for `feat/reports`:
- **Income is cash received,** counted in the month it was paid (matches the till and the receipts).
- **Fixed range:** the last 6 months including this one; attendance per week for the last 12 weeks.
  No date pickers or exports.
- **Owner only.** Office staff keep the Fees page; teachers see nothing of it.
- **On the owner's home page:** four headline figures and the charts, with the quick links below.

### 4.8 Audit log (built in `feat/classes-students`, used from then on; the OWNER's view comes in `feat/fees`)
- F29. Sensitive changes are recorded in `audit_log`: who, when, what entity, old and new value,
  reason. At minimum: fee waived, mark edited, session cancelled/moved, attendance changed after
  closing, user role/active changed.
- F30. OWNER can view the audit log. It is insert-only.

## 5. AI features (`feat/ai`)

The brief asks us to add AI **only where it solves a real problem**. ClassLink uses the Claude
API in three places. All of them follow these guardrails:

- **AI never changes data.** It only produces text, stored as an `ai_draft`.
- **Nothing AI-generated reaches a student or parent without a teacher approving it.**
  A teacher can edit, approve or reject every draft.
- The exact data the AI was given is stored with the draft (`input_snapshot`), so every output
  can be explained and checked.
- The AI only gets the data it needs (e.g. first name, marks, attendance counts), never phone
  numbers, emails or other students' data.

| # | Feature | Problem it solves | How it works |
|---|---|---|---|
| A1 | **At-risk students** | Office staff miss students who slowly fall behind | A **rule-based** score (attendance in the last 4 weeks, months unpaid, marks trend) flags students. The score is plain code, testable and fair. AI only writes a short plain-language explanation of *why* the rules flagged the student, for staff and teachers. |
| A2 | **Parent progress summary** | Parents don't have time to read a table of marks | For a chosen month, AI drafts a short summary of a child's attendance and results. The teacher reviews and approves it; then the student and parent see it. |
| A3 | **Paper and feedback drafts** | Writing papers and feedback takes most of a teacher's time | A teacher asks for a draft paper (topic, grade, number of questions) or draft feedback for a student's mark. The teacher edits and approves before it is used. |

What could go wrong, and our answer:
- Wrong facts in a summary: the summary is generated only from the stored snapshot, and the teacher checks it.
- Unfair or harsh feedback: teacher approval is required; the prompt asks for encouraging, specific feedback.
- Bias in risk flags: the flag itself comes from transparent rules, not from AI.
- The AI is down or not set up: nothing is saved, the user gets a clear message, and everything
  else (including the rule-based at-risk list) keeps working.

Decisions for `feat/ai`:
- **A2 is started by the teacher** ("Draft summaries" on the class page, one request per student),
  not by a monthly job, so the AI only runs when someone will read the result.
- **A3 is both:** feedback suggestions in the marks grid and paper drafts (questions + marking guide,
  printable). A paper draft never creates a paper; the teacher creates it as before.
- **Approving a summary notifies** the student and parent (`PROGRESS_SUMMARY` -> My results).
- **A1 explanations are for staff only** (never shown to students or parents), so they need no
  approval; each person sees only the explanations they asked for.
- **No API key yet:** tests use a fake writer and never call Claude. Without `ANTHROPIC_API_KEY` the
  AI buttons say "AI is not set up". `APP_AI_FAKE=true` gives fixed sample texts for local demos.
- **Model: Claude Sonnet 5.5 by default** (`APP_AI_MODEL`), half the price of Opus, with every text
  still reviewed by a teacher; `APP_AI_MODEL=claude-opus-5-5` switches to Opus if quality needs it
  (reasons and prices: `architecture.md` section 11).
- **How well it works:** to be filled in after trying it with a real key.

## 6. Non-functional requirements

- **Tenant isolation.** Shared database with `institute_id` on every tenant table, filtered
  automatically by Hibernate `@TenantId`. Covered by automated tests.
- **Security (data about children).** HTTPS only; passwords hashed with BCrypt; JWT in an
  httpOnly, Secure cookie; CSRF protection; role checks on every endpoint (`@PreAuthorize`);
  no secrets in git; least data sent to the AI; audit log for sensitive changes.
- **Hosting.** One small server (AWS EC2 t3.small, 2 GB RAM), everything in Docker Compose, kept
  cheap (no managed database or load balancer). DNS on Cloudflare (DNS only, not proxied):
  `classlink.asell.me` and `*.classlink.asell.me`. Let's Encrypt wildcard certificate via certbot +
  Cloudflare DNS plugin, auto-renewed. Nightly backups of the database and uploaded files.
- **Continuous deployment.** Pushing to `main` deploys automatically: GitHub Actions publishes images,
  the server picks them up within a minute, checks the site and rolls back by itself if it isn't
  healthy. GitHub never logs in to the server.
- **Abuse.** Public sign-ups are limited per IP address (10 a day by default); the platform owner can
  list and delete junk institutes on the server.
- **Usability.** Works on a phone (parents, students) and on a desk PC (office). Door screen works
  with a USB QR scanner (acts as a keyboard) or typing.
- **Local time zone** Asia/Colombo; currency LKR.

## 7. Deliverables (from the brief)

1. Live system with demo logins for each role and a sample institute full of realistic data (`feat/demo-data`).
2. Code on GitHub with READMEs that explain how the system works.
3. Design decisions in my own words (`docs/architecture.md` plus README).
4. AI write-up: where, why, how well it works (section 5 plus results from testing).
5. Demo video, 3 to 5 minutes.
6. Live presentation, including changing code on the spot.

Decisions for `feat/demo-data`:
- **Two fictional institutes:** Vertex Academy (`vertex`, the main demo) and the small Prism Tuition
  (`prism`), to show that institutes can't see each other's data.
- **Rebuilt every night** at 03:00 (with `APP_DEMO_DATA=true`), with dates relative to today, so
  visitors may change anything and the data never looks old.
- **One-click demo logins** on their login page, one per role. Demo passwords can't be changed and
  demo logins can't be deactivated, so no visitor can lock others out.
- **Real AI on the live site** with a daily limit per institute (`APP_AI_DAILY_LIMIT`, default 100;
  `APP_AI_DEMO_DAILY_LIMIT`, default 20, for the demo institutes), so public visitors can't run up the
  bill. At the limit, or without an API key, the AI buttons are off with a plain explanation.
- **26 weeks of history**, so every month of the 6-month charts has data.
- **A few pre-written AI examples** (three approved progress summaries and one paper draft), marked
  "Demo example", so the AI pages aren't empty before anyone clicks. They are templates, not AI output,
  and don't count towards the limit.

## 8. Out of scope (for the one-week build)

Online card payments, SMS gateway, native mobile apps, multiple roles per user, cross-institute
super-admin console, offline mode.

## 9. Milestones

| Day | Branch | Repos |
|---|---|---|
| 1 | `feat/setup` | both |
| 1–2 | `feat/auth-tenancy` | both |
| 2–3 | `feat/classes-students` | both |
| 3 | `feat/fees` | both |
| 4 | `feat/attendance` | both |
| 4 | `feat/notifications` | both |
| 5 | `feat/papers-marks` | both |
| 5 | `feat/reports` | both |
| 6 | `feat/ai` | both |
| 7 | `feat/demo-data` | both |
| 8 | `feat/ui-polish` | frontend (backend: docs only) |
| 9 | `feat/deploy` | both: live at `classlink.asell.me` |
