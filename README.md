# Blogging Platform API – Phase V (Performance)

A REST API for a blogging platform: users write posts, add tags, comment and review.

Phase V makes it **fast under load**, measured before and after: profiling with **VisualVM**, **JMeter** load tests
(100 / 500 / 1,000 users), **asynchronous** statistics (`CompletableFuture` on tuned, bounded thread pools),
**thread-safe** shared caches (`sync = true` on Caffeine's concurrent maps, tested with 32 threads at once), **caching
without stampedes**, DSA improvements on existing features (a top-k **min-heap** for the security report, a `HashSet`
word walk for post moderation, counts in one `GROUP BY`) and **runtime metrics** (Actuator, Micrometer,
`logs/metrics.log`). Every change targets a measured bottleneck or a user story of the brief. Reports: [`Docs/perf`](Docs/perf).

Phase IV made it **secure and production-ready**: Spring Security with **JWT** login, **Google OAuth2** login,
**role-based access** (`ADMIN`, `AUTHOR`, `READER`), **CORS**, a reasoned **CSRF** setup, **BCrypt** passwords, a
**token blacklist** (Caffeine cache) and session registry (hash maps), **brute-force protection** and a **security event log**.
The data layer of Phase III (JPA queries, paging, transactions, caching, soft delete) is unchanged underneath.

| | |
|---|---|
| Language / framework | Java 21, Spring Boot 4.1.2 (Spring MVC, Spring Data JPA, Hibernate 7) |
| Security | Spring Security 7, JJWT 0.12.6 (HS256), Spring Security OAuth2 Client (Google), BCrypt |
| Database | MySQL 8 |
| Cache | Spring Cache + Caffeine (in memory) |
| API docs | springdoc OpenAPI 3 + Swagger UI (with a JWT "Authorize" button) |
| Other | Bean Validation, Spring AOP, Lombok, Logback, Spring Boot Actuator + Micrometer |
| Performance tools | Apache JMeter 5.6.3 (load), VisualVM 2.2.1 (profiling over JMX), `jcmd` (thread dumps) |

Database design: [`Docs/erd.png`](Docs/erd.png) · How it was built, phase by phase: [`phases.md`](phases.md) ·
Performance reports: [baseline](Docs/perf/baseline-report.html), [before / after](Docs/perf/final-report.html) ·
Every epic and user story, where it is and what proves it: [Phase V, epic by epic](#phase-v-epic-by-epic) ·
Each epic explained with diagrams (PDF): [`Docs/explained`](Docs/explained/README.md) ·
Commit history and conventions: [section 11](#11-commits-and-history)

---

## 1. Features

**Performance (Phase V)**
- **Async statistics:** `GET /api/stats` is an asynchronous controller (`CompletableFuture`); its 5 independent
  queries run in parallel on a bounded pool and the result is cached 30 s with one computation at a time.
- **Thread pools:** two bounded pools (analytics, async web), back-pressure when full (`CallerRunsPolicy`), graceful
  shutdown; Tomcat threads and database connections sized from saturation tests (`application.properties`).
- **No cache stampede, thread-safe caches:** every hot cache uses `sync = true` (one request computes a missing entry,
  the others wait for it); post lists, summaries, search and comment pages are cached for 30–60 s and emptied by the
  writes that change them. `ThreadSafetyTest`: 32 threads miss the same page at once, the database is queried once.
- **Fewer queries:** posts by status in one `GROUP BY`, review count and average in one query.
- **Security report top 5:** the busiest endpoints and users are picked with a top-k **min-heap** (O(n log k)) instead
  of sorting every counter.
- **Post moderation:** whole words only; the algorithm is picked by the size of the word list (vectorized scan below
  100 words, a `HashSet` walk above).
- **Metrics:** Actuator + Micrometer (`/actuator/health` public, `/actuator/metrics` ADMIN), request percentiles,
  thread-pool, connection-pool and cache metrics, a timer per service method, one summary line per minute in
  `logs/metrics.log`; access logging moved off the request thread (`AsyncAppender`).

**Security (Phase IV)**
- **JWT login:** `POST /api/auth/login` returns a token signed with HMAC-SHA256 (claims `sub`, `uid`, `roles`, `iat`,
  `exp`, `jti`, `iss`). A filter checks it on every request; expired, changed, unsigned or malformed tokens get **401**.
- **Google login (OAuth2):** the first Google login creates a `READER` account (no password), later logins find it by
  the verified email; the answer is our own JWT.
- **Roles and ownership:** `@PreAuthorize` on every protected endpoint; authors change only their own posts, users
  only their own comments, reviews and account; admins everything. The acting user always comes from the token.
- **Stateless:** no server session, CSRF off for the API (with the reason), **CORS** allow-list for browser frontends.
- **Passwords:** BCrypt (salted, slow on purpose). Sign-up always creates a `READER`; only an admin gives roles.
- **Revocation:** logout puts the token on a **blacklist** (Caffeine cache, O(1) per request); a role, password or account
  change revokes **all** tokens of that user; admins see active sessions and can log a user out everywhere.
- **Brute force:** 5 wrong passwords for a username from one IP within 15 minutes → **429** with `Retry-After`.
- **Monitoring:** every security event is one `key=value` line in `logs/security.log`; an admin report shows
  logins, rejected tokens, 401/403 counts, suspected brute force and the busiest endpoints and users.

**Data access (Phase III)**
- CRUD for users, posts, tags, comments and reviews, with strict validation and one standard JSON response shape.
- Derived, JPQL, native and Specification queries; paging and sorting with a whitelist; a keyset (cursor) feed.
- MySQL full-text search; transactions (optimistic locking, `rollbackFor` on a checked exception, `REPEATABLE_READ` stats).
- Caffeine caching that is never stale after a write; soft delete everywhere.

---

## 2. Requirements

- **JDK 21 or newer.** The project is built and tested with JDK 27 (compiled for release 21).
- **MySQL 8**, running locally. The user needs the right to create databases.
- No Maven install needed: the wrapper (`mvnw` / `mvnw.cmd`) is included.
- Optional: a Google Cloud OAuth client, for Google login (see 4.2).

---

## 3. Setup

### 3.1 Database
Nothing to create by hand. The JDBC URL contains `createDatabaseIfNotExist=true`, and Hibernate creates the tables
(`ddl-auto=update`).

| Database | Used by |
|---|---|
| `blog_db` | the application |
| `blog_test` | the automated tests (they never touch `blog_db`) |

On startup the app also creates (once, then it checks and does nothing):
- the three roles `ADMIN`, `AUTHOR`, `READER` (`src/main/resources/data.sql`, run after Hibernate's tables)
- unique keys that ignore soft-deleted rows (`util/SoftDeleteSchemaInitializer`)
- a FULLTEXT index on `posts(title, content)` (`util/FullTextIndexInitializer`)

### 3.2 Environment variables
Secrets are read from environment variables; nothing secret is stored in the code.

| Variable | Default | What |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/blog_db?createDatabaseIfNotExist=true` | database |
| `DB_USERNAME` | `root` | database user |
| `DB_PASSWORD` | *(empty)* | database password |
| `JWT_SECRET` | a development key | **base64, at least 32 bytes**; create one with `openssl rand -base64 32`. Set it everywhere except your own machine |
| `JWT_EXPIRATION` | `60m` | token lifetime (`30s`, `15m`, `2h`, …) |
| `ADMIN_USERNAME` / `ADMIN_EMAIL` | `admin` / `admin@blog.local` | the first admin account |
| `ADMIN_PASSWORD` | *(empty: no admin is created)* | 8+ characters, e.g. `Admin-pass1` |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | browser frontends allowed to call the API, comma-separated |
| `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` | – | the Google OAuth client (profile `google`) |
| `OAUTH2_REDIRECT_URI` | *(empty: JSON answer)* | a frontend page that receives `#access_token=...` after a Google login |

Sign-up only ever creates READERs. The first **ADMIN** account is created at startup from the three `ADMIN_*`
variables, and only while no admin exists and `ADMIN_PASSWORD` has at least 8 characters. An existing account
with that username or email is never turned into an admin. After that, an admin gives roles with
`PUT /api/users/{id}/roles`.

```powershell
# Windows PowerShell (current window)
$env:DB_PASSWORD = "your-password"
$env:ADMIN_PASSWORD = "Admin-pass1"
```
```bash
# Linux / macOS / Git Bash
export DB_PASSWORD=your-password
export ADMIN_PASSWORD=Admin-pass1
```

Or, instead of setting them in every terminal, put them in a **`.env`** file at the project root: copy
[`.env.example`](.env.example) to `.env` and fill it in. `.env` is git-ignored, and `application.properties` imports
it (`spring.config.import`), so every run started from the project folder (IntelliJ, `mvnw spring-boot:run`) reads it.
A real environment variable with the same name still wins. `.env` holds only values; all the settings stay in
`src/main/resources`.

### 3.3 Run
```bash
./mvnw spring-boot:run                                    # Windows: mvnw.cmd spring-boot:run
./mvnw spring-boot:run "-Dspring-boot.run.profiles=google"  # with Google login
```
or build a jar and run it:
```bash
./mvnw clean package -DskipTests
java -jar target/blog-0.0.1-SNAPSHOT.jar --spring.profiles.active=google
```
The API runs on **http://localhost:8080**.

### 3.4 Profiles

| Profile | Start with | What it does |
|---|---|---|
| *(none)* | `java -jar target/blog-0.0.1-SNAPSHOT.jar` | normal mode, Google login off |
| `google` | `--spring.profiles.active=google` | Google login on (needs `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET`) |
| `dev` | `--spring.profiles.active=dev` | prints every SQL statement, Hibernate session metrics and the time of every service/repository call |

Profiles can be combined: `--spring.profiles.active=google,dev`.

The app starts with an empty database: no test data is loaded. Sign up through the API, and set `ADMIN_PASSWORD`
for the first admin account (see 3.2).

---

## 4. Security

### 4.1 Log in with a JWT
```http
POST /api/auth/register      { "username": "anna", "email": "anna@test.com", "password": "secret123" }   → 201, READER
POST /api/auth/login         { "username": "anna", "password": "secret123" }                              → 200
GET  /api/auth/me            Authorization: Bearer <accessToken>                                          → 200
POST /api/auth/logout        Authorization: Bearer <accessToken>                                          → 200, token revoked
```
```json
{ "success": true, "status": 200, "message": "Logged in successfully",
  "data": { "accessToken": "eyJhbGciOiJIUzI1NiJ9...", "tokenType": "Bearer", "expiresIn": 3600,
            "expiresAt": "2026-11-19T13:10:00Z", "username": "anna", "roles": ["READER"] } }
```
The token is three base64url parts, `header.payload.signature`. The payload can be read by anyone (jwt.io, or the
Postman collection's test script):
```json
{ "jti": "5f3b9c2e-...", "iss": "blog-platform", "sub": "anna", "uid": 7, "roles": ["READER"],
  "iat": 1763379000, "exp": 1763382600 }
```
The signature is `HMAC-SHA256(JWT_SECRET, header.payload)`: changing one letter of the payload (`READER` → `ADMIN`)
makes it invalid.

| 401 message | When |
|---|---|
| `Authentication required: log in and send 'Authorization: Bearer <token>'` | no token on a protected endpoint |
| `Token has expired, please log in again` | `exp` is in the past |
| `Token signature is not valid` | header or payload changed, or signed with another secret |
| `Unsigned tokens are not accepted` | `"alg": "none"` |
| `Token is malformed or not valid` | broken text, wrong issuer |
| `Token has been revoked, please log in again` | after logout, a role / password change, an account delete or an admin's forced logout |
| `Invalid username or password` | wrong login (the same text for an unknown user) |

A bad token is refused even on a public endpoint; another `Authorization` scheme (for example `Basic`) is ignored.

**Sign-in page:** the root page, **http://localhost:8080/** (public, no token needed). It is one plain static file,
`src/main/resources/static/index.html` (HTML + JavaScript, black and white, no Java behind it; its script only
`fetch`es the API): a username / password form that calls `POST /api/auth/login`, and a *Continue with Google* button. After a successful login it asks `GET /api/auth/me` who
the token belongs to and shows **Welcome, `<username>`** with a *Log out* button (`POST /api/auth/logout`). The token
is kept in `sessionStorage`, so a refresh keeps you signed in until the tab is closed.

### 4.2 Google login (OAuth2)
1. Google Cloud console → *APIs & Services → Credentials → Create credentials → OAuth client ID* (Web application).
   Authorized redirect URI: `http://localhost:8080/login/oauth2/code/google`.
2. Give the app the client id and secret, either as environment variables (`GOOGLE_CLIENT_ID`,
   `GOOGLE_CLIENT_SECRET`) or in the local **`.env`** file at the project root (see 3.2):
   ```properties
   GOOGLE_CLIENT_ID=1234-abc.apps.googleusercontent.com
   GOOGLE_CLIENT_SECRET=GOCSPX-...
   ```
3. Run with the `google` profile, open **http://localhost:8080/** and click *Continue with Google*
   (that button is a link to `/oauth2/authorization/google`).

After Google, the app finds the user by the **verified** email (or creates a READER with provider `GOOGLE`, Google's
id and no password), issues its own JWT and sends the browser back to `/#access_token=...` (or to
`OAUTH2_REDIRECT_URI`, e.g. another frontend); the sign-in page reads the token from the fragment, removes it from the
address bar and shows *Welcome, `<username>`*. With `OAUTH2_REDIRECT_URI` set to an empty value the app answers with
the JWT as JSON instead. An unverified Google email is refused. Without the `google` profile the app runs normally and
Google login is simply off.

### 4.3 Access rules (RBAC)
Log in with `POST /api/auth/login` and send the token as `Authorization: Bearer <token>`.
The acting user always comes from the token: the bodies have no `authorId` / `userId` (sending one → 400).

| Endpoint | Anonymous | READER | AUTHOR | ADMIN |
|---|---|---|---|---|
| `POST /api/auth/register`, `POST /api/auth/login` | ✅ | ✅ | ✅ | ✅ |
| every `GET` on `/api/posts/**` and `/api/tags/**` (posts, comments, reviews, tags) | ✅ | ✅ | ✅ | ✅ |
| `GET /api/auth/me`, `POST /api/auth/logout`, `GET /api/stats` | 401 | ✅ | ✅ | ✅ |
| `POST /api/posts` | 401 | 403 | ✅ | ✅ |
| `PUT`, `PATCH …/publish`, `DELETE` on `/api/posts/{id}` | 401 | 403 | own posts | ✅ |
| `POST` a comment or a review | 401 | ✅ | ✅ | ✅ |
| `PUT` / `DELETE` a comment, `DELETE` a review | 401 | own | own | ✅ |
| `POST /api/tags` | 401 | 403 | ✅ | ✅ |
| `DELETE /api/tags/{id}` | 401 | 403 | 403 | ✅ |
| `GET`, `PUT`, `DELETE` on `/api/users/{id}`, `GET /api/users/by-username/{username}` | 401 | own account | own account | ✅ |
| `GET /api/users`, `PUT /api/users/{id}/roles` | 401 | 403 | 403 | ✅ |
| `GET /api/cache-stats`, `/api/admin/**` | 401 | 403 | 403 | ✅ |

- **401**: no token, or an expired / changed / malformed / revoked one. **403**: logged in, but not allowed.
- *own* = the caller wrote it (or is that user). A post or comment that doesn't exist is **404**, not 403.
- Changing a post needs the AUTHOR role **and** being its author: a former author can't change old posts.
- An admin can't remove ADMIN from their own account (409), so the platform always keeps an admin.
- A role change revokes the user's tokens: the next login carries the new roles.
- Every endpoint's exact rule (its `@PreAuthorize`) is also shown in Swagger UI, at the end of its description.

### 4.4 Logout and revoked tokens
A JWT can't be deleted (the server keeps no copy), so the app keeps two things in memory, a Caffeine cache and a pair of hash maps:

| Store | Key → value | Used for |
|---|---|---|
| `TokenBlacklist` (Caffeine cache) | token id (`jti`) → expiry | one O(1) lookup on every request; each entry expires together with its token, so nothing is purged by hand and the cache has no size limit (an early eviction would un-revoke a token) |
| `ActiveSessionRegistry` | token id → session (user, IP, requests, last seen), user id → token ids | "log this user out everywhere" without scanning all sessions |

| Event | Effect |
|---|---|
| `POST /api/auth/logout` | that token only; the user's other devices stay logged in |
| `PUT /api/users/{id}/roles`, `PUT /api/users/{id}` (new password), `DELETE /api/users/{id}` | every token of that user |
| `DELETE /api/admin/security/users/{id}/sessions` (ADMIN) | every token of that user |
| `GET /api/admin/security/sessions` (ADMIN) | lists every token in use |

Both maps live in memory: after a restart they are empty (tokens are short-lived). Several servers would share
them through Redis.

### 4.5 CORS vs CSRF
Two different browser problems, often confused:

| | **CORS** (Cross-Origin Resource Sharing) | **CSRF** (Cross-Site Request Forgery) |
|---|---|---|
| What it is | a browser rule: may a page from origin A **read** the answer of origin B? | an attack: a foreign page makes your browser **send** a request with your cookie |
| Who sets it | the server sends `Access-Control-Allow-*` headers, the browser enforces them | the attacker; the server must defend itself |
| Protects | the answer (JavaScript of an unknown page can't read it) | the action (a forged request must not change anything) |
| Needs | an allow-list of origins | a secret token in every form + `SameSite` cookies |
| Applies to | browsers only (Postman and curl ignore it) | logins kept in **cookies** |

**In this project**
- **CORS on the API:** only the origins in `CORS_ALLOWED_ORIGINS` (default `http://localhost:3000`) may call it from a
  browser; methods `GET POST PUT PATCH DELETE`, headers `Authorization` and `Content-Type`; `Retry-After` is readable
  by the frontend. A preflight (or request) from any other origin, or for another method / header, gets **403**.
  The preflight needs no token.
- **No CSRF token on the API:** the JWT travels in the `Authorization` header, which only our own JavaScript can set.
  A foreign page can make the browser send cookies, but not this header, and the API has no login cookie. So CSRF has
  nothing to abuse, and the API stays stateless (`csrf().disable()`, no session).
- **When CSRF protection is needed:** an app that keeps the login in a **cookie** (server session, `JSESSIONID`) must
  turn Spring Security's CSRF filter on: every form carries a hidden `_csrf` token that a foreign page can't know,
  and a POST without it gets 403. The JWT API has no such cookie, so it doesn't need it. The session cookie is
  `HttpOnly` and `SameSite=Lax`.
- **CSRF demo (form-based endpoint):** open **http://localhost:8080/csrf-demo**. It is a second filter chain
  (`SecurityConfig.csrfDemoSecurity`, `@Order(1)`, only `/csrf-demo/**`) with a server session and CSRF **on**, and a
  page ([CsrfDemoController](src/main/java/com/blogPlatform/III/blog/controller/CsrfDemoController.java)) with two forms:
  - **Save note** carries the hidden `_csrf` token → the note is saved (303 back to the page);
  - **Send without token** is what a forged form from another site looks like (it has the cookie, but not the token)
    → `403 {"message": "Missing or invalid CSRF token"}`, logged as `ACCESS_DENIED ... reason=CSRF`.

  A made-up token or the token of another session is refused too (`CsrfTest`). Every other URL stays on the
  stateless JWT chain (`apiSecurity`, `@Order(2)`) with CSRF off.
- **CORS does not stop CSRF:** a plain HTML form post is sent by the browser no matter what CORS says (CORS only hides
  the answer). That's why cookie-based apps need the CSRF token as well.

### 4.6 Brute-force protection and the security log
**Sliding window:** for every `username|ip` the app keeps the times of the recent failed logins (a queue, oldest
first). 5 failures inside 15 minutes block that pair until the oldest one is 15 minutes old:
```
HTTP/1.1 429 Too Many Requests
Retry-After: 899
{ "success": false, "status": 429, "message": "Too many failed logins. Try again in 15 minute(s)", ... }
```
While blocked, even the right password gets 429. The owner on another network is not affected. A correct password
resets the count. Change the limits with `app.security.login.max-failures` / `app.security.login.window`.

**Security log** (`logs/security.log`): one `key=value` line per event.
The events are written with **AOP**: [SecurityEventAspect](src/main/java/com/blogPlatform/III/blog/aop/SecurityEventAspect.java)
runs around the methods where each event happens (`AuthService.login` returns or throws, `SecurityErrorHandler` answers
401 / 403, `ActiveSessionRegistry.revokeAll` returns, ...), writes the line and counts the event for the report below,
all in that one class. The login, token and access code itself has no logging calls.
```
2026-11-18T11:44:34.298+02:00 WARN  LOGIN_FAILURE user=victim ip=203.0.113.7 failures_for_user=5
2026-11-18T11:44:34.360+02:00 WARN  LOGIN_BLOCKED user=victim ip=203.0.113.7 retry_after_s=899
2026-11-18T11:45:02.120+02:00 INFO  LOGIN_SUCCESS user=anna ip=10.0.0.4 method=PASSWORD
2026-11-18T11:45:10.004+02:00 WARN  TOKEN_REJECTED ip=10.0.0.9 method=GET path=/api/auth/me reason="Token signature is not valid"
2026-11-18T11:46:00.551+02:00 WARN  ACCESS_DENIED user=anna ip=10.0.0.4 method=GET path=/api/admin/security/report reason=ROLE
2026-11-18T11:47:12.900+02:00 INFO  TOKENS_REVOKED user_id=7 count=2 reason=ROLE_CHANGE
```
Events: `LOGIN_SUCCESS` (`method=PASSWORD|GOOGLE`), `LOGIN_FAILURE`, `LOGIN_BLOCKED`, `GOOGLE_LOGIN_FAILURE`,
`TOKEN_REJECTED`, `ACCESS_UNAUTHENTICATED` (401), `ACCESS_DENIED` (403), `LOGOUT`, `TOKENS_REVOKED`. Line breaks in
user input are replaced, so nobody can forge a line (log injection).
```bash
grep LOGIN_FAILURE logs/security.log | grep -o "ip=[^ ]*" | sort | uniq -c | sort -rn     # failing IPs
```
```powershell
Select-String -Path logs\security.log -Pattern "LOGIN_BLOCKED|ACCESS_DENIED"
```

**Report** (`GET /api/admin/security/report`, ADMIN): login successes / failures / blocks, rejected tokens, 401 and
403 counts, active and revoked tokens, who is blocked now, **suspected brute force** (every username and IP with 5+
failed logins) and the top 5 **endpoints** (`/api/posts/7` counts as `/api/posts/{id}`) and **users**.
Counted in memory since the last start; the two log files below are the permanent record.

**Log files and their retention policy**, all set in [logback-spring.xml](src/main/resources/logback-spring.xml)
(the `logs/` folder is git-ignored):

| File | One line per | Example |
|---|---|---|
| `logs/security.log` | security event (above) | `WARN  LOGIN_FAILURE user=anna ip=10.0.0.4 failures_for_user=1` |
| `logs/access.log` | `/api/` request | `API_REQUEST user=anna ip=10.0.0.4 method=GET path=/api/posts/7` |

- **daily files:** at midnight today's file is renamed with its date (`security-2026-11-20.log`, `access-2026-11-20.log`)
- **30 days kept** (`KEEP_DAYS`): older files are deleted
- **size cap** (`TOTAL_SIZE_CAP`, 1 GB per log): when all files of one log grow past it, the oldest are deleted first
- **clean at startup** (`cleanHistoryOnStart`): old files go even if the app was off at midnight
- the access log stays out of the console (`additivity="false"`); the security log is shown there too

Change `KEEP_DAYS` / `TOTAL_SIZE_CAP` at the top of the XML.

### 4.7 Hashing and data structures (DSA)

| Where | Technique | Why |
|---|---|---|
| passwords | **BCrypt** (random salt, cost 10) | one-way and slow on purpose: a stolen database is expensive to crack |
| token signature | **HMAC-SHA256** with `JWT_SECRET` | fast keyed hash: proves the token is ours and unchanged, on every request |
| revoked tokens | Caffeine `Cache<jti, expiry>` with a per-entry `Expiry` | O(1) check per request, thread-safe, every entry leaves when its token expires (no purge job) |
| active sessions | two hash maps (by token id, by user id) | logout = O(1), "all tokens of a user" = one lookup |
| failed logins | `ConcurrentHashMap<username|ip, Deque<time>>` | sliding window: old entries leave at the front, O(removed) |

---

## 5. API documentation

| What | Where |
|---|---|
| Swagger UI (try every endpoint) | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| Postman collection (every security rule, with tests) | [`postman/blog-platform-IV-security.postman_collection.json`](postman/blog-platform-IV-security.postman_collection.json) |
| Postman collection "blogplatform4 api" (every endpoint, no tests) | [`postman/blogplatform4-api.postman_collection.json`](postman/blogplatform4-api.postman_collection.json) |
| Postman collection, Phase V baseline (the requests used to measure the baseline, story 1.1) | [`postman/blog-platform-V-baseline.postman_collection.json`](postman/blog-platform-V-baseline.postman_collection.json) |
| Postman collection, Phase V performance (the hot endpoints with time limits, the health check) | [`postman/blog-platform-V-performance.postman_collection.json`](postman/blog-platform-V-performance.postman_collection.json) |

**Swagger UI:** log in with `POST /api/auth/login`, copy `accessToken`, click **Authorize** and paste it. Endpoints
without a lock are public; every description ends with its **Access** rule (the endpoint's `@PreAuthorize`).

**Postman:**
1. Start the app with `ADMIN_PASSWORD` set (the first start creates the admin).
2. *Import → File* the collection; set the collection variables `adminUsername` / `adminPassword` to the same values.
3. Run the whole collection with the *Collection Runner*, in order: 38 requests in 7 folders (sign-up and JWT, bad
   tokens, roles and ownership, CORS, logout and revocation, brute force and the report, clean-up). Every run uses
   fresh usernames and deletes what it created.

**Postman, by hand ("blogplatform4 api"):** 46 requests in 8 folders (auth, posts, comments, reviews, tags, users,
admin and monitoring, CORS and tokens), no test scripts. Bodies and URLs hold real values from the existing `blog_db`
(e.g. `user1` / `password123`, an AUTHOR, and its posts 603, 731, 962); only `baseUrl`, `token` and `adminToken` are
variables. Log in, paste `data.accessToken` into `token` (and the admin's into `adminToken`), then send any request;
each description gives its access rule and which row it uses.

### Response format
Every endpoint answers with the same envelope:
```json
{ "success": true,  "status": 201, "message": "Post created successfully", "data": { "id": 1, "...": "..." }, "timestamp": "2026-11-09T15:30:00" }
{ "success": false, "status": 400, "message": "Validation failed", "errors": { "email": "must be a valid email address" }, "path": "/api/auth/register", "timestamp": "..." }
```

| Status | When |
|---|---|
| 200 / 201 | OK / created (DELETE also answers 200 with a message) |
| 400 | any validation failure (see below), banned word |
| 401 | not logged in, or a bad / revoked token, or a wrong login (see 4.1) |
| 403 | logged in, but your role or ownership doesn't allow it; a browser origin that is not allowed (CORS) |
| 404 | id not found, unknown URL |
| 405 | wrong HTTP method |
| 409 | duplicate among live rows (username, email, tag, title, review), **optimistic-lock conflict**, removing your own ADMIN role |
| 429 | too many failed logins (`Retry-After` header) |

### Endpoints

| Method | URL | Notes |
|---|---|---|
| POST | `/api/auth/register` | sign-up, always READER |
| POST | `/api/auth/login` | returns the JWT |
| GET / POST | `/api/auth/me` / `/api/auth/logout` | current user / revoke this token |
| GET | `/oauth2/authorization/google` | Google login (browser, profile `google`) |
| GET | `/api/users` | ADMIN, paged |
| GET / PUT / DELETE | `/api/users/{id}` | own account or ADMIN; GET is cached |
| PUT | `/api/users/{id}/roles` | ADMIN: `{"roles": ["AUTHOR", "READER"]}` |
| GET | `/api/users/by-username/{username}` | own account or ADMIN |
| POST / GET | `/api/posts` | GET: filters `status, author, tag, keyword, from, to` + `page, size, sort` |
| GET / PUT / DELETE | `/api/posts/{id}` | GET is cached; PUT needs the `version` you read |
| PATCH | `/api/posts/{id}/publish` | |
| GET | `/api/posts/feed?cursor=&size=` | keyset (cursor) paging |
| GET | `/api/posts/search?keyword=` | full-text, best match first |
| GET | `/api/posts/summaries` | light paged list |
| GET | `/api/posts/top-rated?minRating=&page=&size=` | paged ranking, cached 60 s per page |
| GET | `/api/posts/popular?page=&size=` | paged ranking, cached 60 s per page |
| POST / GET | `/api/posts/{postId}/comments` | GET is paged |
| GET | `/api/posts/{postId}/comments/count` | |
| PUT / DELETE | `/api/posts/{postId}/comments/{id}` | PUT needs the `version` you read |
| POST / GET | `/api/posts/{postId}/reviews` | one review per user per post; GET is paged |
| DELETE | `/api/posts/{postId}/reviews/{id}` | |
| POST / GET | `/api/tags` | GET is paged and cached |
| GET / DELETE | `/api/tags/{id}` | |
| GET | `/api/tags/usage` | posts per tag (native SQL), paged |
| GET | `/api/stats` | counts from one snapshot (REPEATABLE_READ) |
| GET | `/api/cache-stats` | ADMIN: cache hits / misses |
| GET | `/api/admin/security/report` | ADMIN: security report (4.6) |
| GET | `/api/admin/security/sessions` | ADMIN: active tokens |
| DELETE | `/api/admin/security/users/{id}/sessions` | ADMIN: log a user out everywhere |

Every `DELETE` of a resource is a **soft delete**, see [Deleting (soft delete)](#deleting-soft-delete).

### Pagination and sorting
```
GET /api/posts?page=0&size=20&sort=createdAt,desc
GET /api/posts?status=PUBLISHED&tag=java&sort=title,asc
```
**Every GET that returns a list is paged.** Without parameters it answers page 0 with the default size and order below; there is no "give me everything" endpoint.

| List | Default size | Default order | Sort fields (anything else is a 400) |
|---|---:|---|---|
| `GET /api/posts` | 10 | newest first | `id, title, status, createdAt, updatedAt` |
| `GET /api/posts/summaries` | 20 | newest first | `id, title, createdAt` |
| `GET /api/posts/search` | 10 | best match | none (relevance) |
| `GET /api/posts/top-rated` | 10 | best average first | none (ranking) |
| `GET /api/posts/popular` | 10 | highest score first | none (ranking) |
| `GET /api/posts/{postId}/comments` | 10 | oldest first | `id, createdAt` |
| `GET /api/posts/{postId}/reviews` | 10 | newest first | `id, rating, createdAt` |
| `GET /api/users` | 20 | username A → Z | `id, username, createdAt` |
| `GET /api/tags` | 20 | name A → Z | `id, name` |
| `GET /api/tags/usage` | 20 | most used first | none (ranking) |
| `GET /api/posts/feed` | 10 | newest first | cursor instead of pages (see below) |

- **Response:** `data.content` plus `page`, `size`, `totalElements`, `totalPages`, `first`, `last`, `sort`.
- **Size:** allowed 1–100. A bigger size is a **400**, not silently cut down (`@ValidPageable`).
- **Not paged on purpose:** single items, the comment count, `/api/stats`, `/api/cache-stats`, the security report and the session list.
- **Deep pages:** use the feed, `GET /api/posts/feed?size=20`, then send `cursor=<nextCursor>`. It costs the same at any depth.

### Validation (strict)
Every input is checked with Bean Validation before the service runs. A failure is a 400 that lists every bad field.

| Input | Rules |
|---|---|
| Sign-up / user body | `username` 3–50 chars, letters/digits/`.`/`_`/`-` · `email` valid, with a domain dot · `password` 8–100 chars with at least one letter and one digit · no `role` field |
| Login body | `username` and `password` not blank (no format rules: they would help a guesser) |
| Roles body | `roles` not empty, each one of `ADMIN`, `AUTHOR`, `READER` |
| Post body | `title` 3–200 · `content` 1–10,000 · max 10 `tags`, each 1–50 chars (letters, digits, spaces, `. _ + # -`) · `version` ≥ 0 on update · **no `authorId`** (the author is the token's user) |
| Comment / review body | comment `content` 1–2,000 · `rating` whole number 1–5 · `reviewText` ≤ 2,000 · **no `userId`** |
| Path ids | must be positive (`/api/posts/0` → 400) |
| Post filters | `author` = valid username · `tag` = valid tag name · `keyword` 3–100 · `from` ≤ `to` (yyyy-MM-dd) |
| JSON | unknown fields, `"5"` (text) for a number, `4.5` for a whole number, duplicate fields and trailing data are refused |

```json
{ "success": false, "status": 400, "message": "Request body is not valid", "errors": { "authorId": "unknown field" } }
```
The rules live in the request records (`dto/request/`), on the controller parameters, and in `validation/`
(`@ValidPageable`, `@ValidCursor`, `@Username`, `@TagName`, each with its own validator class).

### Deleting (soft delete)
A delete does not remove the row. It sets `deleted_at` (users, posts, comments, reviews, tags), and from then on the API treats the row as gone: 404, not in any list, search, ranking or count. A second delete is a 404. A deleted user can't log in and their tokens are revoked.

| Piece | Where | What it does |
|---|---|---|
| `@SQLDelete` | each entity | `repository.delete()` runs `UPDATE ... SET deleted_at = NOW(6) WHERE id = ? AND deleted_at IS NULL` instead of `DELETE` (plus `AND version = ?` for posts and comments) |
| `@SQLRestriction("deleted_at IS NULL")` | each entity | Hibernate adds the condition to every query it writes |
| native queries | `searchFullText`, `findPopular`, `findTagUsage` | `deleted_at IS NULL` written by hand |
| cascade | `PostService.delete` | an UPDATE does not fire `ON DELETE CASCADE`, so the service soft-deletes a post's comments and reviews in the same transaction |
| unique keys on live rows | `util/SoftDeleteSchemaInitializer` | a generated column `not_deleted` (1 = live, NULL = deleted) ends every unique key, so deleted usernames, emails, titles, tag names and reviews can be used again |

---

## 6. Caching configuration

The caches are set up in [`config/CacheConfig.java`](src/main/java/com/blogPlatform/III/blog/config/CacheConfig.java): Spring Cache with **Caffeine**, `@EnableCaching(order = HIGHEST_PRECEDENCE)`.

| Cache | Holds (always DTOs) | Key | Max entries | TTL |
|---|---|---|---:|---|
| `posts` | `PostResponse` | post id | 10,000 | 10 min |
| `users` | `UserResponse` | user id | 5,000 | 30 min |
| `tags` | one page of tags | `page-size-sort` | 100 | 1 h |
| `popularPosts` | one page of popular posts | `page-size` | 20 | 60 s |
| `topRatedPosts` | one page of top-rated posts | `minRating-page-size` | 50 | 60 s |
| `postList` (Phase V) | one page of the filtered post list | filter + page | 1,000 | 30 s |
| `postSummaries` (Phase V) | one page of summaries | page | 200 | 30 s |
| `postSearch` (Phase V) | one page of full-text results | keyword (any case) + page | 1,000 | 60 s |
| `postComments` (Phase V) | one page of a post's comments | post id + page | 2,000 | 60 s |
| `stats` (Phase V) | the dashboard numbers | – | 1 | 30 s |

Every write that changes cached data updates or clears it (`@CachePut` / `@CacheEvict`), the cache runs outside the
transaction (a hit needs no DB connection), and `GET /api/cache-stats` (ADMIN) shows hits, misses and evictions.
Phase V: every hot cache is `@Cacheable(sync = true)`, so when an entry is missing under load only **one** request
computes it and the others wait for that result, instead of all running the same query (the cache stampede the
baseline found on popular posts).

---

## 7. Performance and profiling (Phase V)

Everything is in [`Docs/perf`](Docs/perf), as HTML pages that open in any browser, offline:

| File | What it shows |
|---|---|
| [`baseline-report.html`](Docs/perf/baseline-report.html) | Phase IV code under 100 / 500 / 1,000 users: latency, throughput and failures per endpoint, CPU of the app and MySQL, heap, thread states, thread dumps, VisualVM screenshots, the four bottlenecks (story 1.2) |
| [`final-report.html`](Docs/perf/final-report.html) | before / after at every level, VisualVM before / after, thread pool tuning, Epic 4 (each acceptance criterion with its evidence, the hot endpoints, algorithm benchmarks, findings: section 7), concurrent writes, methodology (story 5.2) |
| [`jmeter/<run>/index.html`](Docs/perf/jmeter) | JMeter's own dashboard per run: [baseline-100](Docs/perf/jmeter/baseline-100/index.html), [baseline-500](Docs/perf/jmeter/baseline-500/index.html), [baseline-1000](Docs/perf/jmeter/baseline-1000/index.html), [after-100](Docs/perf/jmeter/after-100/index.html), [after-500](Docs/perf/jmeter/after-500/index.html), [after-1000](Docs/perf/jmeter/after-1000/index.html); the shared scripts and styles are in `jmeter/lib` |
| `blog-load.jmx`, `blog-writes.jmx` | the JMeter plans (read load; many users commenting on one post) |
| `run-load.ps1`, `run-writes.ps1`, `sample-resources.ps1` | run a plan from the command line; sample CPU, heap and threads during a run |

The two reports are single files (screenshots and charts inside). On GitHub, download them or the folder and open them
locally: GitHub shows HTML files as source.

### Phase V, epic by epic

Every user story of the brief, where it is in the code and what proves it. Nothing was added that the stories don't
ask for: each change is either a fix for a measured bottleneck (B1–B4, below) or applied to a feature the app already
had. Each epic is explained in full, with diagrams, in its PDF in [`Docs/explained`](Docs/explained/README.md).

#### Epic 1 · Performance Bottleneck Analysis ([PDF](Docs/explained/epic-1-performance-bottleneck-analysis.pdf))

| Story | What was done | Where | Evidence |
|---|---|---|---|
| 1.1 Find the bottlenecks | The Phase IV code (commit `0e87933`, as a jar) loaded with JMeter at 100 / 500 / 1,000 users on the post list and feed, comment pages and `/api/stats`; profiled with VisualVM over JMX (Monitor, Threads, Sampler), a `jcmd` thread dump per run, CPU and memory sampled every ~6 s. Test data: ~100k posts, ~400k comments, ~200k reviews, users `perfuser1` … `perfuser1000` | `Docs/perf/blog-load.jmx`, `run-load.ps1`, `sample-resources.ps1` | JMeter dashboards [baseline-100](Docs/perf/jmeter/baseline-100/index.html), [500](Docs/perf/jmeter/baseline-500/index.html), [1000](Docs/perf/jmeter/baseline-1000/index.html) |
| 1.2 Bottleneck report | Latency, throughput and failures per endpoint, CPU of the app and MySQL, heap, thread states and dumps at every level; the four bottlenecks to fix: **B1** 10 connections for 200 threads, MySQL CPU 56–64%; **B2** `/api/stats`, 8 queries in a row; **B3** popular-posts cache stampede; **B4** list pages never cached | `Docs/perf` | [`baseline-report.html`](Docs/perf/baseline-report.html) |

#### Epic 2 · Asynchronous Programming Implementation ([PDF](Docs/explained/epic-2-asynchronous-programming.pdf))

| Story | What was done | Where | Evidence |
|---|---|---|---|
| 2.1 Async request handling | `/api/stats` (B2): its 5 independent queries run in parallel with `CompletableFuture.supplyAsync` on the bounded **analytics** pool (5 threads) instead of 8 in a row, waited for with a timeout (`app.stats.timeout`, 10 s); the controller returns a `CompletableFuture`, so the Tomcat thread is freed while the **async web** pool (8 / 16) does the work; result cached 30 s with `sync = true`. Both pools: bounded queues, `CallerRunsPolicy` when full, graceful shutdown; async requests time out after 30 s | `StatsService`, `StatsController`, `config/AsyncConfig`, `AsyncProperties`, `app.async.*` | statistics 634 → 289 ms (`StatsBenchmarkTest`); `StatsTest`, `ApiTest` (the async dispatch) |
| 2.2 Concurrent API tests | The baseline's read plan run again at 100 / 500 / 1,000 users; a write plan where many users comment on one post at once and the comments are counted before and after | `blog-load.jmx`, `blog-writes.jmx`, `run-writes.ps1`, `ConcurrentWritesTest` | average 17.4 s → 5 ms and failures 21% → 0% at 1,000 users ([after-1000](Docs/perf/jmeter/after-1000/index.html)); 2,000 concurrent comments, none lost; `ConcurrentWritesTest`: 20 users × 10 comments → 200 saved, 10 editors on one version → 1 saved and 9 conflicts (409), 10 identical reviews → 1 stored |

#### Epic 3 · Concurrency and Thread Safety ([PDF](Docs/explained/epic-3-concurrency-and-thread-safety.pdf))

| Story | What was done | Where | Evidence |
|---|---|---|---|
| 3.1 Thread-safe data structures | The shared post and comment caches are Caffeine maps (built on `ConcurrentHashMap`); `@Cacheable(sync = true)` makes the computation of a missing entry atomic per key, so one thread queries and the others for the same key wait for its result. Shared state that already existed is reused, not rebuilt: `ConcurrentHashMap` + `AtomicLong` security counters, `ConcurrentHashMap` + `ConcurrentLinkedDeque` login windows, the session registry (Phase IV); `MetricsReporter` is `synchronized`. Concurrent edits stay safe with optimistic locking (`@Version`) | `CacheConfig`, `PostService`, `CommentService`, `aop/SecurityEventAspect`, `security/monitor/LoginAttemptService`, `security/token/ActiveSessionRegistry` | `ThreadSafetyTest`: 32 threads miss the same post page, and the same comment page, at once (start gate: `CountDownLatch`), each test repeated 5 times → one database computation, the same complete page for all; `ConcurrentWritesTest` |
| 3.2 Thread pool tuning | 8 saturation runs (1,000 users, no pause), one setting changed at a time: Tomcat threads 50 / 200 / 400, connections 10 / 20 / 40, virtual threads, a repeat; CPU and memory sampled for each. Chosen: 200 threads and 20 connections; analytics pool 5 / 5 (one thread per parallel query), async web 8 / 16 | `application.properties` (`server.tomcat.threads.max`, `spring.datasource.hikari.maximum-pool-size`, `app.async.*`) | the table in [Thread pool tuning](#thread-pool-tuning-story-32): 2,568 requests / s, 0% failed, lowest CPU |

#### Epic 4 · Data and Algorithmic Optimization ([PDF](Docs/explained/epic-4-data-and-algorithmic-optimization.pdf))

| Story | What was done | Where | Evidence |
|---|---|---|---|
| 4.1 Faster retrieval and sorting | **Caching** (B3, B4): post list, summaries, search, comment pages and statistics cached 30–60 s, emptied by the writes that change them, `sync = true` on every hot cache. **Counting**: posts by status in one `GROUP BY`, review count and average in one query (B1, B2). **Sorting**: the security report's top 5 endpoints and users picked with a min-heap of 5 (`TopK`, O(n log k)) instead of sorting every counter. **Searching**: post moderation matches whole words, with an `indexOf` scan below 100 banned words and a `HashSet` walk from 100 (the measured break-even) | `CacheConfig`, `PostService`, `CommentService`, `PostRepository`, `ReviewRepository`, `util/TopK`, `aop/SecurityEventAspect`, `service/ContentModerator` | `CacheTest`, `QueryOptimizationTest`, `AlgorithmTest` (top-k equals a full sort; the scan and the walk agree); post list 2.2 s → 4 ms, statistics 4.1 s → 5 ms at 100 users |
| 4.2 Measure the gains | Before / after benchmarks on the same JVM and input (median of repeated runs), opt-in so the normal test run stays fast | `AlgorithmBenchmarkTest`, `StatsBenchmarkTest` (`-Dbenchmark=true`) | top 5 of 100,000 counters 35.8 → 0.87 ms (41×), of 1,000: 0.73 → 0.45 ms; moderation with 1,000 words 242.7 → 37.9 ms (6.4×), with 3 words the same; statistics 634 → 289 ms (2.2×); [final report](Docs/perf/final-report.html), section 7: each criterion with its evidence, before / after tables and charts, findings |

#### Epic 5 · Metrics Collection and Reporting ([PDF](Docs/explained/epic-5-metrics-collection-and-reporting.pdf))

| Story | What was done | Where | Evidence |
|---|---|---|---|
| 5.1 Runtime metrics | Actuator + Micrometer: request percentiles (p50 / p90 / p95 / p99), thread pools (`executor.*`), connection pool (`hikaricp.*`), caches, JVM; `/actuator/health` public, the rest ADMIN only. A timer per service and repository method (`blog.method.duration`); one summary line per minute in `logs/metrics.log`; the access log written off the request thread (`AsyncAppender`, console logging had cost 26% of the CPU) | `aop/PerformanceAspect`, `aop/MetricsReporter`, `logback-spring.xml`, `management.*` in `application.properties` | `ActuatorTest`; the [profiling workflow](#profiling-workflow) below |
| 5.2 Tangible evidence | Before / after at every load level, VisualVM before / after, thread pool tuning, concurrent writes, algorithm benchmarks and the methodology in one report; a Postman collection for the hot endpoints with time limits; the full test suite green | `Docs/perf`, `postman/blog-platform-V-performance.postman_collection.json` | [`final-report.html`](Docs/perf/final-report.html); `./mvnw test`: 240 tests, 238 run green, 2 opt-in benchmarks skipped |

### Results (same load, data, machine and JVM; 1–2 s pause per user between requests)

| Users | Requests / s before → after | Average before → after | p90 before → after | Failed before → after | MySQL CPU before → after |
|---:|---|---|---|---|---|
| 100 | 25.7 → **53.1** | 1.6 s → **6 ms** | 5.2 s → **6 ms** | 0% → 0% | 56% → **0.3%** |
| 500 | 28.6 → **266.4** | 12.0 s → **4 ms** | 24.5 s → **4 ms** | 4.5% → **0%** | 62% → **1.3%** |
| 1,000 | 40.6 → **530.6** | 17.4 s → **5 ms** | 30 s → **10 ms** | 21% → **0%** | 64% → **2.7%** |

The baseline's bottleneck: heavy queries kept MySQL busy and every request queued for one of 10 database connections
(190 of 200 request threads waiting). After Phase V no request thread waits for a connection; with the users' pauses,
the throughput now follows the load. Without pauses (saturation), the optimized app serves about **2,400–2,600 requests
per second** (baseline: ~40). Algorithms (median, same JVM): statistics 634 → 289 ms (parallel queries); the
security report's top 5 of 100,000 counters 35.8 → 0.9 ms, of 1,000 counters 0.7 → 0.5 ms (min-heap instead of a
full sort); post moderation with 1,000 banned words 243 → 38 ms, and the same speed with the real 3 words (whole words
now, so "scampi" is no longer refused).

### Bottlenecks found and how they were fixed

| # | Bottleneck (baseline report) | Fix | Where |
|---|---|---|---|
| B1 | 10 database connections for 200 request threads; MySQL CPU at 56–64% | caches in front of the heavy reads, 20 connections (measured), counts merged into fewer queries | `CacheConfig`, `PostService`, `CommentService`, `application.properties` |
| B2 | `/api/stats`: 8 queries one after another on the request thread | 5 queries in parallel on the analytics pool, async controller, 30 s cache with `sync = true` | `StatsService`, `StatsController`, `AsyncConfig` |
| B3 | popular posts: every request recomputed an expired entry at once (cache stampede) | `@Cacheable(sync = true)` on every hot cache: one request computes, the others wait | `PostService`, `CommentService` |
| B4 | post list, summaries, search and comment pages never cached | short-lived caches (30–60 s) emptied by the writes that change them | `CacheConfig`, `PostService`, `CommentService` |
| – | console logging used 26% of the app's CPU under load | access log written by an `AsyncAppender` off the request thread | `logback-spring.xml` |

### Thread pool tuning (story 3.2)

Saturation runs (1,000 users, no pause, 300 s), one setting changed at a time:

| Tomcat threads | DB connections | Requests / s | Average | p99 | Failed | Machine CPU |
|---|---:|---:|---:|---:|---:|---:|
| 200 | 10 | 2,341 | 330 ms | 2,266 ms | 0.95% | 78% |
| **200** | **20** | **2,568** (repeat: 2,379) | **314 ms** | **1,397 ms** | **0%** | **68%** |
| 200 | 40 | 2,033 | 382 ms | 1,297 ms | 0% | 84% |
| 50 | 20 | 2,118 | 356 ms | 728 ms | 0% | 79% |
| 400 | 20 | 2,078 | 355 ms | 1,960 ms | 1.17% | 87% |
| virtual threads | 20 | 1,823 | 446 ms | 2,958 ms | 0% | 91% |

**Chosen: 200 Tomcat threads (the default) and 20 connections** (`server.tomcat.threads.max`,
`spring.datasource.hikari.maximum-pool-size`): the most requests per second, no failures, the lowest CPU. More
connections only make queries compete for MySQL's CPU; more threads add memory and context switches.

The statistics pools (`app.async.*`): analytics 5 / 5 threads, exactly the 5 parallel queries, each holding one of
the 20 connections; async web 8 / 16. Full queues make the caller run the task (`CallerRunsPolicy`): it slows down,
nothing is lost.

### Profiling workflow

1. **Data.** `blog_db` holds about 100k posts, 400k comments and 200k reviews (two seed sets with a fixed random
   seed); users `perfuser1` … `perfuser1000` share the password `password123` (local test data only).
2. **Start the app with JMX** (local only), so VisualVM can show CPU as well as memory and threads:
   ```powershell
   java "-Dcom.sun.management.jmxremote.port=9010" "-Dcom.sun.management.jmxremote.rmi.port=9010" "-Dcom.sun.management.jmxremote.host=127.0.0.1" "-Djava.rmi.server.hostname=127.0.0.1" "-Dcom.sun.management.jmxremote.authenticate=false" "-Dcom.sun.management.jmxremote.ssl=false" -jar target\blog-0.0.1-SNAPSHOT.jar
   ```
   In IntelliJ, put the same `-D...` options in the run configuration's VM options and turn off "launch optimization"
   (`-XX:TieredStopAtLevel=1` makes the app slower than in production).
3. **VisualVM** (2.2.1, needs JDK 8–25): *File → Add JMX Connection* `localhost:9010`, then the **Monitor** (CPU, heap,
   classes, threads), **Threads** (states over time) and **Sampler** (CPU per method; use it, not the Profiler, which
   slows the app down) tabs.
4. **Load** with JMeter 5.6.3 (command-line mode, never the GUI for load):
   ```powershell
   .\Docs\perf\run-load.ps1 -Users 1000 -RampUp 120 -Duration 300 -Port 8080 -Name my-run
   ```
   It writes `target\perf-results\my-run.jtl`, the log and JMeter's HTML dashboard (`my-run-report\index.html`), and
   never overwrites an earlier run.
5. **While it runs:** `.\Docs\perf\sample-resources.ps1 -AppPid <pid> -Out target\perf-results\my-run-resources.csv`
   records the CPU of the app, MySQL and the machine, heap and threads every ~6 s; `jcmd <pid> Thread.print` shows what
   every request thread is doing (waiting in `HikariPool.getConnection` = the connection pool is the bottleneck).
6. **Metrics:** `GET /actuator/metrics/http.server.requests` (percentiles), `executor.*` (the thread pools),
   `hikaricp.connections.*`, `cache.gets`, `blog.method.duration`; one summary line per minute in `logs/metrics.log`.
7. **Writes:** `.\Docs\perf\run-writes.ps1 -Users 200 -Comments 10 -Port 8080` — many users comment on one post at once;
   it counts the comments before and after (no comment may be lost).
8. **Benchmarks:** `./mvnw test -Dtest=AlgorithmBenchmarkTest -Dbenchmark=true` (old vs new algorithms) and
   `./mvnw test -Dtest=StatsBenchmarkTest -Dbenchmark=true -Dspring.datasource.url=jdbc:mysql://localhost:3306/blog_db`.

---

## 8. Testing

```bash
./mvnw test
```
This runs **240 tests** (2 opt-in benchmarks are skipped unless `-Dbenchmark=true`): integration tests against the real MySQL
database `blog_test` with real signed JWTs, plus fast unit tests. MySQL must be running and `DB_PASSWORD` set.

| Test class | What it checks |
|---|---|
| `SecurityConfigTest` | public vs protected URLs, JSON 401 / 403, stateless (no session), the login check (BCrypt, same error for unknown user and wrong password), app runs without Google keys |
| `JwtAuthTest` | sign-up, login, token header and claims, expired / changed / foreign-secret / unsigned / foreign-issuer / garbage tokens → 401 |
| `RbacTest` | every role and ownership rule, roles from the token, `authorId` refused, role changes |
| `CorsTest` | allowed origin, unknown origin 403, methods / headers, no CSRF token needed for the API |
| `CsrfTest` | the /csrf-demo form: with its token it saves (303); without a token, a made-up one or another session's → 403; notes shown escaped; the API stays stateless |
| `GoogleUserTest`, `GoogleLoginTest` | Google user rules (new / known email, username, no password), the redirect to Google, the success / failure handler, frontend redirect |
| `TokenStoreTest`, `TokenRevocationTest` | blacklist cache and session maps (unit), logout, revoke on role / password / delete, admin sessions and forced logout |
| `LoginAttemptServiceTest`, `BruteForceTest` | the sliding window with a movable clock, 429 + `Retry-After` over HTTP, another IP not blocked |
| `SecurityEventAspectTest`, `SecurityEventsTest` | the top 5 lists, endpoint grouping, suspects, exact log lines, log injection, the admin report |
| `OpenApiTest` | bearer scheme, public endpoints without lock, each endpoint's `@PreAuthorize` in the docs |
| `RoleSchemaTest`, `PasswordHashingTest`, `AdminAccountInitializerTest` | roles table and its startup insert, BCrypt, the first admin account |
| `ApiTest` | every endpoint's behaviour (status codes, JSON shape, paging, strict validation) as a logged-in user |
| `RepositoryTest`, `TransactionTest`, `QueryOptimizationTest`, `CacheTest`, `SoftDeleteTest`, `CustomValidatorsTest` | the Phase III data layer: queries, transactions, N+1 guard, caching, soft delete, custom validators |
| `StatsTest` (Phase V) | statistics counts, 5 queries on the analytics pool, the 30 s dashboard cache, the async endpoint |
| `ThreadSafetyTest` (Phase V) | 32 threads miss the same post page, and comment page, at once (each test 5 times): one database computation, the same complete page for all |
| `ConcurrentWritesTest` (Phase V) | 20 users × 10 comments at once → 200 saved; 10 editors on one version → 1 saved, 9 conflicts; 10 identical reviews → 1 stored |
| `AlgorithmTest`, `ActuatorTest` (Phase V) | top-k equals a full sort, whole-word moderation (both algorithms agree); health public, metrics ADMIN only |
| `AlgorithmBenchmarkTest`, `StatsBenchmarkTest` (Phase V, opt-in) | before/after timings, run with `-Dbenchmark=true` (see 7) |

---

## 9. Project structure

```
src/main/java/com/blogPlatform/III/blog
├── aop/             PerformanceAspect: times every service / repository call (log + Micrometer timer);
│                    MetricsReporter: one metrics line per minute; SecurityEventAspect: writes the security log
│                    around the methods where the events happen, counts them and builds the security report
├── config/          AsyncConfig + AsyncProperties (the thread pools), CacheConfig, ClockConfig, OpenApiConfig, PasswordConfig
├── controller/      REST endpoints, incl. AuthController and AdminSecurityController; CsrfDemoController (the /csrf-demo page)
├── dto/request/     what clients send (records + Bean Validation)
├── dto/response/    what the API returns (ApiResponse, TokenResponse, SecurityReport, ...)
├── entity/          User, Role, RoleName, AuthProvider, Post, Comment, Review, Tag
├── exception/       custom exceptions + GlobalExceptionHandler (incl. 401 / 403 / 429)
├── repository/      Spring Data JPA repositories
├── security/        SecurityConfig (the filter chain), SecurityErrorHandler, AuthUser,
│   │                Ownership (@PreAuthorize helpers), CorsConfig
│   ├── jwt/         JwtService, JwtAuthenticationFilter, JwtProperties, IssuedToken
│   ├── oauth2/      GoogleLoginHandler, OAuth2Properties
│   ├── token/       TokenBlacklist, ActiveSessionRegistry, ActiveSession, TokenDetails
│   └── monitor/     LoginAttemptService, AccessMonitorFilter
├── service/         business rules, @Transactional, @Cacheable; AuthService (login, tokens, logout)
├── specification/   JPA Specifications for the post filters
├── util/            startup helpers: SoftDeleteSchemaInitializer, FullTextIndexInitializer,
│                    MySqlFunctionContributor, AdminAccountInitializer; TopK (Phase V: min-heap top k)
└── validation/      custom constraints: @ValidPageable, @ValidCursor, @Username, @TagName
src/main/resources
├── application.properties          app.jwt.*, app.admin.*, app.cors.*, app.security.login.*
├── application-google.properties   the Google client (profile "google")
├── data.sql                        the three roles, inserted at startup when missing
├── static/index.html               the root page = sign-in page (form, Google button, welcome)
└── logback-spring.xml              logs/security.log, logs/access.log (async), logs/metrics.log (daily, 30 days kept)
Docs/perf                           Phase V: HTML reports, JMeter dashboards (jmeter/), JMeter plans, scripts
Docs/explained                      Phase V: one PDF per epic (what, where, how, why, with diagrams)
postman/                            Postman collections: Phase IV API, Phase V baseline and performance checks
```

## 10. More documentation

| Document | Content |
|---|---|
| [`phases.md`](phases.md) | the ten phases of Phase V, one per user story, with their tasks |
| [`Docs/explained`](Docs/explained/README.md) | one PDF per epic of the brief: what was built, where it is in the code, how it works and why, with diagrams, reviewer questions and a glossary |
| [`Docs/perf`](Docs/perf) | baseline and final performance reports (HTML), JMeter dashboards (HTML), JMeter plans and scripts |
| [`Docs/erd.png`](Docs/erd.png) | the database: users, roles, user_roles, posts, tags, comments, reviews |

---

## 11. Commits and history

### Commit message convention

Commits follow [Conventional Commits](https://www.conventionalcommits.org/):

```
type(scope): short description in the imperative, lower case, no period

Body: what changed and why, wrapped at 72 characters. Measured numbers,
trade-offs and the tests that cover the change go here.
```

| Type | Used for |
|---|---|
| `feat` | a new feature or endpoint |
| `fix` | a bug fix |
| `perf` | a change that makes something faster without changing behaviour |
| `refactor` | code restructured, same behaviour |
| `test` | tests only |
| `docs` | documentation, reports |
| `build` / `chore` | dependencies, build files, housekeeping |

The scope names the area: `async`, `notification`, `activity`, `cache`, `moderation`, `metrics`, `perf`, `auth`, ...

### Phase V commits

Each commit compiles and passes the tests on its own:

| # | Commit | Contains |
|---|---|---|
| 1 | `feat(async): run statistics queries in parallel on bounded pools` | `AsyncConfig` (3 pools), `StatsService` (5 parallel queries, timeout, 30 s cache), async `StatsController`, merged count queries, Tomcat / connection pool sizes, `StatsTest`, `StatsBenchmarkTest` |
| 2 | `feat(notification): notify post authors asynchronously after commit` | events, `NotificationService` (`@Async` after commit), `NotificationInbox`, channels, `GET/DELETE /api/notifications`, `NotificationTest`, `ConcurrentWritesTest` |
| 3 | `feat(activity): lock-free view counter and top-k trending posts` | `PostViewCounter` (`ConcurrentHashMap` + `LongAdder`, batched writes), `TrendingService`, `TopK`, `/api/posts/trending`, `/api/posts/{id}/views`, `ThreadSafetyTest` |
| 4 | `perf(cache): cache hot list reads and prevent cache stampedes` | 4 new caches (post list, summaries, search, comment pages), `sync = true` on every hot cache, the evictions, `CacheTest` |
| 5 | `perf(moderation): whole-word matching, algorithm picked by list size` | adaptive `ContentModerator`, moderated comments, `AlgorithmTest`, `AlgorithmBenchmarkTest` |
| 6 | `feat(metrics): expose Actuator metrics and write a metrics log` | Actuator + Micrometer, method timers, `MetricsReporter`, async access log, `ActuatorTest` |
| 7 | `docs(perf): add load-test plans, HTML reports and Phase V docs` | JMeter plans and scripts, HTML reports and dashboards, Postman collections, README, `phases.md`, `Docs/explained` |
| 8 | `refactor(perf): keep Phase V to the bottlenecks and the brief's stories` | removes the extra features of commits 2, 3 and 5 (notifications, trending posts, the view counter, comment moderation); `TopK` now picks the security report's top 5, the faster moderator checks posts only; `ThreadSafetyTest` on the shared caches; reports, Postman and the epic PDFs updated |

Earlier phases: Phase III (data access) and Phase IV (security) are in the history below these commits
(`git log --oneline`).
