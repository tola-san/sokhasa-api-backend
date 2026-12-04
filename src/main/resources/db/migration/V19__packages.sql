-- Packages and package booking (PK-01 to PK-13, approved December 2, 2026).
-- No packages are seeded: the clinic enters its real packages and prices.

CREATE TABLE clinic.package (
    id                 uuid          PRIMARY KEY,
    slug               varchar(80)   NOT NULL UNIQUE,
    -- PK-02: informational prices in USD; booking never charges the patient.
    price_usd          numeric(10,2) NOT NULL CHECK (price_usd >= 0),
    original_price_usd numeric(10,2),
    -- PK-03: copied to the appointment when a package is booked.
    duration_minutes   int           NOT NULL CHECK (duration_minutes BETWEEN 5 AND 480),
    buffer_minutes     int           NOT NULL DEFAULT 0 CHECK (buffer_minutes BETWEEN 0 AND 60),
    status             varchar(10)   NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE')),
    sort_order         int           NOT NULL DEFAULT 0,
    version            bigint        NOT NULL DEFAULT 0,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT package_original_price_check CHECK (
        original_price_usd IS NULL OR original_price_usd > price_usd
    )
);

-- PK-05: package text in one language. exclusions holds 0-20 short items.
CREATE TABLE clinic.package_translation (
    package_id        uuid          NOT NULL REFERENCES clinic.package (id) ON DELETE CASCADE,
    language_code     varchar(2)    NOT NULL CHECK (language_code IN ('km', 'en', 'zh')),
    name              varchar(120)  NOT NULL CHECK (btrim(name) <> ''),
    short_description varchar(300)  NOT NULL CHECK (btrim(short_description) <> ''),
    description       varchar(5000) NOT NULL CHECK (btrim(description) <> ''),
    preparation       varchar(3000) CHECK (preparation IS NULL OR btrim(preparation) <> ''),
    exclusions        text[]        NOT NULL DEFAULT '{}' CHECK (cardinality(exclusions) <= 20),
    PRIMARY KEY (package_id, language_code)
);

-- PK-04: included services, in display order. Descriptive only: no extra appointments or capacity.
CREATE TABLE clinic.package_service (
    package_id uuid NOT NULL REFERENCES clinic.package (id) ON DELETE RESTRICT,
    service_id uuid NOT NULL REFERENCES clinic.service (id) ON DELETE RESTRICT,
    sort_order int  NOT NULL,
    PRIMARY KEY (package_id, service_id)
);

CREATE INDEX package_service_service_idx ON clinic.package_service (service_id);

-- PK-10: an appointment is for exactly one service or one package.
ALTER TABLE clinic.appointment
    ALTER COLUMN service_id DROP NOT NULL,
    ADD COLUMN package_id uuid REFERENCES clinic.package (id) ON DELETE RESTRICT,
    ADD CONSTRAINT appointment_service_or_package_check CHECK (num_nonnulls(service_id, package_id) = 1);

CREATE INDEX appointment_package_idx ON clinic.appointment (package_id) WHERE package_id IS NOT NULL;
