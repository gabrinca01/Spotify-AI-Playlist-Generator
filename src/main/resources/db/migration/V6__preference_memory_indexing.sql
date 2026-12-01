-- V6: Indexing lifecycle on canonical preference memories.
-- Existing CONFIRMED rows become PENDING so they are indexed without the user
-- submitting them again. Suggestions and rejected rows stay NOT_APPLICABLE.
-- The partial unique index stops two live copies of the same text for one user.
-- Rejected rows are outside the index, so the same text can be suggested again.

ALTER TABLE preference_memories
    ADD COLUMN indexing_status          VARCHAR(16) NOT NULL DEFAULT 'NOT_APPLICABLE',
    ADD COLUMN indexing_attempts        INT         NOT NULL DEFAULT 0,
    ADD COLUMN next_retry_at            TIMESTAMPTZ,
    ADD COLUMN processing_started_at    TIMESTAMPTZ,
    ADD COLUMN indexed_at               TIMESTAMPTZ,
    ADD COLUMN last_indexing_error_code VARCHAR(64);

UPDATE preference_memories
   SET indexing_status = 'PENDING'
 WHERE confirmation_status = 'CONFIRMED';

ALTER TABLE preference_memories
    ADD CONSTRAINT chk_pref_memory_indexing_status
        CHECK (indexing_status IN ('NOT_APPLICABLE', 'PENDING', 'PROCESSING', 'INDEXED', 'FAILED')),
    ADD CONSTRAINT chk_pref_memory_indexing_eligibility
        CHECK (
            (confirmation_status = 'CONFIRMED'
                AND indexing_status IN ('PENDING', 'PROCESSING', 'INDEXED', 'FAILED'))
            OR
            (confirmation_status <> 'CONFIRMED'
                AND indexing_status = 'NOT_APPLICABLE')
        );

CREATE UNIQUE INDEX uq_pref_mem_live_text
    ON preference_memories (user_id, lower(content))
    WHERE confirmation_status IN ('PENDING', 'CONFIRMED');

CREATE INDEX idx_pref_mem_indexing_claim
    ON preference_memories (indexing_status, next_retry_at, created_at)
    WHERE confirmation_status = 'CONFIRMED';
