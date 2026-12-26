# DEPLOYMENT GUIDE (local Windows machine) — through Phase 3

Tested in the AI workspace on Linux; the PowerShell steps are written for Windows but have **not yet been executed** (see `DEVELOPMENT_STATUS.md`). Expect small fixes on the first Windows run and paste any error.

## 1. Prerequisites

| Tool | Version used in testing | Check |
|---|---|---|
| Windows 11 (or 10 22H2+), virtualisation enabled | — | `systeminfo` |
| Docker Desktop (WSL 2 backend) | Docker 29.9.2 | `docker version` |
| JDK 21 (Temurin) with `JAVA_HOME` | 21.0.12 | `java -version` |
| Maven 3.9+ | 3.9.11 | `mvn -v` |
| Node.js 22.22.3+ or 24.15+ | 22.23.4 | `node -v` |
| Git (optional) | — | `git --version` |

RAM: your laptop has 8 GB (decision D-13). The Phase 3 backend (Eureka, gateway, user-profile, job-discovery, scheduler + MySQL + RabbitMQ) needs about **1.9 GB**, or 2.2 GB with the skeleton demo service (measured, see below), and fits. The full 12-service system will not fit at once on 8 GB; see "Working on an 8 GB laptop".

## 2. First-time setup

```powershell
cd "A:\Self Projects\Job Automation"
node scripts\generate-secrets.mjs   # creates .env with strong random secrets; PRINTS YOUR SIGN-IN PASSWORD ONCE
mvn -q install                      # compiles everything and runs the 125 Java unit tests
cd frontend; npm install; cd ..     # Angular + Angular Material
```

`generate-secrets.mjs` copies `.env.example` to `.env` and replaces every `change-me` value with a random one. It is safe to run again: values you already set are **never** changed (changing a database password in `.env` without recreating the data volume would lock the services out), and keys that a newer version needs (such as `JWT_SECRET` since Phase 2) are added. If you prefer to do it by hand, `Copy-Item .env.example .env` and edit every `change-me`, but the generator is simpler.

`.env` holds the database and broker passwords (one MySQL user per service), the login-token secret `JWT_SECRET` and the first sign-in account (`APP_ADMIN_USERNAME`, `APP_ADMIN_PASSWORD`). It is git-ignored. **Never share or commit it.** Write the printed admin password into your password manager; it is also in `.env`.

The first sign-in account is created **once**, the first time user-profile-service starts. Editing `APP_ADMIN_PASSWORD` in `.env` afterwards does not change the stored password (decision D-24).

## 3. Start

```powershell
.\scripts\start-infra.ps1      # MySQL 8.4 + RabbitMQ 4 + topology import; waits until healthy
.\scripts\start-services.ps1   # Eureka -> user-profile -> job-discovery -> scheduler -> ai-analysis (only if ANTHROPIC_API_KEY is filled in) -> skeleton -> API gateway   (-SkipAI, -SkipSkeleton)
                               #   add -SkipSkeleton to save about 320 MB (verify-phase1.mjs needs the skeleton)
node scripts\verify-phase1.mjs # 16 checks, prints PASS/FAIL
node scripts\verify-phase2.mjs # 24 checks (needs an EMPTY profile, see TESTING_GUIDE.md)
node scripts\verify-phase3.mjs # 15 checks against REAL job boards; needs internet, about 3 minutes (see TESTING_GUIDE.md)
cd frontend; npm start         # http://localhost:4200  -> sign in with the admin user from .env
```

The Bash equivalents (`scripts/start-services.sh`, `SKIP_SKELETON=1`) are what ran in the AI workspace. Wait for "All services are up", then about a minute for Eureka before the first request through the gateway; a `503` right after a start only means the registry has not caught up.

| URL | What |
|---|---|
| http://localhost:4200 | Angular app (dev server; proxies `/api` and `/actuator` to the gateway). **Sign in first** |
| http://localhost:8080/actuator/health | API gateway |
| http://localhost:8761 | Eureka dashboard |
| http://localhost:15672 | RabbitMQ console (user/password from `.env`) |
| http://localhost:8081/actuator/health | User-profile service (direct; its API still needs a token) |
| http://localhost:8082/actuator/health | Job-discovery service (direct; its API needs a token) |
| http://localhost:8090/actuator/health | Scheduler service (direct; its API needs a token) |
| http://localhost:8099/actuator/health | Skeleton service (direct) |

Everything listens on 127.0.0.1 only. Services started with `BIND_ADDRESS=0.0.0.0` (needed later inside containers) become reachable from your network. Authentication exists since Phase 2, but still do that only on purpose.

**Loading your real data (once):** open *User Profile → Master resume → Import from JSON…*. The JSON file has the structure of `GET /api/v1/master-resume` (see `API_DOCUMENTATION.md`). Keep that file out of git (`master-resume*.json` is ignored) and out of shared folders.

**Finding jobs (Phase 3):**
1. *Job Preferences*: enable the roles you want and fill **"Skills a job should ask for"**. A job is kept only if its text mentions **at least one** of them; leave the field empty to keep every job with a matching title. Locations, work modes, excluded companies / titles / keywords and "posted within (days)" are applied too. Salary, experience years, company size, industry and employment type are **not** applied yet.
2. *Company Watchlist* → **Add company**: paste the careers-page address of a company that uses Greenhouse or Lever (for example `boards.greenhouse.io/<name>` or `jobs.lever.co/<name>`). The board is checked on the spot. The app only looks at companies on this list.
3. *Job Discovery* → **Run discovery now**, or leave it to the *Scheduler Configuration* (default **09:00 and 18:00 IST**). If the laptop was off or asleep, the most recent missed run happens when the app is back, as long as that slot is less than 12 hours old (you can change this in the schedule).
4. *System Logs* shows every run and, for each company, how many jobs were read, kept and **why the others were left out**.

### Working on an 8 GB laptop

Measured on Linux with the shipped settings. Phase 1 figures were taken warmed up and idle; the Phase 2 figures were taken right after the whole test series, so they are close to a worst case:

| Part | Phase 1 | Phase 2 | Phase 3 (resident memory, right after the full test series) |
|---|---|---|---|
| Eureka JVM | 213 MB | 227 MB | 229 MB |
| API gateway JVM | 218 MB | 241 MB | 246 MB |
| user-profile-service JVM | — | 345 MB | 346 MB |
| **job-discovery-service JVM** | — | — | 319 MB |
| **scheduler-service JVM** | — | — | 345 MB |
| skeleton-service JVM (demo only) | 302 MB | 321 MB | 315 MB |
| MySQL 8.4 container (tuned: performance_schema off, 128 MB buffer pool) | about 190 MB | 240 MB | 271 MB |
| RabbitMQ 4 container | about 150 MB | 152 MB | 153 MB |
| **Backend total** | **about 1.1 GB** | **about 1.5 GB** | **about 2.2 GB (1.9 GB without the skeleton)** |

The skeleton service only proves the platform (decision I-06): `verify-phase1.mjs` needs it, the profile screens do not.

On Windows add the Docker Desktop / WSL 2 virtual machine, Windows itself, your browser and IDE. Practical advice:

1. **Cap the WSL 2 VM.** Create `%UserProfile%\.wslconfig` (standard WSL 2 settings, not yet tested on your machine):
   ```ini
   [wsl2]
   memory=2GB
   processors=2
   swap=2GB
   [experimental]
   autoMemoryReclaim=gradual
   sparseVhd=true
   ```
   then `wsl --shutdown` and restart Docker Desktop. MySQL and RabbitMQ need well under 1 GB.
2. Run the Java services **natively** (as the start scripts do), not in containers: no extra VM memory.
3. Each additional Spring service costs roughly 215–350 MB (measured: gateway 246 MB, user-profile 346 MB, job-discovery 319 MB, scheduler 345 MB, ai-analysis 320 MB). Start only the services you are working on; later phases will get "profiles" for that.
4. Close the Angular dev server (`npm start`) when you are not working on the UI, and keep the browser tab count low. A production build (`npm run build`) needs no dev server but the gateway does not serve it yet.
5. Make sure the Windows page file is system-managed.

Projection (estimate from the measurements above, not measured for the full system): all 10 business services + gateway + Eureka would need about 3.2 GB of JVM memory plus about 0.4 GB for MySQL and RabbitMQ, i.e. about 3.6 GB, plus Chromium (about 0.4 GB) while applying for jobs. That is too much to run alongside Windows, an IDE and a browser on 8 GB, hence decision D-21.

## 4. Stop

```powershell
.\scripts\stop-services.ps1
docker compose down            # keeps data;  docker compose down -v  also WIPES all databases and queues
```

## 5. Configuration reference

| Variable | Default | Meaning |
|---|---|---|
| `MYSQL_ROOT_PASSWORD`, `DB_PASSWORD_<SERVICE>` | none (required) | root and per-service database passwords |
| `JWT_SECRET` | none (required) | signs and verifies login tokens; **32+ characters**; the gateway and services refuse to start with the `change-me` placeholder or a short value |
| `APP_ADMIN_USERNAME`, `APP_ADMIN_PASSWORD` | `admin` / none (required on the first start) | the single sign-in account, created once; password **12+ characters**, placeholder refused |
| `app.auth.*` (application.yml) | refresh 7 days, lock after 5 failures for 15 min, BCrypt 12 | sign-in policy; access-token lifetime is `app.security.jwt.access-ttl` (30 min) |
| `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | none (required) | broker login |
| `EUREKA_URL` | `http://localhost:8761/eureka` | registry address for services |
| `LOG_DIR` | `./logs` | log folder (one sub-folder per service) |
| `LOG_LEVEL_ROOT` | `INFO` | root log level |
| `LOG_MAX_FILE_SIZE` / `LOG_MAX_HISTORY` / `LOG_TOTAL_SIZE_CAP` | `50MB` / `14` days / `1GB` | rotation limits per log family |
| `BIND_ADDRESS` | `127.0.0.1` | network interface the services listen on |
| `USER_PROFILE_URL` | `http://localhost:8081` | where job-discovery and the scheduler find user-profile-service (internal endpoints) |
| `app.discovery.*` (job-discovery application.yml) | detail-delay 250 ms, max-details-per-company 150 | pause between two description requests to one board; descriptions read per company and run (the rest are left for the next run and the run says so) |
| `app.sources.*` | connect 5 s, read 30 s, 25 MB | limits for reading a job board |
| `app.scheduler.*` (scheduler application.yml) | tick 30 s, response-timeout 45 m, on-time-window 5 m | how often due slots are looked for; when a request without an answer is closed as `TIMED_OUT`; how late a slot may be to still count as `SCHEDULED` instead of `CATCHUP` |
| `ANTHROPIC_API_KEY` | **blank** (you fill it in `.env`) | Claude API key, only for ai-analysis-service. Blank → the start script skips the service (or, started by hand, it exits with a message). Placeholders and short values are refused. Never put it anywhere but `.env` |
| `CLAUDE_MONTHLY_BUDGET_USD` | `10` | hard monthly cap (UTC month); calls that could exceed it are not made |
| `CLAUDE_MODEL` | `claude-haiku-5-5` | model used for analysis |
| `CLAUDE_INPUT_USD_PER_MTOK`, `CLAUDE_OUTPUT_USD_PER_MTOK` | Haiku 5.5 prices (0.10 / 0.50) | used for the ledger estimate; update them when the model or its price changes |
| `ANTHROPIC_BASE_URL`, `ANTHROPIC_API_VERSION` | `https://api.anthropic.com`, `2023-06-01` | endpoint and version header; the base URL is overridden only by the fake-API test |
| `USER_PROFILE_URL`, `JOB_DISCOVERY_URL` | localhost 8081 / 8082 | where ai-analysis finds the other services (internal endpoints) |
| `app.ai.*` (ai-analysis application.yml) | max output 1800 tokens, description cut at 12,000 characters, thresholds 75 / 55, worker poll and retry settings | tuning; `APP_AI_RETRYBACKOFF`, `APP_AI_POLLINTERVAL`, `APP_AI_AUTHPAUSE` shorten the waits for tests |
| `SKIP_AI` / `-SkipAI` | off | start scripts: do not start ai-analysis-service (saves about 320 MB) |
| `APP_SOURCES_GREENHOUSE_BASE`, `APP_SOURCES_LEVER_BASE`, `APP_SOURCES_LEVER_EU_BASE`, `APP_DISCOVERY_DETAIL_DELAY` | real boards, 250 ms | **test mode only:** point job-discovery at a fake board server (`verify-phase3-scenarios.mjs`). Leave unset in normal use |

Passwords are changed only by recreating the data volume (`docker compose down -v`), because MySQL users are created once on first start.

## 6. Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| `docker compose up` says a variable is not set | `.env` is missing a value; compare with `.env.example` |
| MySQL never becomes healthy | `docker logs ja-mysql`. After changing a `DB_PASSWORD_*` in `.env`, run `docker compose down -v` and start again |
| RabbitMQ healthy but queues missing | `docker logs ja-rabbitmq-init`. Re-run it: `docker start -a ja-rabbitmq-init` (safe to repeat) |
| Pulling an image fails with "429 Too Many Requests" | Docker Hub anonymous rate limit; wait a few minutes or `docker login` |
| A service exits at start with "Could not resolve placeholder 'DB_PASSWORD'" or `'JWT_SECRET'` | The service was started without the environment; use `start-services.ps1` (it passes the right secrets to each service) |
| user-profile-service stops with "JWT_SECRET ... placeholder" / "at least 32" or "APP_ADMIN_PASSWORD ... 12" | Run `node scripts\generate-secrets.mjs` (it replaces placeholders), then start again |
| Sign-in says "Invalid username or password" | Use the username and password from `.env` **as they were on the first start**. After 5 wrong attempts the account is locked for 15 minutes (message `ACCOUNT_LOCKED`) |
| You are thrown back to the login page | The session ended (refresh token expired, used twice, or you signed out in another tab). Sign in again |
| Everything returns 401 after you changed `JWT_SECRET` | Restart **all** services so they share the new value, and sign in again |
| Forgot the admin password | There is no reset yet (D-24). Recreate `user_db`: `docker compose down -v` wipes **all** databases, so do it only before you hold data you care about; otherwise ask me for a reset script |
| Gateway returns 503 for `/api/v1/...` | The service is not UP in Eureka yet (up to ~35 s after start) or is down; check http://localhost:8761 |
| Dashboard shows "not reachable" | Gateway is not running on port 8080, or `npm start` was run before it; click Re-check |
| Port already in use | Another program uses 8080/8081/8082/8084/8090/8099/8761/3306/5672/15672; stop it or change the port |
| "There is no Greenhouse job board called …" when adding a company | The name is the last part of the company's own job-board address, not the company name. Open the company's careers page and copy the address of the page that lists the jobs; if it is not on `greenhouse.io` or `lever.co`, the app cannot read it yet |
| A run finds 0 new jobs | Open *System Logs* → the run: each company shows how many jobs were read and **why they were left out** (role, location, work mode, missing skill, too old …). The most common cause is "skills a job should ask for": a job must mention at least one |
| The Scheduler screen shows "Waiting for answer" for a long time | job-discovery-service is not running or not connected to RabbitMQ. After 45 minutes the run is closed as `TIMED_OUT`; check `logs\job-discovery-service\error.log` and the RabbitMQ console |
| A scheduled run did not happen at 09:00 / 18:00 | The laptop was asleep or the scheduler was stopped. The latest missed slot runs when the scheduler is back, but only if it is less than the schedule's "catch up" hours old (default 12) and was planned after you last saved the schedule |
| A company shows an error under *Company Watchlist* | The board was unreachable at the last check; stored jobs are never closed because of an outage. It is tried again on the next run |
| `verify-phase1.mjs` fails on log checks only | `LOG_DIR` differs between the scripts and the verifier; both default to `.\logs` |
| ai-analysis-service is not started by the script | `ANTHROPIC_API_KEY` in `.env` is blank (the script says so) or `-SkipAI`/`SKIP_AI` was given |
| ai-analysis-service stops with "ANTHROPIC_API_KEY ..." | The key is blank, a placeholder or too short. Paste the real key into `.env`, restart |
| *Recommendations* says the AI is paused | `GET /ai/status` shows why: 401/403 = key rejected, "credit balance" = top up at the Anthropic console, 429/529 = rate limit/overload (waits up to 5 minutes). Fix the cause; the worker retries by itself |
| Analyses stay "waiting" | The profile is empty (import your resume), or the monthly cap would be exceeded (*Recommendations* spend meter), or the key/pause above |
| Analysed jobs never reach the queues `resume.job-analysis-completed` etc. | The new queues are missing: run `docker start -a ja-rabbitmq-init` once. Events sent before that are rejected and retried from the outbox |
| `.sh` files fail inside the MySQL container | Line endings were converted to CRLF; `.gitattributes` forces LF — re-checkout, or run `git add --renormalize .` |
