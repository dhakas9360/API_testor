CREATE TABLE monitor_headers (
    monitor_id      BIGINT        NOT NULL,
    name            VARCHAR(100)  NOT NULL,
    encrypted_value VARCHAR(8000) NOT NULL,
    PRIMARY KEY (monitor_id, name),
    CONSTRAINT fk_monitor_headers_monitor FOREIGN KEY (monitor_id) REFERENCES monitors (id) ON DELETE CASCADE
);

-- Deleting a monitor now removes its checks, incidents and notifications as well.
ALTER TABLE check_results DROP FOREIGN KEY fk_check_results_monitor;
ALTER TABLE check_results ADD CONSTRAINT fk_check_results_monitor
    FOREIGN KEY (monitor_id) REFERENCES monitors (id) ON DELETE CASCADE;

ALTER TABLE incidents DROP FOREIGN KEY fk_incidents_monitor;
ALTER TABLE incidents ADD CONSTRAINT fk_incidents_monitor
    FOREIGN KEY (monitor_id) REFERENCES monitors (id) ON DELETE CASCADE;

ALTER TABLE notifications DROP FOREIGN KEY fk_notifications_incident;
ALTER TABLE notifications ADD CONSTRAINT fk_notifications_incident
    FOREIGN KEY (incident_id) REFERENCES incidents (id) ON DELETE CASCADE;
