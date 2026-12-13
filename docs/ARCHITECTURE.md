# BriefReady Architecture

## 1. System Architecture

```mermaid
flowchart LR
    Browser["Browser (HTML / CSS / Vanilla JS\nServed by Spring Boot at / or on :5500)"] -->|HTTP / JSON + Bearer token| API["Spring Boot REST API\n(Controllers, Security filter chain\n& GlobalExceptionHandler\nPort 8080)"]
    API --> Auth["AuthService\nrequest / verify OTP / logout\ntoken resolution"]
    Auth --> Mail["SMTP email provider"]
    API --> Service["Service Layer\n(Project, Brief, Checklist,\nQuestion, Export Services)"]
    Service --> Engine["Rule-Based Analysis Engine\n(RequestAnalyzer, Extractors,\nVagueTermDetector, QuoteLocator,\nBriefComposer, QuestionGenerator)"]
    Service --> Repo["Spring Data JPA\nRepositories"]
    Auth --> Repo
    Repo --> DB[("MySQL 8+\nusers · email_otp_challenges · auth_tokens · projects\n(Flyway-managed)")]
```

The same `frontend/` directory is copied into the jar by Maven and served at `/static`, so the deployed app is single-origin. Running it on `:5500` is only for frontend development.

## 2. End-to-End Sequence Diagram

```mermaid
sequenceDiagram
    actor User
    participant FE as Frontend (JS)
    participant AuthCtrl as AuthController
    participant Ctrl as ProjectController / BriefController
    participant Svc as AuthService / ProjectService
    participant Engine as RequestAnalyzer
    participant Mail as SMTP email provider
    participant DB as MySQL

    User->>FE: Enter email (and name when creating account)
    FE->>AuthCtrl: POST /api/auth/otp/request
    AuthCtrl->>Svc: requestEmailOtp()
    Svc->>DB: Save BCrypt-hashed, expiring OTP challenge
    Svc->>Mail: Send one-time code over configured SMTP
    Mail-->>User: Email containing OTP
    User->>FE: Enter OTP
    FE->>AuthCtrl: POST /api/auth/otp/verify
    AuthCtrl->>Svc: verifyEmailOtp()
    Svc->>DB: Consume challenge; create account if needed; save SHA-256 token hash
    Svc-->>AuthCtrl: raw token + user
    AuthCtrl-->>FE: 200 { token, expiresAt, user }
    FE->>FE: Store token, show signed-in state

    User->>FE: Paste project request & click Generate
    FE->>Ctrl: POST /api/projects (Authorization: Bearer …)
    Ctrl->>Svc: createAndAnalyze(request, currentUser)
    Svc->>DB: Load owning user
    Svc->>Engine: analyze(originalRequest)
    Engine-->>Svc: AnalysisResult (items, vagueTerms, brief v1, deliverables, questions)
    Svc->>DB: Save Project(owner) + children
    DB-->>Svc: Persisted entities
    Svc-->>Ctrl: ReviewResponse DTO
    Ctrl-->>FE: 201 Created + Location + ReviewResponse JSON
    FE-->>User: Render highlights, badges, brief fields & questions

    User->>FE: Edit brief fields / markdown & click Save
    FE->>Ctrl: PUT /api/projects/{id}/brief (Bearer)
    Ctrl->>Svc: findProjectOrThrow(id, currentUser) → saveNewVersion()
    Svc->>DB: Insert Brief (version = prev + 1, edited_by_user = true)
    Svc-->>Ctrl: BriefResponse DTO
    Ctrl-->>FE: 200 OK + BriefResponse
```

## 3. Entity-Relationship Diagram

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

    EMAIL_OTP_CHALLENGES {
        bigint id PK
        varchar(254) email UK
        varchar(100) code_hash
        datetime(6) expires_at
        int failed_attempts
        int send_count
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

    REQUIREMENT_ITEMS {
        bigint id PK
        bigint project_id FK
        varchar(40) category
        varchar(100) label
        varchar(12) status
        text detail
        text source_quote
        int start_index
        int end_index
        int sort_order
    }

    VAGUE_TERM_FLAGS {
        bigint id PK
        bigint project_id FK
        varchar(60) term
        text source_quote
        int start_index
        int end_index
        varchar(300) why_it_matters
    }

    BRIEFS {
        bigint id PK
        bigint project_id FK
        int version
        mediumtext content
        json fields_json
        boolean edited_by_user
        datetime(6) created_at
    }

    DELIVERABLES {
        bigint id PK
        bigint project_id FK
        varchar(500) item_text
        text source_quote
        varchar(10) source
        boolean is_complete
        int sort_order
        datetime(6) updated_at
    }

    CLIENT_QUESTIONS {
        bigint id PK
        bigint project_id FK
        tinyint priority
        varchar(40) category
        varchar(500) question_text
        text answer_text
        varchar(10) status
        int sort_order
        datetime(6) updated_at
    }
```

## 4. Repository & Package Layout

```text
briefready/
├── backend/
│   ├── pom.xml
│   ├── mvnw, mvnw.cmd, .mvn/
│   └── src/
│       ├── main/java/com/briefready/
│       │   ├── BriefReadyApplication.java
│       │   ├── config/        CorsConfig, PasswordEncoderConfig, JacksonConfig
│       │   ├── controller/    AnalysisController, AuthController, ProjectController
│       │   ├── dto/           request/ and response/ records
│       │   ├── entity/        User, EmailOtpChallenge, AuthToken, Project, RequirementItem, VagueTermFlag, Brief, Deliverable, ClientQuestion
│       │   ├── enums/         ItemStatus, Category, QuestionStatus, ProjectStatus, DeliverableSource, BriefFieldStatus
│       │   ├── repository/    UserRepository, EmailOtpChallengeRepository, AuthTokenRepository, ProjectRepository, ...
│       │   ├── security/      SecurityConfig, TokenAuthenticationFilter, UserPrincipal, CurrentUser
│       │   ├── service/       AuthService, OtpEmailSender, ProjectService, BriefService, ChecklistService, QuestionService, ExportService
│       │   ├── analysis/      RequestAnalyzer, TextNormalizer, SentenceSplitter, QuoteLocator,
│       │   │                  VagueTermDetector, GapDetector, QuestionGenerator, BriefComposer,
│       │   │                  extractors/ (ProjectTypeExtractor, PageCountExtractor, FeatureExtractor,
│       │   │                               DeadlineExtractor, BudgetExtractor, ContentOwnershipExtractor,
│       │   │                               DesignBrandingExtractor, PlatformTechExtractor, HostingDomainExtractor,
│       │   │                               TargetAudienceExtractor, ResponsibilityExtractor, ConstraintExtractor,
│       │   │                               AcceptanceCriteriaExtractor)
│       │   ├── mapper/        ReviewMapper
│       │   └── exception/     ApiError, ResourceNotFoundException, InvalidRequestException, AuthenticationFailedException,
│       │                      TooManyRequestsException, GlobalExceptionHandler
│       └── main/resources/
│           ├── application.properties
│           ├── application-demo.properties
│           ├── application-dev.properties
│           ├── db/migration/V1__init_schema.sql
│           ├── db/migration/V2__users_and_auth.sql
│           ├── db/migration/V3__email_otp_auth.sql
│           └── analysis/vague-terms.json
├── frontend/
│   ├── index.html, features.html, how-it-works.html, workspace.html, about.html
│   ├── css/styles.css
│   └── js/
│       ├── config.js
│       ├── api.js
│       ├── common.js
│       └── app.js
└── docs/
```

## 5. REST API Contract (`/api`)

| Method | Path | Purpose | Success |
|---|---|---|---|
| `POST` | `/api/auth/otp/request` | Send a verification code to an email | `202` + generic message |
| `POST` | `/api/auth/otp/verify` | Verify a code, create account if needed, and issue a bearer token | `200` + `AuthResponse` |
| `GET` | `/api/auth/me` | Current user (auth required) | `200` + `UserResponse` |
| `POST` | `/api/auth/logout` | Revoke the presented token | `204` |
| `POST` | `/api/analyze` | Analyse without saving (public preview) | `200` + `ReviewResponse` |
| `POST` | `/api/projects` | Create project, analyse, save everything (brief v1) | `201` + `ReviewResponse` + `Location` |
| `GET` | `/api/projects?page=0&size=20` | List the caller's project summaries (paginated) | `200` + `Page<ProjectSummaryResponse>` |
| `GET` | `/api/projects/{id}` | Full review incl. latest brief (`?all=true` for all questions) | `200` / `404` |
| `PUT` | `/api/projects/{id}` | Rename project / update status | `200` |
| `DELETE` | `/api/projects/{id}` | Delete project and children (cascade) | `204` / `404` |
| `POST` | `/api/projects/{id}/reanalyze` | Re-run analysis on stored text (appends new brief version) | `200` |
| `PUT` | `/api/projects/{id}/brief` | Save user-edited brief as a new version | `200` + `BriefResponse` |
| `GET` | `/api/projects/{id}/briefs` | Brief version history | `200` |
| `PATCH` | `/api/projects/{id}/deliverables/{deliverableId}` | Edit text / toggle complete | `200` |
| `POST` | `/api/projects/{id}/deliverables` | Add manual deliverable (`source: USER`) | `201` |
| `PATCH` | `/api/projects/{id}/questions/{questionId}` | Save client answer / mark answered | `200` |
| `GET` | `/api/projects/{id}/export?format=markdown\|text` | Copy-ready brief + questions | `200` (`text/markdown` or `text/plain`) |
| `GET` | `/actuator/health` | Health check | `200` |

All `/api/projects/**` routes require `Authorization: Bearer <token>` and are scoped to the token's owner. `/api/analyze` and the auth endpoints are public.

## 6. Key Technical Decisions

- **Single source of truth for the UI (`frontend/`):** Maven copies the directory into the jar under `static`, so the deployed site is same-origin and there is no duplicated HTML/CSS/JS. The old `backend/src/main/resources/static` copy was removed.
- **Opaque bearer tokens instead of JWT:** Tokens are 32 random bytes, returned once and stored as SHA-256 hashes. Logout revokes immediately, expiry is enforced server-side, and there is no signing-key management. The trade-off is one database lookup per authenticated request.
- **Email OTP authentication:** Codes are cryptographically random, BCrypt-hashed at rest, single-use, expire after five minutes, and are protected by per-email send and verification-attempt limits. SMTP credentials are supplied through environment variables; no code is returned by the API.
- **Stateless Spring Security filter chain:** No server session; CSRF is disabled because no cookie is used. `/api/projects/**` is authenticated, while preview analysis and auth endpoints stay public.
- **Ownership at the query layer:** `ProjectRepository` exposes `findByOwner_Id…` and `findByIdAndOwner_Id`, so another user's project resolves to `404` rather than leaking existence via `403`.
- **Rule-based, deterministic analysis engine (no third-party AI APIs):** Honours the "no integrations required" constraint, requires zero API keys, runs deterministically offline, and guarantees every `CONFIRMED` and `UNCLEAR` statement can be traced back to an exact character offset in the original request.
- **DTOs (Java records) instead of JPA entities on the API boundary:** Prevents lazy-loading crashes (`open-in-view=false`), avoids bidirectional JSON recursion, and decouples persistence schema changes from the REST contract.
- **Flyway migrations + `ddl-auto=validate` instead of `ddl-auto=update`:** Ensures reproducible, version-controlled DDL across local MySQL, test H2, and future environments. `V3__email_otp_auth.sql` adds OTP challenges and makes the legacy password column nullable without losing existing accounts or projects.
- **Character-offset quote verification (`QuoteLocator`):** Every quote is checked with `original.substring(startIndex, endIndex).equals(sourceQuote)` before persistence or serialization, enforcing the non-negotiable rule that assumptions or fabricated quotes are never presented as facts.
- **Immutable brief versioning:** Saving edits via `PUT /api/projects/{id}/brief` or re-analysing creates a new row in `briefs` with an incremented `version` (`UNIQUE(project_id, version)`), preserving user edits alongside generated drafts.
- **Zero-setup `demo` profile:** H2 in MySQL mode with a file-backed database lets reviewers run the whole product with only a JDK, while production remains MySQL.
