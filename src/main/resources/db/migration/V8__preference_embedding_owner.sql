-- V8: An embedding row must name the same user as the preference memory it indexes.
-- Existing rows that disagree stop this migration. No row is deleted or rewritten.
--
-- preference_memories(id) is already unique, but PostgreSQL will not use a primary key
-- for a foreign key on (id, user_id) until that pair is declared unique.
-- The single-column memory_id foreign key is replaced by the pair. Deleting the memory
-- still deletes the vector. The user_id foreign key to users stays: deleting a user
-- deletes the vector even before the memory cascade runs.

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM preference_memory_embeddings e
          JOIN preference_memories m ON m.id = e.memory_id
         WHERE e.user_id IS DISTINCT FROM m.user_id
    ) THEN
        RAISE EXCEPTION
            'V8 aborted: preference_memory_embeddings.user_id does not match the owner of memory_id';
    END IF;
END $$;

ALTER TABLE preference_memories
    ADD CONSTRAINT uq_pref_mem_id_user UNIQUE (id, user_id);

ALTER TABLE preference_memory_embeddings
    DROP CONSTRAINT preference_memory_embeddings_memory_id_fkey;

ALTER TABLE preference_memory_embeddings
    ADD CONSTRAINT fk_pref_emb_memory_owner
        FOREIGN KEY (memory_id, user_id)
        REFERENCES preference_memories (id, user_id)
        ON DELETE CASCADE;
