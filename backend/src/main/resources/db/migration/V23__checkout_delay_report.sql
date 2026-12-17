-- A handover note is separate from the reason recorded at actual checkout.
ALTER TABLE booking_check_ins
    ADD COLUMN delay_reason VARCHAR(500),
    ADD COLUMN delay_reported_at TIMESTAMPTZ,
    ADD COLUMN delay_reported_by BIGINT REFERENCES app_users(id),
    ADD CONSTRAINT ck_checkout_delay_report CHECK (
        (delay_reason IS NULL AND delay_reported_at IS NULL AND delay_reported_by IS NULL)
        OR (delay_reason IS NOT NULL AND btrim(delay_reason) <> ''
            AND delay_reported_at IS NOT NULL AND delay_reported_by IS NOT NULL
            AND delay_reported_at >= checked_in_at)
    );
