CREATE TABLE shipping_reconciliation_settings (
    id TINYINT UNSIGNED NOT NULL,
    enabled TINYINT NOT NULL DEFAULT 1,
    interval_minutes INT UNSIGNED NOT NULL DEFAULT 10,
    batch_size INT UNSIGNED NOT NULL DEFAULT 100,
    last_started_at DATETIME NULL,
    last_completed_at DATETIME NULL,
    next_run_at DATETIME NULL,
    last_attempted INT UNSIGNED NOT NULL DEFAULT 0,
    last_succeeded INT UNSIGNED NOT NULL DEFAULT 0,
    last_failed INT UNSIGNED NOT NULL DEFAULT 0,
    last_error VARCHAR(1000) NULL,
    lease_until DATETIME NULL,
    updated_by BIGINT UNSIGNED NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

INSERT INTO shipping_reconciliation_settings(
    id,enabled,interval_minutes,batch_size,next_run_at,updated_at)
VALUES(1,1,10,100,UTC_TIMESTAMP(),UTC_TIMESTAMP());

ALTER TABLE shipments
    ADD COLUMN last_reconciled_at DATETIME NULL AFTER provider_response,
    ADD COLUMN next_reconcile_at DATETIME NULL AFTER last_reconciled_at,
    ADD COLUMN reconciliation_failure_count INT UNSIGNED NOT NULL DEFAULT 0 AFTER next_reconcile_at,
    ADD COLUMN last_reconcile_error VARCHAR(1000) NULL AFTER reconciliation_failure_count,
    ADD KEY idx_shipments_reconciliation(provider,status,next_reconcile_at);

UPDATE shipments
SET next_reconcile_at=UTC_TIMESTAMP()
WHERE provider='SHIPROCKET' AND awb_code IS NOT NULL;
