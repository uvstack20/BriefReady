# BriefReady

**From vague project requests to clear, actionable briefs.**

BriefReady is an AI-assisted project brief builder for clients, freelancers and small teams. You describe a project in plain language, BriefReady separates **Confirmed** statements from **Unclear** wording and **Missing** decisions, cites exact quotes from the original request, asks the questions clients forget to answer, and produces an editable brief, checklist and client question list that you can save, share or export.

![BriefReady landing page](docs/screenshot-home.png)

The product follows three principles from the pitch deck:

1. **Capture** — describe the project in plain language and answer guided prompts.
2. **Clarify** — the analyzer finds missing or ambiguous details and suggests questions.
3. **Create & share** — review, edit, approve, save and export a brief everyone agrees on.

> **Human-approved output.** BriefReady suggests; the user decides. Unknown facts are never silently invented — they stay `To be confirmed`.

---

## What you get

- **Landing site** explaining the product, workflow and value.
- **Guided brief form** with optional structured details (project type, deadline, budget, pages, features, content owner, audience).
- **Live analysis workspace** with quote-linked highlights, readiness score, requirement review and vague-term flags.
- **Clarification assistant** that asks prioritised P1 → P3 questions and stores client answers.
- **Editable brief** with structured fields, Markdown body and immutable version history.
- **Deliverables checklist** built only from confirmed facts, with manual additions and completion tracking.
- **Project dashboard** with search, open, duplicate, delete, status and rename.
- **Export & sharing** — copy brief + questions, a shareable summary, or a print-ready PDF view.
- **Real accounts** — email OTP sign-in, bearer tokens and per-user project ownership.

---

## Tech stack

| Layer | Technology |
|---|---|
| Frontend | HTML5, CSS3, Vanilla JavaScript (ES modules) — one source of truth in `frontend/` |
| Backend | Java 17, Spring Boot 4.2.0 (WebMVC, Data JPA, Validation, Security, Actuator) |
| Build | Apache Maven 3.10.2 via Maven Wrapper (`mvnw` / `mvnw.cmd`) |
| Database | MySQL 8+ in production; H2 in MySQL mode for tests and the zero-setup `demo` profile |
| Migrations | Flyway (`V1__init_schema.sql` through `V3__email_otp_auth.sql`) |
| Auth | Spring Security stateless filter chain, email OTPs, SHA-256-hashed opaque bearer tokens |

The deck describes a React/Node/MongoDB architecture. This implementation keeps the same product workflow on a **Spring Boot + MySQL + vanilla JS** stack because it was already built, tested and deployable. Every screen in the deck maps to a working page here.

---

## Architecture

```mermaid
flowchart LR
    Browser["Browser\nHTML / CSS / Vanilla JS"] -->|HTTP / JSON + Bearer token| API["Spring Boot REST API\nControllers + Security"]
    API --> Auth["AuthService\nrequest OTP / verify OTP / tokens"]
    API --> Service["Service Layer\nProject, Brief, Checklist,\nQuestion, Export"]
    Service --> Engine["Analysis Engine\nRequestAnalyzer, Extractors,\nVagueTermDetector, QuoteLocator,\nBriefComposer, QuestionGenerator"]
    Service --> Repo["Spring Data JPA"]
    Auth --> Repo
    Repo --> DB[("MySQL 8+\nusers · email_otp_challenges · auth_tokens · projects · briefs")]
```

The browser never connects directly to the database. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the sequence and ER diagrams.

---

## Quick start (zero setup, H2 demo database)

Requirements: **JDK 17+**. No MySQL server needed for this path.

```powershell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=demo"
```

Then open **http://localhost:8080**.

The `demo` profile stores data in `backend/data/briefready.mv.db`, so projects survive restarts. Delete that folder to reset the demo database.
Email OTP sign-in requires valid SMTP settings (`MAIL_HOST`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`); without them, code delivery returns a configuration error rather than issuing a development code.

macOS / Linux:

```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
```

---

## Run with MySQL (production-style)

### 1. Create the database

```sql
CREATE DATABASE IF NOT EXISTS briefready_db
  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'briefready_app'@'localhost'
  IDENTIFIED BY 'CHANGE_ME_STRONG_PASSWORD';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES, DROP
  ON briefready_db.* TO 'briefready_app'@'localhost';
FLUSH PRIVILEGES;
```

Or run `mysql -u root -p < docs/db-setup.sql`.

Docker alternative:

```bash
DB_PASSWORD=your_strong_password MYSQL_ROOT_PASSWORD=root_pass docker compose up -d
```

### 2. Set environment variables

Copy `.env.example` to `.env` and export the database and SMTP settings, or set them in your shell. Configure SMTP credentials from your email provider to enable OTP delivery.

```powershell
$env:DB_URL="jdbc:mysql://localhost:3306/briefready_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=UTF-8"
$env:DB_USERNAME="briefready_app"
$env:DB_PASSWORD="your_strong_password"
$env:CORS_ALLOWED_ORIGINS="http://localhost:8080,http://localhost:5500"
$env:PORT="8080"
$env:AUTH_TOKEN_TTL_DAYS="30"
$env:MAIL_HOST="smtp.example.com"
$env:MAIL_PORT="587"
$env:MAIL_USERNAME="your-smtp-username"
$env:MAIL_PASSWORD="your-smtp-password"
$env:MAIL_FROM="accounts@example.com"
```

### 3. Start the backend

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Flyway applies all pending migrations automatically; Hibernate validates the schema (`ddl-auto=validate`). Check health:

```bash
curl http://localhost:8080/actuator/health
```

---

## Frontend

There is **one** frontend directory: `frontend/`. The Maven build copies it into the Spring Boot jar under `/static`, so the backend serves the complete site at `http://localhost:8080`. There is no duplicated copy under `src/main/resources/static`.

For frontend-only development, serve `frontend/` on port 5500:

```bash
cd frontend
python3 -m http.server 5500
# or use VS Code Live Server
```

Open **http://localhost:5500**. `frontend/js/config.js` automatically targets `http://localhost:8080/api` on localhost and `/api` on a deployed host.

To point at a different API, set `window.BRIEFREADY_API_BASE` before the module scripts load (see `js/env-config.js`).

---

## API reference

Public:

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/auth/otp/request` | Send a verification code to the supplied email |
| `POST` | `/api/auth/otp/verify` | Verify a code; creates an account when `displayName` is supplied for a new email, and returns `{ token, expiresAt, user }` |
| `POST` | `/api/analyze` | Analyse a request without saving (preview) |
| `GET` | `/actuator/health` | Health check |

Authenticated (`Authorization: Bearer <token>`):

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/auth/me` | Current user |
| `POST` | `/api/auth/logout` | Revoke the current token |
| `POST` | `/api/projects` | Create project, analyse, save brief v1 |
| `GET` | `/api/projects?page=0&size=20` | List **your** projects |
| `GET` | `/api/projects/{id}` | Full review (`?all=true` for every question) |
| `PUT` | `/api/projects/{id}` | Rename project / change status |
| `DELETE` | `/api/projects/{id}` | Delete project and children |
| `POST` | `/api/projects/{id}/reanalyze` | Re-run analysis, create a new brief version |
| `PUT` | `/api/projects/{id}/brief` | Save an edited brief as a new version |
| `GET` | `/api/projects/{id}/briefs` | Brief version history |
| `PATCH` | `/api/projects/{id}/deliverables/{deliverableId}` | Edit / toggle a deliverable |
| `POST` | `/api/projects/{id}/deliverables` | Add a manual deliverable |
| `PATCH` | `/api/projects/{id}/questions/{questionId}` | Save a client answer |
| `GET` | `/api/projects/{id}/export?format=markdown\|text` | Copy-ready brief + questions |

Every project is scoped to the signed-in user. Another user's project returns **404**, not 403, so IDs cannot be probed.

### Quick CLI test

```bash
# Request a code; read it from the configured mailbox
curl -s -X POST http://localhost:8080/api/auth/otp/request \
  -H "Content-Type: application/json" \
  -d '{"email":"ada@example.com"}'

# Verify the emailed code and capture the bearer token
read -r -p "Email OTP: " OTP
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/otp/verify \
  -H "Content-Type: application/json" \
  -d "{\"displayName\":\"Ada Lovelace\",\"email\":\"ada@example.com\",\"code\":\"$OTP\"}" \
  | python -c "import sys,json;print(json.load(sys.stdin)['token'])")

# Create a project
curl -s -X POST http://localhost:8080/api/projects \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"projectName":"Bakery site","originalRequest":"Build a modern 5-page bakery website with a contact form, launch by 15 March 2027."}'

# List your projects
curl -s http://localhost:8080/api/projects -H "Authorization: Bearer $TOKEN"
```

---

## Database schema

```mermaid
erDiagram
    USERS ||--o{ AUTH_TOKENS : owns
    USERS ||--o{ PROJECTS : owns
    PROJECTS ||--o{ REQUIREMENT_ITEMS : has
    PROJECTS ||--o{ VAGUE_TERM_FLAGS : flags
    PROJECTS ||--o{ BRIEFS : versions
    PROJECTS ||--o{ DELIVERABLES : tracks
    PROJECTS ||--o{ CLIENT_QUESTIONS : asks

    USERS {
        bigint id PK
        varchar(320) email UK
        varchar(120) display_name
        varchar(100) password_hash "legacy, nullable"
        datetime(6) created_at
    }
    AUTH_TOKENS {
        bigint id PK
        bigint user_id FK
        char(64) token_hash UK
        datetime(6) created_at
        datetime(6) expires_at
    }
    PROJECTS {
        bigint id PK
        bigint user_id FK
        varchar(200) project_name
        mediumtext original_request
        varchar(20) status
        varchar(20) analyzer_version
        datetime(6) created_at
        datetime(6) updated_at
    }
```

- **`users`** — email is unique (case-insensitive at the application layer); `password_hash` is retained as a nullable legacy column and is not used for sign-in.
- **`email_otp_challenges`** — one challenge per normalized email; only BCrypt hashes are stored, codes expire after five minutes, are single-use, allow five failed attempts, and are limited to five sends per hour with a 60-second resend delay.
- **`auth_tokens`** — opaque 256-bit tokens are returned once and stored as SHA-256 hashes. Logging out deletes the row; expired tokens are rejected and cleaned up opportunistically.
- **`projects.user_id`** — nullable only to allow migration of pre-auth rows; every new project is owned by its creator.
- Other tables (`requirement_items`, `vague_term_flags`, `briefs`, `deliverables`, `client_questions`) are unchanged and cascade from `projects`.

---

## How the analysis works

1. **Confirmed / Unclear / Missing.** `RequestAnalyzer` runs specialised extractors across 13 requirement dimensions. Negations such as *"no login needed"* become `CONFIRMED` constraints, while conflicting statements (e.g. *"3 pages"* plus *"blog and gallery and shop and booking"*) are downgraded to `UNCLEAR`.
2. **Quote verification.** `QuoteLocator` checks `original.substring(startIndex, endIndex).equals(sourceQuote)` for every item. Anything that does not verify is downgraded rather than invented.
3. **Vague-term detection.** `VagueTermDetector` loads `analysis/vague-terms.json`, which covers subjective design words, deadline words, budget words and open-ended quantifiers, using whole-word matching (so `"fast"` never matches inside `"breakfast"`).
4. **To be confirmed.** `BriefComposer` and `DeliverableExtractor` populate output only from `CONFIRMED` items. Everything else stays strictly `To be confirmed`.
5. **Questions.** `QuestionGenerator` turns missing items, unclear items and vague terms into plain-English questions, ranks them P1 → P3, deduplicates and returns the top 7 by default.
6. **Guided details.** The workspace appends optional structured fields to the request as explicit lines (`Project type: …`, `Target deadline: …`), so they are analysed as stated facts rather than inferred.

The engine is deterministic and local: no API keys, no client data leaving the server. An LLM can later be plugged in behind `RequestAnalyzer` without weakening quote verification.

---

## Security notes

- Stateless Spring Security chain; CSRF disabled only because no cookie-based session is used.
- Bearer tokens are random 32-byte values, returned once; only SHA-256 hashes are stored.
- Tokens expire after `AUTH_TOKEN_TTL_DAYS` (default 30) and are revoked on logout.
- OTPs are generated using a cryptographically secure random source, BCrypt-hashed at rest, expire after five minutes, and are single-use.
- OTP requests are throttled per email; verification attempts are capped.
- Validation errors return a consistent `ApiError` JSON body; stack traces are never exposed.
- CORS is an explicit allowlist and permits the `Authorization` header.
- All user-supplied text is rendered with `createElement` / `textContent` — never `innerHTML`.

### Known security limitations

- The token is kept in `localStorage`, which is acceptable for a hackathon demo but vulnerable to XSS; production hardening should move to `HttpOnly` cookies with CSRF protection.
- No IP-based rate limiting or account recovery flow yet; OTP send limits are currently per email address.
- The PDF view uses the browser print dialog; nothing is uploaded.

---

## Tests

```powershell
cd backend
.\mvnw.cmd test
```

Current suite: includes integration tests for OTP account creation, sign-in, single-use codes, attempt limits and resend throttling, as well as:

- analysis correctness, negations, conflicts, quote offsets and false positives;
- full end-to-end project lifecycle;
- OTP registration, sign-in, logout, resend and verification limits;
- protected endpoints returning 401 without a token;
- per-user project isolation (list, read, delete);
- preview analysis remaining public.

Tests run against H2 in MySQL compatibility mode with Flyway and `ddl-auto=validate`. See [docs/TESTING.md](docs/TESTING.md).

---

## Deploy

- **Backend + bundled frontend:** `backend/Dockerfile` builds from the repository root so `frontend/` is available. `render.yaml` is configured for that context.
- **Database:** set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`; Flyway migrates on boot.
- **Auth:** set SMTP variables (`MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`) for OTP delivery. `AUTH_TOKEN_TTL_DAYS` and `AUTH_OTP_*` are optional.
- **CORS:** set `CORS_ALLOWED_ORIGINS` to your exact frontend origin(s).
- **Static-only frontend:** deploy `frontend/` to Vercel/Netlify and set `window.BRIEFREADY_API_BASE` to the API URL.

Required production variables: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS`, `MAIL_HOST`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`. Never commit `.env`.

---

## Project structure

```text
briefready/
├── backend/
│   ├── mvnw, mvnw.cmd, .mvn/                # Maven Wrapper
│   ├── pom.xml                              # dependencies + copies ../frontend into /static
│   ├── Dockerfile                           # repo-root build context
│   └── src/
│       ├── main/java/com/briefready/
│       │   ├── config/                      # CORS, password encoder (OTP hashing), Jackson
│       │   ├── controller/                  # Analysis, Auth, Project, Export endpoints
│       │   ├── dto/                         # request/response records
│       │   ├── entity/                      # User, AuthToken, Project, Brief, ...
│       │   ├── repository/                  # Spring Data JPA repositories
│       │   ├── security/                    # SecurityConfig, bearer filter, CurrentUser
│       │   ├── service/                     # Auth, Project, Brief, Checklist, Question, Export
│       │   ├── analysis/                    # RequestAnalyzer + extractors
│       │   ├── mapper/                      # entity ↔ DTO mapping
│       │   └── exception/                   # GlobalExceptionHandler + ApiError
│       ├── main/resources/
│       │   ├── application.properties       # MySQL, CORS, auth TTL
│       │   ├── application-demo.properties  # zero-setup H2 demo
│       │   ├── analysis/vague-terms.json
│       │   └── db/migration/                # V1 schema, V2 accounts, V3 OTP auth
│       └── test/                            # analysis, MVC, auth and integration tests
├── frontend/                                # single source of truth for the UI
│   ├── index.html, features.html, how-it-works.html, workspace.html, about.html
│   ├── css/styles.css
│   └── js/
│       ├── config.js                        # API base URL
│       ├── api.js                           # fetch wrappers, token storage, error parsing
│       ├── common.js                        # nav, toasts, real auth modal/session
│       └── app.js                           # workspace state and rendering
├── docs/                                    # architecture, testing, audit, setup SQL
├── docker-compose.yml                       # optional MySQL container
├── render.yaml                              # Render blueprint
├── .env.example
└── README.md
```

---

## Troubleshooting

| Symptom | Fix |
|---|---|
| `Communications link failure` | Start MySQL, check port 3306 and `DB_URL`. Or use the `demo` profile. |
| `Access denied for user 'briefready_app'` | Re-check `DB_PASSWORD` and grants. |
| `Unknown database 'briefready_db'` | Run the `CREATE DATABASE` statement above. |
| Flyway checksum mismatch | Never edit an applied migration; add a new `V3__...sql`. |
| Port 8080 in use | Set `PORT=8081`, or stop the process. |
| `401 Unauthorized` from the API | Verify a current email OTP; check the `Authorization: Bearer` header. |
| OTP email is not delivered | Configure SMTP settings and verify the backend can reach `MAIL_HOST`; delivery failures return `503`. |
| CORS error | Add the exact origin to `CORS_ALLOWED_ORIGINS` (scheme + host + port). |
| Frontend says it can't reach the API | Start the backend, or set `window.BRIEFREADY_API_BASE`. |

---

## Roadmap

- Account recovery and IP-based rate limiting for OTP requests.
- `HttpOnly` cookie sessions and CSRF tokens for production.
- Read-only client share links that collect answers without an account.
- `.docx` export alongside Markdown, text and print-to-PDF.
- Optional LLM enhancer behind the existing quote-verification guardrails.
- Team workspaces, templates by industry and multilingual analysis.

---

## Disclosures

- Built with Spring Boot 4.2.0, Spring Security, Spring Data JPA, Flyway, MySQL Connector/J, H2, JUnit 5, AssertJ and Jackson 3.
- Project structure bootstrapped with [Spring Initializr](https://start.spring.io/).
- Parts of the codebase were generated or refactored with AI assistance and reviewed by the team.
