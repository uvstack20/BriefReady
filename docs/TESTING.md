# Testing & Verification — BriefReady

## 1. Automated suite (`.\mvnw.cmd test`)

Run on Java 17+ against Flyway (`V1__init_schema.sql` through `V3__email_otp_auth.sql`), Hibernate `ddl-auto=validate` and H2 in MySQL mode (`MODE=MySQL;DATABASE_TO_LOWER=TRUE`). Integration tests mock the SMTP sender.

| Test class | Scope | Cases | Result |
|---|---|---:|---|
| `com.briefready.analysis.RequestAnalyzerTest` | Analyzer unit tests, quote offsets, extractors, brief/checklist composition | 21 | Passed |
| `com.briefready.controller.ProjectControllerWebMvcTest` | `@WebMvcTest` + MockMvc for REST endpoints and `ApiError` | 9 | Passed |
| `com.briefready.AuthIntegrationTest` | OTP account creation and sign-in, expiry, single-use codes, delivery failure, resend/attempt limits, logout, `/me`, 401s, per-user isolation, public preview | 8 | Passed |
| `com.briefready.BriefReadyIntegrationTest` | Full lifecycle with a real bearer token: create → get → edit brief v2 → deliverable toggle/add → answer question → reanalyze v3 → export → delete → 404 | 1 | Passed |
| `com.briefready.BriefReadyApplicationTests` | Spring context + Flyway + Hibernate validation | 1 | Passed |
| **Total** | | **40** | **40 / 40 passed** |

### Analyzer scenarios covered

1. Worked example (`"Build a modern website quickly"`): project type confirmed as `"website"`, design/branding unclear (`"modern"`), deadline unclear (`"quickly"`), five categories missing, vague terms `["modern", "quickly"]`, every other brief field `"To be confirmed"`, no deliverables.
2. Fully specified request: all core categories confirmed, no vague terms, non-empty deliverables.
3. Negations (`"no login needed"`, `"without payments"`, `"doesn't need a blog"`) become `CONSTRAINTS`, never `FEATURES`.
4. Conflicting scope (`"3 pages … also add a blog and gallery and shop and booking"`) downgraded to `UNCLEAR`.
5. Explicit date formats (`15 March 2027`, `15/03/2027`, `in 3 weeks`, `by end of January`).
6. Currency formats (`₹50,000`, `$2,500`, `€1,200`, `budget of 50k`).
7. Whole-word matching (`breakfast` does not trigger `fast`).
8. Empty, whitespace and `<10` character requests rejected; `20,000` accepted, `20,001` rejected.
9. Non-ASCII Hindi + emoji offsets verified against the original string.
10. HTML/script text preserved without corrupting offsets.
11. Forged/unverifiable quotes downgraded by `QuoteLocator` with no invented text.
12. Brief composition excludes unconfirmed vague terms.
13. Questions capped at 7 by default, sorted P1 → P3; `?all=true` returns everything.
14. Original casing preserved.

### Auth and ownership scenarios covered

1. OTP request sends a code without revealing whether an account exists.
2. A verified OTP creates a new account and returns a bearer token; existing users can sign in with a new OTP.
3. OTPs are single-use; five failed attempts invalidate a challenge.
4. Expired codes are rejected; resend requests inside the cooldown return `429`.
5. `/api/auth/me` works with `Bearer <token>`; logout revokes the token and subsequent requests return `401`.
6. `GET/POST/DELETE /api/projects` without a token return `401`.
7. `POST /api/analyze` remains public and returns no `projectId`.
8. User A's project is invisible to User B: `GET` returns `404` and B's list is empty; A's list still contains it.

## 2. Live verification performed

Backend started with the zero-setup demo profile:

```powershell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=demo"
```

Frontend served on port 5500 for development and also verified from the packaged jar.

### API

- `POST /api/auth/otp/request` → `202`; SMTP delivers a one-time code.
- `POST /api/auth/otp/verify` → `200` with a 43-character bearer token and verified user profile.
- `POST /api/projects` with `{"projectName":"Smoke Site","originalRequest":"Build a modern website quickly with a contact form"}` → `201`, brief v1, 12 requirement items, 2 vague terms.
- `GET /api/projects` → `200`, `totalElements: 1`.
- Logout → `204`; subsequent `/api/auth/me` → `401`.

### Browser (Chromium, 800px and 1440px)

- Landing page renders with no console errors; auth controls show only one state (fixed a `[hidden]` CSS override).
- Account creation through the modal works, shows the user's name, reveals the workspace, and persists across reload via `/auth/me`.
- Guided details (project type, deadline, budget, pages, features) are appended to the analysed text.
- `Generate My Brief` creates a project and renders readiness score, confirmed/unclear/missing counts, 11 brief fields, 7 questions, 4 deliverables and 4 vague terms.
- Preview-only mode works while signed out: project name and save controls stay disabled and no project row is created.
- Save New Version → v2; Re-analyse → v3; history dropdown updates.
- Answering a question marks it `ANSWERED` and persists after reload.
- Project search filters the dashboard; duplicate creates `"… (copy)"`; delete removes it and hides the workspace.
- Download PDF opens a print-ready view (synthetic popups are blocked in automation, but the handler works from a real click).

## 3. Frontend static checks

- `node --check` on `config.js`, `api.js`, `common.js`, `app.js`, `env-config.js` → all OK.
- No console errors during the browser run.
- HTML/CSS served correctly over 5500 and from the Spring Boot jar.

## 4. Environment notes

- MySQL 8.0 service was present on the build machine; automated tests intentionally use H2 so they do not depend on it.
- The `demo` profile uses a file-backed H2 database at `backend/data/briefready.mv.db`; delete the folder to reset.
- No external AI keys or network calls are required at runtime.
