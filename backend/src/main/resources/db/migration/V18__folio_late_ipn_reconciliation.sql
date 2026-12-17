-- Record external resolution of a late successful IPN without reassigning settled charges.
ALTER TABLE folio_payments
    ADD COLUMN resolution_note VARCHAR(600),
    ADD COLUMN resolved_by BIGINT REFERENCES app_users(id),
    ADD COLUMN resolved_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_folio_resolution CHECK (
        (resolution_note IS NULL AND resolved_by IS NULL AND resolved_at IS NULL)
        OR (status='REVIEW_REQUIRED' AND resolution_note IS NOT NULL AND btrim(resolution_note)<>''
            AND resolved_by IS NOT NULL AND resolved_at IS NOT NULL)
    );
