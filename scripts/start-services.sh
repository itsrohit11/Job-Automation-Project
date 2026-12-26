#!/bin/bash
# Linux / macOS / WSL / Git Bash equivalent of start-services.ps1 (exercised by the verification runs).
# Starts Eureka, user-profile-service, job-discovery-service, scheduler-service, skeleton-service (unless SKIP_SKELETON=1),
# ai-analysis-service (only when ANTHROPIC_API_KEY is filled in .env, and not with SKIP_AI=1) and the API gateway.
# Logs go to $LOG_DIR/<service>/, console output to $LOG_DIR/run/<service>.out.  Stop: scripts/stop-services.sh
#
# Least privilege: .env is read into shell variables only (NOT exported), and each service is started
# with just the secrets it needs, so the gateway never sees database passwords and so on.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
[ -f .env ] || { echo ".env not found. Run: node scripts/generate-secrets.mjs" >&2; exit 1; }
# A value given on the command line (for example by a test) wins over the same key in .env.
for v in ANTHROPIC_API_KEY CLAUDE_MONTHLY_BUDGET_USD; do eval "_pre_$v=\${$v-__unset__}"; done
. ./.env
for v in ANTHROPIC_API_KEY CLAUDE_MONTHLY_BUDGET_USD; do eval "p=\$_pre_$v"; [ "$p" = "__unset__" ] || eval "$v=\$p"; done
LOG_DIR="${LOG_DIR:-$ROOT/logs}"
case "$LOG_DIR" in /*) ;; *) LOG_DIR="$ROOT/${LOG_DIR#./}" ;; esac
mkdir -p "$LOG_DIR/run"
EUREKA_URL="${EUREKA_URL:-http://localhost:8761/eureka}"
JVM_FLAGS="${JAVA_OPTS_LOCAL:--Xmx160m -Xss512k -XX:MaxMetaspaceSize=128m -XX:ReservedCodeCacheSize=48m -XX:TieredStopAtLevel=1 -XX:MaxDirectMemorySize=32m -XX:+UseSerialGC}"

jar() { local j="services/$1/target/$1-0.1.0-SNAPSHOT.jar"; [ -f "$j" ] || { echo "$j not found. Build first: mvn -q install" >&2; exit 1; }; echo "$j"; }

wait_up() { # name url timeout
  local end=$((SECONDS + ${3:-120}))
  while [ $SECONDS -lt $end ]; do
    curl -s -m 3 "$2" 2>/dev/null | grep -q '"status":"UP"' && { echo "$1 is UP"; return 0; }
    sleep 3
  done
  echo "$1 did not become healthy within ${3:-120}s; see $LOG_DIR" >&2; return 1
}

# start <service> [VAR=value ...]  -> the listed variables exist only in that one process
start() {
  local svc="$1"; shift
  env LOG_DIR="$LOG_DIR" EUREKA_URL="$EUREKA_URL" "$@" nohup java $JVM_FLAGS -jar "$(jar "$svc")" > "$LOG_DIR/run/$svc.out" 2>&1 &
  echo "started $svc (pid $!)"
}

start discovery-server
wait_up Eureka http://localhost:8761/actuator/health

start user-profile-service \
  DB_HOST="${DB_HOST:-localhost}" DB_PORT="${DB_PORT:-3306}" DB_PASSWORD="$DB_PASSWORD_USER" \
  JWT_SECRET="$JWT_SECRET" APP_ADMIN_USERNAME="${APP_ADMIN_USERNAME:-admin}" APP_ADMIN_PASSWORD="$APP_ADMIN_PASSWORD"

start job-discovery-service \
  DB_HOST="${DB_HOST:-localhost}" DB_PORT="${DB_PORT:-3306}" DB_PASSWORD="$DB_PASSWORD_JOB" \
  RABBIT_HOST="${RABBIT_HOST:-localhost}" RABBIT_PORT="${RABBIT_PORT:-5672}" RABBIT_USER="$RABBITMQ_USER" RABBIT_PASSWORD="$RABBITMQ_PASSWORD" \
  JWT_SECRET="$JWT_SECRET" USER_PROFILE_URL="${USER_PROFILE_URL:-http://localhost:8081}" \
  ${APP_SOURCES_GREENHOUSE_BASE:+APP_SOURCES_GREENHOUSE_BASE="$APP_SOURCES_GREENHOUSE_BASE"} \
  ${APP_SOURCES_LEVER_BASE:+APP_SOURCES_LEVER_BASE="$APP_SOURCES_LEVER_BASE"} \
  ${APP_SOURCES_LEVER_EU_BASE:+APP_SOURCES_LEVER_EU_BASE="$APP_SOURCES_LEVER_EU_BASE"} \
  ${APP_DISCOVERY_DETAIL_DELAY:+APP_DISCOVERY_DETAIL_DELAY="$APP_DISCOVERY_DETAIL_DELAY"}

start scheduler-service \
  DB_HOST="${DB_HOST:-localhost}" DB_PORT="${DB_PORT:-3306}" DB_PASSWORD="$DB_PASSWORD_SCHEDULER" \
  RABBIT_HOST="${RABBIT_HOST:-localhost}" RABBIT_PORT="${RABBIT_PORT:-5672}" RABBIT_USER="$RABBITMQ_USER" RABBIT_PASSWORD="$RABBITMQ_PASSWORD" \
  JWT_SECRET="$JWT_SECRET" USER_PROFILE_URL="${USER_PROFILE_URL:-http://localhost:8081}"

# The walking skeleton only proves the platform (verify-phase1.mjs needs it); skip it to save about 320 MB: SKIP_SKELETON=1
if [ "${SKIP_SKELETON:-0}" != "1" ]; then
  start skeleton-service \
    DB_HOST="${DB_HOST:-localhost}" DB_PORT="${DB_PORT:-3306}" DB_PASSWORD="$DB_PASSWORD_SKELETON" \
    RABBIT_HOST="${RABBIT_HOST:-localhost}" RABBIT_PORT="${RABBIT_PORT:-5672}" RABBIT_USER="$RABBITMQ_USER" RABBIT_PASSWORD="$RABBITMQ_PASSWORD" \
    JWT_SECRET="$JWT_SECRET"
fi

# AI analysis needs your Anthropic key. With an empty key it is skipped (the rest of the platform runs without AI).
AI_STARTED=0
if [ "${SKIP_AI:-0}" = "1" ]; then
  echo "SKIP_AI=1: ai-analysis-service not started."
elif [ -z "${ANTHROPIC_API_KEY:-}" ]; then
  echo "ANTHROPIC_API_KEY is empty in .env: ai-analysis-service not started (nothing is sent to Anthropic)."
else
  start ai-analysis-service \
    DB_HOST="${DB_HOST:-localhost}" DB_PORT="${DB_PORT:-3306}" DB_PASSWORD="$DB_PASSWORD_ANALYSIS" \
    RABBIT_HOST="${RABBIT_HOST:-localhost}" RABBIT_PORT="${RABBIT_PORT:-5672}" RABBIT_USER="$RABBITMQ_USER" RABBIT_PASSWORD="$RABBITMQ_PASSWORD" \
    JWT_SECRET="$JWT_SECRET" ANTHROPIC_API_KEY="$ANTHROPIC_API_KEY" CLAUDE_MONTHLY_BUDGET_USD="${CLAUDE_MONTHLY_BUDGET_USD:-10}" \
    USER_PROFILE_URL="${USER_PROFILE_URL:-http://localhost:8081}" JOB_DISCOVERY_URL="${JOB_DISCOVERY_URL:-http://localhost:8082}" \
    ${ANTHROPIC_BASE_URL:+ANTHROPIC_BASE_URL="$ANTHROPIC_BASE_URL"} ${CLAUDE_MODEL:+CLAUDE_MODEL="$CLAUDE_MODEL"} \
    ${CLAUDE_INPUT_USD_PER_MTOK:+CLAUDE_INPUT_USD_PER_MTOK="$CLAUDE_INPUT_USD_PER_MTOK"} ${CLAUDE_OUTPUT_USD_PER_MTOK:+CLAUDE_OUTPUT_USD_PER_MTOK="$CLAUDE_OUTPUT_USD_PER_MTOK"} \
    ${APP_AI_RETRYBACKOFF:+APP_AI_RETRYBACKOFF="$APP_AI_RETRYBACKOFF"} ${APP_AI_POLLINTERVAL:+APP_AI_POLLINTERVAL="$APP_AI_POLLINTERVAL"} ${APP_AI_AUTHPAUSE:+APP_AI_AUTHPAUSE="$APP_AI_AUTHPAUSE"}
  AI_STARTED=1
fi

start api-gateway JWT_SECRET="$JWT_SECRET"

wait_up "User profile service" http://localhost:8081/actuator/health
wait_up "Job discovery service" http://localhost:8082/actuator/health
wait_up "Scheduler service" http://localhost:8090/actuator/health
[ "${SKIP_SKELETON:-0}" = "1" ] || wait_up "Skeleton service" http://localhost:8099/actuator/health
[ "$AI_STARTED" = 0 ] || wait_up "AI analysis service" http://localhost:8084/actuator/health
wait_up "API gateway" http://localhost:8080/actuator/health
echo "All services are up. Registration in Eureka can take up to a minute. Then run: node scripts/verify-phase3.mjs"
