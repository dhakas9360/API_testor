CREATE TABLE incidents (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    monitor_id      BIGINT       NOT NULL,
    -- Equals monitor_id while the incident is open and NULL afterwards,
    -- so the unique key allows one open incident per monitor.
    open_monitor_id BIGINT,
    started_at      DATETIME(6)  NOT NULL,
    detected_at     DATETIME(6)  NOT NULL,
    resolved_at     DATETIME(6),
    reason          VARCHAR(500) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_incidents_open_monitor UNIQUE (open_monitor_id),
    CONSTRAINT fk_incidents_monitor FOREIGN KEY (monitor_id) REFERENCES monitors (id)
);
