CREATE TABLE IF NOT EXISTS foundation_heartbeat (
    id INTEGER PRIMARY KEY,
    description TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO foundation_heartbeat (id, description)
VALUES (1, 'Phase 0 foundation migration verified')
ON CONFLICT (id) DO NOTHING;
