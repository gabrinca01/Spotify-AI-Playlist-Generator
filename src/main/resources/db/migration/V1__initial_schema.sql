-- V1: Initial schema for Spotify AI Playlist Generator
-- Design decisions:
--   UUID primary keys for distributed-friendly IDs
--   Separate tables per aggregate (users, generation_requests, generation_history, audit_log)
--   OAuth tokens stored encrypted at application layer before persistence
--   Indexes on foreign keys and common query patterns
--   Timestamps in UTC (TIMESTAMPTZ)

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- Users table (User aggregate)
CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    spotify_user_id VARCHAR(128) NOT NULL,
    display_name    VARCHAR(256),
    email           VARCHAR(256),
    access_token    TEXT NOT NULL,
    refresh_token   TEXT,
    token_expires_at TIMESTAMPTZ NOT NULL,
    token_type      VARCHAR(32) DEFAULT 'Bearer',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_users_spotify_user_id UNIQUE (spotify_user_id)
);

CREATE INDEX idx_users_spotify_user_id ON users (spotify_user_id);

-- Playlist generation requests (PlaylistGenerationRequest aggregate)
CREATE TABLE generation_requests (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                 UUID NOT NULL REFERENCES users (id),
    raw_prompt              TEXT NOT NULL,
    extracted_intent_json   JSONB,
    status                  VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    resulting_playlist_id   VARCHAR(128),
    failure_reason          TEXT,
    correlation_id          VARCHAR(64) NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at            TIMESTAMPTZ,
    CONSTRAINT chk_generation_status CHECK (
        status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'CANCELLED')
    )
);

CREATE INDEX idx_generation_requests_user_id ON generation_requests (user_id);
CREATE INDEX idx_generation_requests_status ON generation_requests (status);
CREATE INDEX idx_generation_requests_correlation_id ON generation_requests (correlation_id);
CREATE INDEX idx_generation_requests_created_at ON generation_requests (created_at DESC);

-- Generation history (read model for user history queries)
CREATE TABLE generation_history (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    request_id      UUID NOT NULL REFERENCES generation_requests (id),
    user_id         UUID NOT NULL REFERENCES users (id),
    prompt_summary  VARCHAR(500) NOT NULL,
    status          VARCHAR(32) NOT NULL,
    playlist_id     VARCHAR(128),
    playlist_name   VARCHAR(256),
    track_count     INTEGER DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at    TIMESTAMPTZ
);

CREATE INDEX idx_generation_history_user_id ON generation_history (user_id, created_at DESC);

-- Audit trail
CREATE TABLE audit_log (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         VARCHAR(128),
    action          VARCHAR(64) NOT NULL,
    resource_type   VARCHAR(64) NOT NULL,
    resource_id     VARCHAR(128),
    correlation_id  VARCHAR(64),
    details         JSONB,
    occurred_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_log_user_id ON audit_log (user_id);
CREATE INDEX idx_audit_log_correlation_id ON audit_log (correlation_id);
CREATE INDEX idx_audit_log_occurred_at ON audit_log (occurred_at DESC);
