-- Walking-skeleton schema (skeleton_db). Real services get their own V1__init.sql.

CREATE TABLE ping_record (
  id              CHAR(36)     NOT NULL,
  message         VARCHAR(500) NOT NULL,
  status          VARCHAR(20)  NOT NULL,
  correlation_id  VARCHAR(64)  NOT NULL,
  fail_requested  BOOLEAN      NOT NULL DEFAULT FALSE,
  created_at      DATETIME(6)  NOT NULL,
  updated_at      DATETIME(6)  NOT NULL,
  version         BIGINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_ping_record_status (status),
  KEY idx_ping_record_created_at (created_at)
) ENGINE = InnoDB;

-- Idempotent event handling: one row per (consumer, event). Key format: "<consumer>:<eventId>".
CREATE TABLE processed_event (
  id            VARCHAR(160) NOT NULL,
  processed_at  DATETIME(6)  NOT NULL,
  PRIMARY KEY (id)
) ENGINE = InnoDB;
