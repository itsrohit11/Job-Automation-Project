-- scheduler_db: when job discovery runs, and what happened.
-- Timestamps are UTC. `version` = optimistic locking.

CREATE TABLE schedule (
  id            CHAR(36)     NOT NULL,
  user_id       CHAR(36)     NOT NULL,
  name          VARCHAR(100) NOT NULL,
  run_times     VARCHAR(100) NOT NULL,   -- local times of day, comma separated, e.g. "09:00,18:00"
  timezone      VARCHAR(60)  NOT NULL,   -- IANA name, e.g. "Asia/Kolkata"
  enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
  catch_up_hours INT         NOT NULL DEFAULT 12,
  created_at    DATETIME(6)  NOT NULL,
  updated_at    DATETIME(6)  NOT NULL,
  version       BIGINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_schedule_user_name (user_id, name)
) ENGINE = InnoDB;

-- One row per planned slot (or manual run). The unique key (schedule_id, slot_at) makes every slot run at most once,
-- even if two ticks race. Manual runs have no slot (slot_at NULL).
CREATE TABLE schedule_run (
  id                CHAR(36)     NOT NULL,
  schedule_id       CHAR(36)     NOT NULL,
  slot_at           DATETIME(6)  NULL,
  trigger_type      VARCHAR(10)  NOT NULL,
  status            VARCHAR(10)  NOT NULL,
  requested_at      DATETIME(6)  NOT NULL,
  finished_at       DATETIME(6)  NULL,
  correlation_id    VARCHAR(64)  NULL,
  discovery_run_id  CHAR(36)     NULL,
  companies_ok      INT          NULL,
  companies_failed  INT          NULL,
  jobs_fetched      INT          NULL,
  jobs_matched      INT          NULL,
  jobs_new          INT          NULL,
  message           VARCHAR(500) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_schedule_slot (schedule_id, slot_at),
  KEY idx_schedule_run_requested (schedule_id, requested_at),
  CONSTRAINT fk_schedule_run_schedule FOREIGN KEY (schedule_id) REFERENCES schedule (id) ON DELETE CASCADE
) ENGINE = InnoDB;

-- Messaging (see docs/EVENT_CONTRACTS.md)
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
