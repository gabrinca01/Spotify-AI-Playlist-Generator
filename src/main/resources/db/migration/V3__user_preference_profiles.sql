-- V3: Structured, user-declared music preferences.
-- Design decisions:
--   user_id is the primary key: at most one profile per user, enforced by the database
--     and used as the conflict target for atomic upserts (INSERT ... ON CONFLICT).
--   Short label lists are JSONB arrays: always read and written as a whole, never joined on.
--   ON DELETE CASCADE: deleting a user removes their preferences.
--   Only data the user typed or selected is stored here — never Spotify listening data.

CREATE TABLE user_preference_profiles (
    user_id            UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    preferred_genres   JSONB NOT NULL DEFAULT '[]'::jsonb,
    preferred_decades  JSONB NOT NULL DEFAULT '[]'::jsonb,
    preferred_moods    JSONB NOT NULL DEFAULT '[]'::jsonb,
    energy             VARCHAR(16),
    instrumental       VARCHAR(16),
    explicit_content   VARCHAR(16),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_pref_profile_genres_array  CHECK (jsonb_typeof(preferred_genres) = 'array'),
    CONSTRAINT chk_pref_profile_decades_array CHECK (jsonb_typeof(preferred_decades) = 'array'),
    CONSTRAINT chk_pref_profile_moods_array   CHECK (jsonb_typeof(preferred_moods) = 'array'),
    CONSTRAINT chk_pref_profile_energy        CHECK (energy IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT chk_pref_profile_instrumental  CHECK (instrumental IN ('PREFER', 'NEUTRAL', 'AVOID')),
    CONSTRAINT chk_pref_profile_explicit      CHECK (explicit_content IN ('ALLOW', 'AVOID'))
);
