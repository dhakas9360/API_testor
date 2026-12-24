CREATE TABLE monitors (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    name             VARCHAR(100)  NOT NULL,
    url              VARCHAR(2048) NOT NULL,
    http_method      VARCHAR(10)   NOT NULL,
    expected_status  INT           NOT NULL,
    interval_seconds INT           NOT NULL,
    timeout_ms       INT           NOT NULL,
    enabled          BOOLEAN       NOT NULL,
    created_at       DATETIME(6)   NOT NULL,
    updated_at       DATETIME(6)   NOT NULL,
    PRIMARY KEY (id)
);
