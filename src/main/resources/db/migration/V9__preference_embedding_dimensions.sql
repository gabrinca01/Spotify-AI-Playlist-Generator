-- V9: one column can store embeddings of different lengths.
-- vector(1536) values stay where they are. The cast keeps each value's own
-- dimension and does not delete or rewrite a row. V8's owner foreign key is unchanged.

ALTER TABLE preference_memory_embeddings
    DROP CONSTRAINT chk_pref_emb_dimensions;

ALTER TABLE preference_memory_embeddings
    ALTER COLUMN embedding TYPE vector
    USING embedding::vector;

ALTER TABLE preference_memory_embeddings
    ADD CONSTRAINT chk_pref_emb_dimensions_positive
        CHECK (dimensions > 0),
    ADD CONSTRAINT chk_pref_emb_dimensions_match
        CHECK (dimensions = vector_dims(embedding));
