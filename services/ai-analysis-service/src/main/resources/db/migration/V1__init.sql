-- ai-analysis-service (database analysis_db). Flyway owns the schema; Hibernate only validates it.

CREATE TABLE job_analysis (
  id              CHAR(36)     NOT NULL,
  user_id         CHAR(36)     NOT NULL,
  job_id          CHAR(36)     NOT NULL,
  job_title       VARCHAR(300) NULL,
  company_name    VARCHAR(200) NULL,
  apply_url       VARCHAR(1000) NULL,
  status          VARCHAR(10)  NOT NULL,
  attempts        INT          NOT NULL DEFAULT 0,
  next_attempt_at DATETIME(6)  NOT NULL,
  score           INT          NULL,
  recommendation  VARCHAR(20)  NULL,
  model_id        VARCHAR(80)  NULL,
  prompt_version  VARCHAR(20)  NULL,
  result_json     MEDIUMTEXT   NULL,
  error_code      VARCHAR(40)  NULL,
  error_message   VARCHAR(500) NULL,
  completed_at    DATETIME(6)  NULL,
  created_at      DATETIME(6)  NOT NULL,
  updated_at      DATETIME(6)  NOT NULL,
  version         BIGINT       NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_analysis_job (job_id),
  KEY idx_analysis_queue (status, next_attempt_at),
  KEY idx_analysis_user_score (user_id, status, score)
) ENGINE = InnoDB;

-- Ledger of billed calls; the monthly cap is the sum of cost_usd for the current UTC month. No prompt or response text.
CREATE TABLE claude_call (
  id            CHAR(36)       NOT NULL,
  period        CHAR(7)        NOT NULL,
  analysis_id   CHAR(36)       NULL,
  model_id      VARCHAR(80)    NOT NULL,
  input_tokens  BIGINT         NOT NULL,
  output_tokens BIGINT         NOT NULL,
  cost_usd      DECIMAL(12, 6) NOT NULL,
  stop_reason   VARCHAR(30)    NULL,
  http_status   INT            NULL,
  duration_ms   BIGINT         NULL,
  success       TINYINT(1)     NOT NULL,
  created_at    DATETIME(6)    NOT NULL,
  updated_at    DATETIME(6)    NOT NULL,
  version       BIGINT         NOT NULL,
  PRIMARY KEY (id),
  KEY idx_call_period (period)
) ENGINE = InnoDB;

-- Messaging (see docs/EVENT_CONTRACTS.md): transactional outbox and idempotent-consumer markers.
CREATE TABLE outbox_event (
  id             CHAR(36)     NOT NULL,
  event_type     VARCHAR(100) NOT NULL,
  routing_key    VARCHAR(150) NOT NULL,
  correlation_id VARCHAR(64)  NULL,
  envelope_json  MEDIUMTEXT   NOT NULL,
  status         VARCHAR(10)  NOT NULL,
  attempts       INT          NOT NULL DEFAULT 0,
  created_at     DATETIME(6)  NOT NULL,
  sent_at        DATETIME(6)  NULL,
  last_error     VARCHAR(500) NULL,
  PRIMARY KEY (id),
  KEY idx_outbox_status_created (status, created_at)
) ENGINE = InnoDB;

CREATE TABLE processed_event (
  id           VARCHAR(160) NOT NULL,
  processed_at DATETIME(6)  NOT NULL,
  PRIMARY KEY (id)
) ENGINE = InnoDB;
