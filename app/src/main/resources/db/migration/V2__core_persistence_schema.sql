CREATE TABLE producers (
    id VARCHAR(64) PRIMARY KEY CHECK (btrim(id) <> ''),
    operational_label VARCHAR(120) NOT NULL CHECK (btrim(operational_label) <> ''),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE app_users (
    id VARCHAR(64) PRIMARY KEY CHECK (btrim(id) <> ''),
    username VARCHAR(80) NOT NULL UNIQUE CHECK (btrim(username) <> ''),
    password_hash VARCHAR(100) NOT NULL CHECK (btrim(password_hash) <> ''),
    role VARCHAR(20) NOT NULL CHECK (role IN ('SELLER', 'PRODUCER')),
    producer_id VARCHAR(64) REFERENCES producers (id),
    enabled BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_app_users_role_producer CHECK (
        (role = 'PRODUCER' AND producer_id IS NOT NULL)
        OR (role = 'SELLER' AND producer_id IS NULL)
    )
);

CREATE TABLE products (
    id VARCHAR(64) PRIMARY KEY CHECK (btrim(id) <> ''),
    name VARCHAR(120) NOT NULL CHECK (btrim(name) <> ''),
    packaging_label VARCHAR(80) NOT NULL CHECK (btrim(packaging_label) <> ''),
    packaging_type VARCHAR(20) NOT NULL CHECK (packaging_type IN ('SACK', 'BIG_BAG', 'BULK_TONNE')),
    packaging_unit_grams BIGINT NOT NULL CHECK (packaging_unit_grams > 0),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE stock_accounts (
    id VARCHAR(64) PRIMARY KEY CHECK (btrim(id) <> ''),
    producer_id VARCHAR(64) NOT NULL REFERENCES producers (id),
    product_id VARCHAR(64) NOT NULL REFERENCES products (id),
    trough_id VARCHAR(64) NOT NULL CHECK (btrim(trough_id) <> ''),
    delivery_lead_time_days INTEGER NOT NULL CHECK (delivery_lead_time_days >= 0),
    safety_buffer_days INTEGER NOT NULL CHECK (safety_buffer_days >= 0),
    dry_season_start_month INTEGER NOT NULL CHECK (dry_season_start_month BETWEEN 1 AND 12),
    dry_season_start_day INTEGER NOT NULL CHECK (dry_season_start_day BETWEEN 1 AND 31),
    waters_season_start_month INTEGER NOT NULL CHECK (waters_season_start_month BETWEEN 1 AND 12),
    waters_season_start_day INTEGER NOT NULL CHECK (waters_season_start_day BETWEEN 1 AND 31),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_stock_accounts_key UNIQUE (producer_id, product_id, trough_id),
    CONSTRAINT uq_stock_accounts_id_producer UNIQUE (id, producer_id),
    CONSTRAINT uq_stock_accounts_id_product UNIQUE (id, product_id),
    CONSTRAINT chk_stock_accounts_dry_month_day CHECK (
        (dry_season_start_month IN (1, 3, 5, 7, 8, 10, 12) AND dry_season_start_day BETWEEN 1 AND 31)
        OR (dry_season_start_month IN (4, 6, 9, 11) AND dry_season_start_day BETWEEN 1 AND 30)
        OR (dry_season_start_month = 2 AND dry_season_start_day BETWEEN 1 AND 29)
    ),
    CONSTRAINT chk_stock_accounts_waters_month_day CHECK (
        (waters_season_start_month IN (1, 3, 5, 7, 8, 10, 12) AND waters_season_start_day BETWEEN 1 AND 31)
        OR (waters_season_start_month IN (4, 6, 9, 11) AND waters_season_start_day BETWEEN 1 AND 30)
        OR (waters_season_start_month = 2 AND waters_season_start_day BETWEEN 1 AND 29)
    ),
    CONSTRAINT chk_stock_accounts_seasons_differ CHECK (
        dry_season_start_month <> waters_season_start_month
        OR dry_season_start_day <> waters_season_start_day
    )
);

CREATE TABLE stock_events (
    event_id VARCHAR(64) PRIMARY KEY CHECK (btrim(event_id) <> ''),
    stock_account_id VARCHAR(64) NOT NULL REFERENCES stock_accounts (id),
    event_type VARCHAR(32) NOT NULL CHECK (
        event_type IN ('PURCHASE_ORDERED', 'STOCK_DELIVERED', 'PHYSICAL_INVENTORY_CHECK')
    ),
    event_date DATE NOT NULL,
    expected_delivery_date DATE,
    mass_grams BIGINT NOT NULL CHECK (mass_grams >= 0),
    packaging_label VARCHAR(80) CHECK (packaging_label IS NULL OR btrim(packaging_label) <> ''),
    packaging_type VARCHAR(20) CHECK (
        packaging_type IS NULL OR packaging_type IN ('SACK', 'BIG_BAG', 'BULK_TONNE')
    ),
    packaging_unit_grams BIGINT CHECK (packaging_unit_grams IS NULL OR packaging_unit_grams > 0),
    author VARCHAR(20) NOT NULL CHECK (author IN ('SELLER', 'PRODUCER')),
    recorded_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_stock_events_payload CHECK (
        (
            event_type = 'PURCHASE_ORDERED'
            AND mass_grams > 0
            AND packaging_label IS NOT NULL
            AND packaging_type IS NOT NULL
            AND packaging_unit_grams IS NOT NULL
        )
        OR (
            event_type = 'STOCK_DELIVERED'
            AND expected_delivery_date IS NULL
            AND mass_grams > 0
            AND packaging_label IS NOT NULL
            AND packaging_type IS NOT NULL
            AND packaging_unit_grams IS NOT NULL
        )
        OR (
            event_type = 'PHYSICAL_INVENTORY_CHECK'
            AND expected_delivery_date IS NULL
            AND packaging_label IS NULL
            AND packaging_type IS NULL
            AND packaging_unit_grams IS NULL
        )
    )
);

CREATE TABLE herd_events (
    event_id VARCHAR(64) PRIMARY KEY CHECK (btrim(event_id) <> ''),
    producer_id VARCHAR(64) NOT NULL REFERENCES producers (id),
    event_type VARCHAR(32) NOT NULL CHECK (
        event_type IN (
            'LOT_DECLARED',
            'ANIMALS_ADDED',
            'ANIMALS_REMOVED',
            'ANIMALS_TRANSFERRED',
            'LOT_STOCK_CHANGED',
            'LOT_WEIGHT_UPDATED'
        )
    ),
    effective_date DATE NOT NULL,
    lot_id VARCHAR(64) NOT NULL CHECK (btrim(lot_id) <> ''),
    target_lot_id VARCHAR(64) CHECK (target_lot_id IS NULL OR btrim(target_lot_id) <> ''),
    stock_account_id VARCHAR(64),
    head_count INTEGER CHECK (head_count IS NULL OR head_count > 0),
    average_weight_grams BIGINT CHECK (average_weight_grams IS NULL OR average_weight_grams > 0),
    daily_weight_gain_grams BIGINT CHECK (daily_weight_gain_grams IS NULL OR daily_weight_gain_grams >= 0),
    reason VARCHAR(160) CHECK (reason IS NULL OR btrim(reason) <> ''),
    author VARCHAR(20) NOT NULL CHECK (author IN ('SELLER', 'PRODUCER')),
    recorded_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_herd_events_stock_owner FOREIGN KEY (stock_account_id, producer_id)
        REFERENCES stock_accounts (id, producer_id),
    CONSTRAINT chk_herd_events_payload CHECK (
        (
            event_type = 'LOT_DECLARED'
            AND stock_account_id IS NOT NULL
            AND head_count IS NOT NULL
            AND average_weight_grams IS NOT NULL
            AND daily_weight_gain_grams IS NOT NULL
            AND target_lot_id IS NULL
            AND reason IS NULL
        )
        OR (
            event_type = 'ANIMALS_ADDED'
            AND head_count IS NOT NULL
            AND average_weight_grams IS NOT NULL
            AND target_lot_id IS NULL
            AND stock_account_id IS NULL
            AND daily_weight_gain_grams IS NULL
            AND reason IS NULL
        )
        OR (
            event_type = 'ANIMALS_REMOVED'
            AND head_count IS NOT NULL
            AND reason IS NOT NULL
            AND target_lot_id IS NULL
            AND stock_account_id IS NULL
            AND average_weight_grams IS NULL
            AND daily_weight_gain_grams IS NULL
        )
        OR (
            event_type = 'ANIMALS_TRANSFERRED'
            AND target_lot_id IS NOT NULL
            AND target_lot_id <> lot_id
            AND head_count IS NOT NULL
            AND stock_account_id IS NULL
            AND average_weight_grams IS NULL
            AND daily_weight_gain_grams IS NULL
            AND reason IS NULL
        )
        OR (
            event_type = 'LOT_STOCK_CHANGED'
            AND stock_account_id IS NOT NULL
            AND target_lot_id IS NULL
            AND head_count IS NULL
            AND average_weight_grams IS NULL
            AND daily_weight_gain_grams IS NULL
            AND reason IS NULL
        )
        OR (
            event_type = 'LOT_WEIGHT_UPDATED'
            AND average_weight_grams IS NOT NULL
            AND daily_weight_gain_grams IS NOT NULL
            AND target_lot_id IS NULL
            AND stock_account_id IS NULL
            AND head_count IS NULL
            AND reason IS NULL
        )
    )
);

CREATE TABLE consumption_metric_profiles (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    profile_id VARCHAR(64) NOT NULL CHECK (btrim(profile_id) <> ''),
    version INTEGER NOT NULL CHECK (version > 0),
    scope_type VARCHAR(20) NOT NULL CHECK (scope_type IN ('STORE_PRODUCT', 'CLIENT_STOCK')),
    product_id VARCHAR(64) NOT NULL REFERENCES products (id),
    stock_account_id VARCHAR(64),
    effective_date DATE NOT NULL,
    author VARCHAR(20) NOT NULL CHECK (author IN ('SELLER', 'PRODUCER')),
    metric_source VARCHAR(32) NOT NULL CHECK (
        metric_source IN (
            'REFERENCE_DEFAULT_ACCEPTED',
            'SELLER_METRIC',
            'CLIENT_OVERRIDE',
            'MEASURED_CHECK'
        )
    ),
    rule_description VARCHAR(240) NOT NULL CHECK (btrim(rule_description) <> ''),
    ad_libitum BOOLEAN NOT NULL,
    matter_basis VARCHAR(20) NOT NULL CHECK (matter_basis IN ('AS_FED', 'DRY_MATTER')),
    default_daily_weight_gain_grams BIGINT NOT NULL CHECK (default_daily_weight_gain_grams >= 0),
    recorded_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_metric_profile_version UNIQUE (profile_id, version),
    CONSTRAINT fk_metric_profile_stock_product FOREIGN KEY (stock_account_id, product_id)
        REFERENCES stock_accounts (id, product_id),
    CONSTRAINT chk_metric_scope CHECK (
        (
            scope_type = 'STORE_PRODUCT'
            AND stock_account_id IS NULL
            AND author = 'SELLER'
            AND metric_source IN ('REFERENCE_DEFAULT_ACCEPTED', 'SELLER_METRIC')
        )
        OR (
            scope_type = 'CLIENT_STOCK'
            AND stock_account_id IS NOT NULL
            AND metric_source IN ('CLIENT_OVERRIDE', 'MEASURED_CHECK')
        )
    )
);

CREATE TABLE consumption_metric_brackets (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    metric_profile_row_id BIGINT NOT NULL REFERENCES consumption_metric_profiles (id),
    bracket_order INTEGER NOT NULL CHECK (bracket_order >= 0),
    min_weight_grams BIGINT NOT NULL CHECK (min_weight_grams >= 0),
    max_weight_exclusive_grams BIGINT CHECK (
        max_weight_exclusive_grams IS NULL OR max_weight_exclusive_grams > min_weight_grams
    ),
    waters_formula_type VARCHAR(24) NOT NULL CHECK (
        waters_formula_type IN ('PROPORTIONAL_TO_WEIGHT', 'FIXED_PER_HEAD')
    ),
    waters_min_value BIGINT NOT NULL CHECK (waters_min_value >= 0),
    waters_max_value BIGINT NOT NULL CHECK (waters_max_value >= waters_min_value),
    dry_formula_type VARCHAR(24) NOT NULL CHECK (
        dry_formula_type IN ('PROPORTIONAL_TO_WEIGHT', 'FIXED_PER_HEAD')
    ),
    dry_min_value BIGINT NOT NULL CHECK (dry_min_value >= 0),
    dry_max_value BIGINT NOT NULL CHECK (dry_max_value >= dry_min_value),
    CONSTRAINT uq_metric_bracket_order UNIQUE (metric_profile_row_id, bracket_order)
);

CREATE TABLE lgpd_consent_events (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    producer_id VARCHAR(64) NOT NULL REFERENCES producers (id),
    status VARCHAR(16) NOT NULL CHECK (status IN ('GRANTED', 'REVOKED')),
    author VARCHAR(20) NOT NULL CHECK (author IN ('PRODUCER')),
    note VARCHAR(240),
    recorded_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_app_users_producer ON app_users (producer_id);
CREATE INDEX idx_stock_accounts_producer ON stock_accounts (producer_id);
CREATE INDEX idx_stock_events_account_date ON stock_events (stock_account_id, event_date, event_id);
CREATE INDEX idx_herd_events_producer_date ON herd_events (producer_id, effective_date, event_id);
CREATE INDEX idx_metric_profiles_product ON consumption_metric_profiles (scope_type, product_id, effective_date);
CREATE INDEX idx_metric_profiles_stock ON consumption_metric_profiles (scope_type, stock_account_id, effective_date);
CREATE INDEX idx_lgpd_consent_producer_id ON lgpd_consent_events (producer_id, id DESC);

CREATE OR REPLACE FUNCTION reject_append_only_mutation()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Tabela % é append-only; % não é permitido.', TG_TABLE_NAME, TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_stock_events_append_only
BEFORE UPDATE OR DELETE ON stock_events
FOR EACH ROW EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_herd_events_append_only
BEFORE UPDATE OR DELETE ON herd_events
FOR EACH ROW EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_consumption_metric_profiles_append_only
BEFORE UPDATE OR DELETE ON consumption_metric_profiles
FOR EACH ROW EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_consumption_metric_brackets_append_only
BEFORE UPDATE OR DELETE ON consumption_metric_brackets
FOR EACH ROW EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_lgpd_consent_events_append_only
BEFORE UPDATE OR DELETE ON lgpd_consent_events
FOR EACH ROW EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_stock_events_no_truncate
BEFORE TRUNCATE ON stock_events
FOR EACH STATEMENT EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_herd_events_no_truncate
BEFORE TRUNCATE ON herd_events
FOR EACH STATEMENT EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_consumption_metric_profiles_no_truncate
BEFORE TRUNCATE ON consumption_metric_profiles
FOR EACH STATEMENT EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_consumption_metric_brackets_no_truncate
BEFORE TRUNCATE ON consumption_metric_brackets
FOR EACH STATEMENT EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_lgpd_consent_events_no_truncate
BEFORE TRUNCATE ON lgpd_consent_events
FOR EACH STATEMENT EXECUTE FUNCTION reject_append_only_mutation();
