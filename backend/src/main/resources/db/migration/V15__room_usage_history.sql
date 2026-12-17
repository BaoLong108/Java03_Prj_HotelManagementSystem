-- Extend the existing arrival/departure record. Old rows have no structured reason.
ALTER TABLE booking_check_ins
    ADD COLUMN scheduled_in_at TIMESTAMPTZ,
    ADD COLUMN scheduled_out_at TIMESTAMPTZ,
    ADD COLUMN room_number_at_check_in VARCHAR(30),
    ADD COLUMN early_reason_code VARCHAR(32);

UPDATE booking_check_ins c
SET scheduled_in_at = b.start_at,
    scheduled_out_at = b.end_at,
    room_number_at_check_in = r.room_number,
    early_reason_code = CASE WHEN c.checked_in_at < b.start_at THEN 'LEGACY' END
FROM bookings b, physical_rooms r
WHERE c.booking_id = b.id AND c.physical_room_id = r.id;

ALTER TABLE booking_check_ins
    ALTER COLUMN scheduled_in_at SET NOT NULL,
    ALTER COLUMN scheduled_out_at SET NOT NULL,
    ALTER COLUMN room_number_at_check_in SET NOT NULL,
    ADD COLUMN check_in_type TEXT GENERATED ALWAYS AS
        (CASE WHEN checked_in_at < scheduled_in_at THEN 'EARLY' ELSE 'NORMAL' END) STORED,
    ADD CONSTRAINT ck_room_usage_reason CHECK (
        (checked_in_at >= scheduled_in_at AND early_reason_code IS NULL)
        OR (checked_in_at < scheduled_in_at AND early_reason_code IS NOT NULL AND
            (early_reason_code = 'LEGACY' OR
                (early_reason_code IN ('EARLY_TRANSPORT', 'GUEST_REQUEST', 'HOTEL_ARRANGEMENT', 'OTHER')
                    AND early_reason IS NOT NULL AND char_length(btrim(early_reason)) BETWEEN 10 AND 500)))
    );

CREATE INDEX ix_room_usage_history ON booking_check_ins (physical_room_id, checked_in_at DESC);
CREATE INDEX ix_room_usage_time ON booking_check_ins (checked_in_at DESC, booking_id DESC);
