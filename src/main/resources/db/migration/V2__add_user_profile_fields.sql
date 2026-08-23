-- V2: Extend users table with profile fields required by the application layer.
-- OAuth tokens remain encrypted at the application layer before persistence.

ALTER TABLE users
    ADD COLUMN country VARCHAR(8),
    ADD COLUMN profile_image_url VARCHAR(512);
