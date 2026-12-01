-- V5: pgvector for preference-memory embeddings.
-- The extension binary comes from the pgvector PostgreSQL image. CREATE EXTENSION
-- needs a superuser, which the local Docker user is. A managed database may need a
-- DBA to run this statement once.

CREATE EXTENSION IF NOT EXISTS vector;
