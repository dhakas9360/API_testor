CREATE TABLE notifications (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    incident_id     BIGINT        NOT NULL,
    recipient       VARCHAR(320)  NOT NULL,
    subject         VARCHAR(200)  NOT NULL,
    body            VARCHAR(4000) NOT NULL,
    status          VARCHAR(10)   NOT NULL,
    attempts        INT           NOT NULL,
    next_attempt_at DATETIME(6)   NOT NULL,
    last_error      VARCHAR(500),
    created_at      DATETIME(6)   NOT NULL,
    sent_at         DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_notifications_incident FOREIGN KEY (incident_id) REFERENCES incidents (id)
);

CREATE INDEX idx_notifications_due ON notifications (status, next_attempt_at);
