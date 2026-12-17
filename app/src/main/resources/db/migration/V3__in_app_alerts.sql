ALTER TABLE app_users
    ADD CONSTRAINT uq_app_users_id_role UNIQUE (id, role);

CREATE TABLE alert_acknowledgements (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stock_account_id VARCHAR(64) NOT NULL REFERENCES stock_accounts (id),
    recipient_role VARCHAR(20) NOT NULL CHECK (recipient_role IN ('SELLER', 'PRODUCER')),
    acknowledged_by_user_id VARCHAR(64) NOT NULL,
    alert_category VARCHAR(32) NOT NULL CHECK (
        alert_category IN (
            'STOCK_DEPLETED',
            'REORDER_POINT_REACHED',
            'UNRESOLVED_INCONSISTENCY',
            'DATA_PENDING'
        )
    ),
    condition_fingerprint VARCHAR(128) NOT NULL CHECK (btrim(condition_fingerprint) <> ''),
    as_of_date DATE NOT NULL,
    note VARCHAR(240) CHECK (note IS NULL OR btrim(note) <> ''),
    recorded_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_alert_ack_user_role FOREIGN KEY (acknowledged_by_user_id, recipient_role)
        REFERENCES app_users (id, role)
);

CREATE INDEX idx_alert_ack_account_role_fp
    ON alert_acknowledgements (stock_account_id, recipient_role, condition_fingerprint, id DESC);

CREATE INDEX idx_alert_ack_account_role_id
    ON alert_acknowledgements (stock_account_id, recipient_role, id DESC);

CREATE TRIGGER trg_alert_acknowledgements_append_only
BEFORE UPDATE OR DELETE ON alert_acknowledgements
FOR EACH ROW EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER trg_alert_acknowledgements_no_truncate
BEFORE TRUNCATE ON alert_acknowledgements
FOR EACH STATEMENT EXECUTE FUNCTION reject_append_only_mutation();
