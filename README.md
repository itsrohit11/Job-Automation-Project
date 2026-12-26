# Job Automation Platform

A personal job-search assistant that runs on your own computer. It reads the public career pages of the companies you choose, keeps the jobs that match your filters, removes duplicates and, if you add a Claude API key, scores each job against your profile and explains why.

It never applies anywhere by itself. Resume tailoring, approval and assisted applying are planned; see [What works today](#what-works-today).

**Stack:** Angular 22, Java 21, Spring Boot 4 microservices, MySQL 8.4, RabbitMQ 4, Claude API, Docker Compose.

- [What works today](#what-works-today)
- [1. Install the prerequisites](#1-install-the-prerequisites)
- [2. Set up and run (Windows)](#2-set-up-and-run-windows)
- [3. Set up and run (Linux or macOS)](#3-set-up-and-run-linux-or-macos)
- [4. Use the app](#4-use-the-app)
- [5. Switch on AI scoring (optional)](#5-switch-on-ai-scoring-optional)
- [6. Everyday commands](#6-everyday-commands)
- [7. Run the tests](#7-run-the-tests)
- [Troubleshooting](#troubleshooting)
- [Project structure](#project-structure)
- [Security and private data](#security-and-private-data)

## What works today

| Feature | State |
|---|---|
| Sign-in, profile, skills, job preferences, master resume (JSON import and versions) | Works |
| Job discovery from Greenhouse, Lever and Workday career pages | Works |
| Automatic runs, 09:00 and 18:00 India time by default | Works while the app is running |
| AI scoring and recommendations | Works against a fake Claude server; **not yet tried with a real API key** |
| Company reviews, tailored resumes and cover letters, approval, applying, tracking, e-mail | Not built yet |

LinkedIn, Naukri, Indeed and Glassdoor are not read, because they do not offer an open API for this.

## 1. Install the prerequisites

| Tool | Version | Check with |
|---|---|---|
| [Docker Desktop](https://www.docker.com/products/docker-desktop/) (WSL 2 on Windows) | current | `docker info` |
| [JDK](https://adoptium.net/) with `JAVA_HOME` set | 21 | `java -version` |
| [Maven](https://maven.apache.org/download.cgi) | 3.9 or newer | `mvn -v` |
| [Node.js](https://nodejs.org/) | 22.22.3+ or 24.15+ | `node -v` |
| [Git](https://git-scm.com/) | any | `git --version` |

You need about 2.2 GB of free memory for the app, and an internet connection. These ports must be free: 3306, 4200, 5672, 8080, 8081, 8082, 8084, 8090, 8761 and 15672 (8099 too for the full tests).

## 2. Set up and run (Windows)

```powershell
git clone <repository-url> job-automation
cd job-automation
.\ja start
```

The first start takes several minutes. It:

1. starts Docker Desktop if it is not running;
2. creates `.env` with random passwords and **shows your sign-in password once**, then waits for a key press;
3. builds the services;
4. starts MySQL and RabbitMQ;
5. starts the Java services, each in its own window (leave them open);
6. builds the screens and opens <http://localhost:4200>.

Sign in as `admin` with the password it showed. The password is also in `.env`, after `APP_ADMIN_PASSWORD=`.

<details>
<summary>The same steps by hand</summary>

```powershell
node scripts\generate-secrets.mjs
mvn -q install
.\scripts\start-infra.ps1
.\scripts\start-services.ps1 -SkipSkeleton
npm install --prefix frontend
npm run build --prefix frontend
node scripts\serve-ui.mjs
```

If PowerShell refuses to run the scripts, run this first in the same window: `Set-ExecutionPolicy -Scope Process Bypass`.
</details>

## 3. Set up and run (Linux or macOS)

```bash
git clone <repository-url> job-automation
cd job-automation
node scripts/generate-secrets.mjs              # creates .env and shows the sign-in password
mvn -q install                                 # builds the services and runs their tests
docker compose up -d                           # MySQL and RabbitMQ
docker compose ps                              # repeat until both say "healthy"
SKIP_SKELETON=1 bash scripts/start-services.sh
npm ci --prefix frontend
npm run build --prefix frontend
node scripts/serve-ui.mjs                      # http://localhost:4200, keep this window open
```

Wait about a minute after the services start before you sign in.

To stop: press Ctrl+C in the last window, then run `bash scripts/stop-services.sh` and `docker compose down`.

## 4. Use the app

Do steps 1 to 3 once. After that, only step 5 is daily.

1. **Tell it who you are.** Open *About you → User Profile* and fill in the tabs, then add your skills under *Technical Skills*. Only add skills you really have: the AI scoring counts a skill only if it is in your profile.
   If you have a master resume in JSON, use *User Profile → Master resume → Import from JSON…*. To see the expected format, press **Download current as JSON** there.
2. **Say what you want.** Open *About you → Job Preferences*. Switch on the roles you want, then add locations, work modes and anything to exclude. Press **Save preferences**.
   A job must mention at least one of the "skills a job should ask for". Leave that field empty to keep every job whose title matches.
3. **Choose companies.** Open *Find jobs → Company Watchlist*, press **Add a company** and paste its career-page address. Only companies on this list are searched. These kinds of address work:

   | System | Example |
   |---|---|
   | Greenhouse | `https://boards.greenhouse.io/stripe` |
   | Lever | `https://jobs.lever.co/paytm` |
   | Workday | `https://nvidia.wd5.myworkdayjobs.com/NVIDIAExternalCareerSite` |

   To add a starter list in one go, run `node scripts/add-companies.mjs` while the app is running. It also accepts your own file with one `Name | address` per line.
4. **Find jobs.** Press **Run discovery now** on the Dashboard. Later runs happen at the times in *Settings → Scheduler Configuration*. If the computer was off, the latest missed run starts when the app is running again, up to 12 hours late.
5. **Read the results.** *Find jobs → Job Discovery* lists every match; open one for the full description and the link to the company's own page, where you apply. With AI scoring on, *Recommendations* ranks the jobs:

   | Score | Meaning |
   |---|---|
   | 75 to 100 | Strong match |
   | 55 to 74 | Worth considering |
   | below 55 | Skip |

   *Shortlist* marks are kept in your browser only.
6. **Fewer jobs than expected?** Open *Settings → System Logs* and select a run. For each company it shows how many jobs were read, kept, and why the rest were left out.

## 5. Switch on AI scoring (optional)

Everything except scoring works without this. Claude API usage is paid.

1. Create a key at <https://platform.claude.com>.
2. Open `.env` and paste it after `ANTHROPIC_API_KEY=`, without quotes or spaces.
3. Restart: `.\ja stop`, then `.\ja start`.

`CLAUDE_MONTHLY_BUDGET_USD=10` is the most the app will spend in a month by its own estimate; when it would go over, it stops calling Claude. The bill in the Anthropic console is the authority. Job text, your skills, headline, summary and work history are sent to Claude. Your name, e-mail and phone number fields and employer names are not, so do not type contact details into the summary.

## 6. Everyday commands

| Command (Windows) | What it does |
|---|---|
| `.\ja start` | Starts everything and opens the app |
| `.\ja stop` | Stops everything; your data is kept |
| `.\ja status` | Shows which parts are running |
| `.\ja update` | After `git pull`: stops, rebuilds and starts again |

You can also double-click `ja.bat` for a menu.

| Address | What |
|---|---|
| <http://localhost:4200> | The app |
| <http://localhost:8761> | Eureka: which services are registered |
| <http://localhost:15672> | RabbitMQ console (user and password are in `.env`) |

Logs are in `logs/<service>/app.log` and `error.log`.

`docker compose down -v` **deletes all your data**. Use it only to start from zero.

## 7. Run the tests

```bash
mvn test                                        # 175 Java unit tests
npm test --prefix frontend -- --watch=false     # 90 Angular unit tests
```

These check the running system. Start it with the demo service first (`.\scripts\start-services.ps1`, or `bash scripts/start-services.sh`), and use a new installation, because they create and remove test data:

```bash
node scripts/verify-phase1.mjs    # 16 checks: infrastructure
node scripts/verify-phase2.mjs    # 24 checks: sign-in, profile, preferences
node scripts/verify-phase3.mjs    # 15 checks: real job boards, about 3 minutes
```

The AI, Workday, fake-board and browser checks are described in [docs/TESTING_GUIDE.md](docs/TESTING_GUIDE.md).

## Troubleshooting

| Problem | What to do |
|---|---|
| A service window closes at once, or the log says `Connection refused` | MySQL is not running. Start Docker Desktop, then run `.\ja stop` and `.\ja start` |
| Docker cannot use port 3306 | Set `DB_PORT=13306` in `.env` and start again |
| "Java 21 or newer is required" | Set `JAVA_HOME` to JDK 21 and open a new window |
| Errors (503) in the first minute | The services are still registering. Wait a minute and reload |
| The Dashboard says the AI service is not running | Normal without a key; see [section 5](#5-switch-on-ai-scoring-optional) |
| "The board answered HTTP 429" | The career site is limiting requests, which large Workday sites do. Try again later; the other companies are not affected |
| Sign-in fails | Use the password `.env` had at the first start; changing it there later has no effect. Five wrong tries lock the account for 15 minutes |
| No jobs found | See step 6 of [Use the app](#4-use-the-app) |

More in [docs/DEPLOYMENT_GUIDE.md](docs/DEPLOYMENT_GUIDE.md).

## Project structure

```
ja.bat                 start, stop, update, status (Windows)
docker-compose.yml     MySQL and RabbitMQ
.env.example           every setting, without real values
frontend/              Angular app
libs/                  shared Java code: events, logging, messaging, security, web
services/
  discovery-server       8761  service registry (Eureka)
  api-gateway            8080  the only entry point for the app
  user-profile-service   8081  sign-in, profile, preferences, master resume
  job-discovery-service  8082  watchlist, career-page readers, jobs
  ai-analysis-service    8084  scoring with Claude, budget
  scheduler-service      8090  daily runs
  skeleton-service       8099  demo service, used by the tests only
infra/                 database and queue setup
scripts/               start, stop, setup and check scripts
docs/                  architecture, API, database, decisions, status
```

Start with [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the design and [docs/DEVELOPMENT_STATUS.md](docs/DEVELOPMENT_STATUS.md) for test results and known limits.

## Security and private data

- `.env` holds all passwords and your API key. `master-resume*.json` holds personal data. Git ignores both; never commit or share them.
- The app listens on your own computer only (`127.0.0.1`). It is made for one user and is not ready to be put on the internet.
