CREATE SCHEMA IF NOT EXISTS challenge_app;

CREATE TABLE challenge_app.usage_log (
    usage_log_id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    requested_at   TIMESTAMPTZ  NOT NULL,
    filter_applied VARCHAR(30)  NOT NULL,
    source         VARCHAR(10),
    status         VARCHAR(10)  NOT NULL,
    result_count   INTEGER,
    duration_ms    BIGINT       NOT NULL,
    error_message  VARCHAR(500),
    client_ip      VARCHAR(45),
    user_agent     VARCHAR(255),
    CONSTRAINT ck_usage_log_status CHECK (status IN ('OK', 'ERROR')),
    CONSTRAINT ck_usage_log_source CHECK (source IN ('LIVE', 'CACHE'))
);

CREATE INDEX idx_usage_log_requested_at   ON challenge_app.usage_log (requested_at);
CREATE INDEX idx_usage_log_filter_applied ON challenge_app.usage_log (filter_applied);
