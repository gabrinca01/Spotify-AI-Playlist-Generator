-- Local inspection of user preference memory.
-- Database: spotify_ai on localhost:5433 (docker compose postgres).
-- User: spotify_ai. Password is the local compose password, not a production secret.
--
--   docker exec -it spotify-ai-postgres psql -U spotify_ai -d spotify_ai
--
-- These queries do not select embedding vectors. The numbers are long and are
-- derived personal data.
-- Preference text appears only in the two queries marked "shows content".

-- Who is logged in. users.id is the owner stored on every preference row.
SELECT id, spotify_user_id, display_name, created_at
FROM users
ORDER BY created_at;

-- One structured profile per user. user_id is the primary key.
SELECT user_id,
       preferred_genres,
       preferred_decades,
       preferred_moods,
       energy,
       instrumental,
       explicit_content,
       updated_at
FROM user_preference_profiles
ORDER BY updated_at DESC;

-- Canonical memories without the text. indexing_status PENDING on a CONFIRMED row
-- means "eligible", not "an embedding exists".
SELECT id,
       user_id,
       origin,
       confirmation_status,
       indexing_status,
       indexing_attempts,
       next_retry_at,
       processing_started_at,
       indexed_at,
       last_indexing_error_code,
       confirmed_at,
       created_at
FROM preference_memories
ORDER BY created_at;

-- Shows content. Use this to check the sentence you just submitted.
SELECT id, user_id, origin, confirmation_status, indexing_status, content
FROM preference_memories
ORDER BY created_at;

-- Pending suggestions. indexing_status must be NOT_APPLICABLE.
SELECT id, user_id, origin, indexing_status, created_at
FROM preference_memories
WHERE confirmation_status = 'PENDING'
ORDER BY created_at;

-- Confirmed memories. indexing_status must be PENDING, PROCESSING, INDEXED, or FAILED.
-- Rows stay PENDING while the indexing worker is off.
SELECT id, user_id, origin, indexing_status, confirmed_at
FROM preference_memories
WHERE confirmation_status = 'CONFIRMED'
ORDER BY confirmed_at;

-- Rejected suggestions. These must stay NOT_APPLICABLE and must not gain a vector.
SELECT id, user_id, origin, indexing_status, updated_at
FROM preference_memories
WHERE confirmation_status = 'REJECTED'
ORDER BY updated_at;

-- Counts per user, so Alice and Bob stay separate if two accounts exist.
SELECT u.spotify_user_id,
       m.confirmation_status,
       m.indexing_status,
       count(*) AS memories
FROM preference_memories m
JOIN users u ON u.id = m.user_id
GROUP BY u.spotify_user_id, m.confirmation_status, m.indexing_status
ORDER BY u.spotify_user_id, m.confirmation_status;

-- Live duplicate key: same user, same lower(content), status PENDING or CONFIRMED.
-- A result with copies > 1 means the partial unique index failed.
SELECT user_id, lower(content) AS comparison_key, count(*) AS copies
FROM preference_memories
WHERE confirmation_status IN ('PENDING', 'CONFIRMED')
GROUP BY user_id, lower(content)
HAVING count(*) > 1;

-- Shows content. Same text rejected earlier may appear again as PENDING.
SELECT user_id, lower(content) AS comparison_key, confirmation_status, count(*) AS copies
FROM preference_memories
GROUP BY user_id, lower(content), confirmation_status
ORDER BY user_id, comparison_key, confirmation_status;

-- Embedding rows written by PgVectorPreferenceMemoryIndexAdapter. Empty while indexing is off.
SELECT memory_id,
       user_id,
       embedding_model,
       dimensions,
       content_hash,
       indexed_at
FROM preference_memory_embeddings
ORDER BY indexed_at;

-- Confirmed memories that have no vector. With the worker on, these are waiting or failed.
SELECT m.id, m.user_id, m.indexing_status, m.indexing_attempts, m.last_indexing_error_code
FROM preference_memories m
LEFT JOIN preference_memory_embeddings e ON e.memory_id = m.id
WHERE m.confirmation_status = 'CONFIRMED'
  AND e.memory_id IS NULL
ORDER BY m.created_at;

-- Failed indexing attempts. A null next_retry_at means the retry budget is spent.
SELECT id, user_id, indexing_attempts, next_retry_at, last_indexing_error_code
FROM preference_memories
WHERE indexing_status = 'FAILED'
ORDER BY next_retry_at;

-- pgvector is installed. V9 uses vector_dims to check that each vector matches its declared length.
SELECT extname, extversion
FROM pg_extension
WHERE extname = 'vector';
