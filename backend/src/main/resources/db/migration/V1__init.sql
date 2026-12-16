CREATE TABLE developer_apps (
    id BIGSERIAL PRIMARY KEY,
    app_code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(160) NOT NULL,
    owner_email VARCHAR(160) NOT NULL,
    plan_tier VARCHAR(32) NOT NULL,
    rate_limit_per_min INT NOT NULL,
    monthly_quota INT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE api_keys (
    id BIGSERIAL PRIMARY KEY,
    key_id VARCHAR(64) NOT NULL UNIQUE,
    app_id BIGINT NOT NULL REFERENCES developer_apps(id) ON DELETE CASCADE,
    key_prefix VARCHAR(24) NOT NULL,
    key_hash VARCHAR(64) NOT NULL UNIQUE,
    label VARCHAR(120) NOT NULL,
    status VARCHAR(32) NOT NULL,
    grace_expires_at TIMESTAMP WITH TIME ZONE,
    revoked_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_api_keys_app ON api_keys(app_id, status);

CREATE TABLE usage_events (
    id BIGSERIAL PRIMARY KEY,
    app_id BIGINT NOT NULL REFERENCES developer_apps(id) ON DELETE CASCADE,
    key_id VARCHAR(64) NOT NULL,
    endpoint VARCHAR(160) NOT NULL,
    status_code INT NOT NULL,
    latency_ms INT NOT NULL,
    billing_month VARCHAR(7) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_usage_app_month ON usage_events(app_id, billing_month);

CREATE TABLE webhook_endpoints (
    id BIGSERIAL PRIMARY KEY,
    endpoint_id VARCHAR(64) NOT NULL UNIQUE,
    app_id BIGINT NOT NULL REFERENCES developer_apps(id) ON DELETE CASCADE,
    target_url VARCHAR(500) NOT NULL,
    signing_secret VARCHAR(128) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE webhook_deliveries (
    id BIGSERIAL PRIMARY KEY,
    delivery_id VARCHAR(64) NOT NULL UNIQUE,
    endpoint_id BIGINT NOT NULL REFERENCES webhook_endpoints(id) ON DELETE CASCADE,
    app_id BIGINT NOT NULL REFERENCES developer_apps(id) ON DELETE CASCADE,
    event_type VARCHAR(64) NOT NULL,
    payload_json TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    last_http_status INT,
    last_error VARCHAR(500),
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    delivered_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_webhook_deliveries_status ON webhook_deliveries(status, next_attempt_at ASC);
