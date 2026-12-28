-- V4: Canonical free-text preference memories.
-- Design decisions:
--   This table is the source of truth. Derived data (embeddings, added in a later
--     migration) references it with ON DELETE CASCADE, so deleting a memory can never
--     leave a derived copy behind.
--   user_id is stored on every row and every query filters on it.
--   Only CONFIRMED memories may be used for personalization; PENDING suggestions wait
--     for the user's decision and REJECTED ones are never used.
--   Indexing columns are intentionally absent until embeddings exist.

CREATE TABLE preference_memories (
    id                   UUID PRIMARY KEY,
    user_id              UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    content              TEXT NOT NULL,
    origin               VARCHAR(32) NOT NULL,
    confirmation_status  VARCHAR(16) NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    confirmed_at         TIMESTAMPTZ,
    CONSTRAINT chk_pref_memory_content_length CHECK (char_length(content) BETWEEN 1 AND 500),
    CONSTRAINT chk_pref_memory_origin         CHECK (origin IN ('ONBOARDING', 'EXPLICIT_FEEDBACK')),
    CONSTRAINT chk_pref_memory_status         CHECK (confirmation_status IN ('PENDING', 'CONFIRMED', 'REJECTED')),
    CONSTRAINT chk_pref_memory_confirmed_at   CHECK (confirmation_status <> 'CONFIRMED' OR confirmed_at IS NOT NULL)
);

CREATE INDEX idx_preference_memories_user_status
    ON preference_memories (user_id, confirmation_status, created_at);
