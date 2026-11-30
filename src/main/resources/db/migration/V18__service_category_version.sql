-- Service catalogue management (SC-08, approved November 30, 2026): categories get an optimistic
-- lock version, sent as a strong ETag. No data changes: the seeded categories and services stay.
ALTER TABLE clinic.service_category
    ADD COLUMN version bigint NOT NULL DEFAULT 0;
