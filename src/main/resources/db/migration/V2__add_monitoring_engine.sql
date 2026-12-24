-- The past default makes monitors that already exist due straight away.
ALTER TABLE monitors ADD COLUMN next_check_at DATETIME(6) NOT NULL DEFAULT '2000-01-01 00:00:00';

CREATE INDEX idx_monitors_due ON monitors (enabled, next_check_at);

CREATE TABLE check_results (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    monitor_id  BIGINT      NOT NULL,
    checked_at  DATETIME(6) NOT NULL,
    successful  BOOLEAN     NOT NULL,
    status_code INT,
    latency_ms  BIGINT      NOT NULL,
    error       VARCHAR(500),
    PRIMARY KEY (id),
    CONSTRAINT fk_check_results_monitor FOREIGN KEY (monitor_id) REFERENCES monitors (id)
);

CREATE INDEX idx_check_results_monitor ON check_results (monitor_id, id);
