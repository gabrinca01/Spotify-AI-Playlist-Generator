-- V7: One embedding per canonical preference memory.
-- memory_id is the primary key, so a retry replaces the row instead of inserting
-- a second vector. Deleting the memory or the user removes the vector.
-- No HNSW index: each user has a small set, and Phase 5 will scan it exactly.

CREATE TABLE preference_memory_embeddings (
    memory_id        UUID PRIMARY KEY REFERENCES preference_memories (id) ON DELETE CASCADE,
    user_id          UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    embedding_model  VARCHAR(64) NOT NULL,
    dimensions       INT NOT NULL,
    embedding        vector(1536) NOT NULL,
    content_hash     CHAR(64) NOT NULL,
    indexed_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_pref_emb_dimensions CHECK (dimensions = 1536)
);

CREATE INDEX idx_pref_emb_user_model
    ON preference_memory_embeddings (user_id, embedding_model);
