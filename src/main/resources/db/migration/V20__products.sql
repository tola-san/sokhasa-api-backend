-- Product catalogue (PR-01 to PR-21, "Product catalogue, feedback and pickup orders" revision,
-- merged December 4, 2026). No products are seeded: the clinic enters its real catalogue.
-- Feedback (PF) and pickup orders (PO) come in later migrations.

-- PR-14: categories have a permanent slug, an order, a version and a name in every language.
CREATE TABLE clinic.product_category (
    id         uuid         PRIMARY KEY,
    slug       varchar(100) NOT NULL UNIQUE,
    sort_order int          NOT NULL CHECK (sort_order BETWEEN 0 AND 9999),
    version    bigint       NOT NULL DEFAULT 0,
    created_at timestamptz  NOT NULL DEFAULT now(),
    updated_at timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE clinic.product_category_translation (
    category_id   uuid         NOT NULL REFERENCES clinic.product_category (id) ON DELETE CASCADE,
    language_code varchar(2)   NOT NULL CHECK (language_code IN ('km', 'en', 'zh')),
    name          varchar(120) NOT NULL CHECK (btrim(name) <> ''),
    PRIMARY KEY (category_id, language_code)
);

-- PR-03 to PR-13. A DRAFT may miss any field below that is nullable; the service checks PR-05
-- before a product becomes ACTIVE, and the last check here backs it up for the product row.
CREATE TABLE clinic.product (
    id                      uuid          PRIMARY KEY,
    slug                    varchar(100)  NOT NULL UNIQUE,
    category_id             uuid          NOT NULL REFERENCES clinic.product_category (id) ON DELETE RESTRICT,
    status                  varchar(10)   NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    commercial_name         varchar(120)  CHECK (commercial_name IS NULL OR btrim(commercial_name) <> ''),
    active_ingredients      varchar(300)  CHECK (active_ingredients IS NULL OR btrim(active_ingredients) <> ''),
    manufacturer            varchar(120),
    manufacturer_city       varchar(120),
    country_code            varchar(2)    CHECK (country_code IS NULL OR country_code ~ '^[A-Z]{2}$'),
    certification           varchar(200),
    prescription_required   boolean       NOT NULL DEFAULT false,
    -- PR-10, PR-21: a switch, no stock counts. Who changed it last, for the reception list.
    availability            varchar(12)   NOT NULL DEFAULT 'IN_STOCK'
                                          CHECK (availability IN ('IN_STOCK', 'OUT_OF_STOCK')),
    availability_changed_at timestamptz,
    availability_changed_by varchar(200),
    -- PR-08: USD, shown publicly.
    price_usd               numeric(10,2) CHECK (price_usd IS NULL OR price_usd >= 0.01),
    sort_order              int           CHECK (sort_order IS NULL OR sort_order BETWEEN 0 AND 9999),
    image_media_id          uuid          REFERENCES clinic.cms_media (id),
    version                 bigint        NOT NULL DEFAULT 0,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT product_active_complete_check CHECK (
        status <> 'ACTIVE' OR (commercial_name IS NOT NULL AND active_ingredients IS NOT NULL
            AND price_usd IS NOT NULL AND image_media_id IS NOT NULL)
    )
);

CREATE INDEX product_category_idx ON clinic.product (category_id);
CREATE INDEX product_status_idx ON clinic.product (status);
CREATE INDEX product_image_media_idx ON clinic.product (image_media_id);

-- PR-12: product text in one language. Every column may be empty on a DRAFT; uses and packaging
-- hold 0-10 short items.
CREATE TABLE clinic.product_translation (
    product_id     uuid          NOT NULL REFERENCES clinic.product (id) ON DELETE CASCADE,
    language_code  varchar(2)    NOT NULL CHECK (language_code IN ('km', 'en', 'zh')),
    name           varchar(200),
    tagline        varchar(200),
    summary        varchar(500),
    description    varchar(5000),
    dosage_form    varchar(200),
    uses           text[]        NOT NULL DEFAULT '{}' CHECK (cardinality(uses) <= 10),
    how_to_use     varchar(2000),
    packaging      text[]        NOT NULL DEFAULT '{}' CHECK (cardinality(packaging) <= 10),
    warnings       varchar(3000),
    badge          varchar(40),
    image_alt_text varchar(200),
    PRIMARY KEY (product_id, language_code)
);
