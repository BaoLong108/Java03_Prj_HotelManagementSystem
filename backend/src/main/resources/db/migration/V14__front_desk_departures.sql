-- Preserve earlier arrivals. A planned departure is not proof that a guest left.
ALTER TABLE booking_check_ins
    ADD COLUMN early_reason VARCHAR(500),
    ADD COLUMN checked_out_at TIMESTAMPTZ,
    ADD COLUMN checked_out_by BIGINT REFERENCES app_users(id),
    ADD COLUMN late_reason VARCHAR(500),
    ADD CONSTRAINT ck_arrival_reason CHECK (early_reason IS NULL OR btrim(early_reason) <> ''),
    ADD CONSTRAINT ck_departure_reason CHECK (late_reason IS NULL OR btrim(late_reason) <> ''),
    ADD CONSTRAINT ck_desk_departure CHECK (
        (checked_out_at IS NULL AND checked_out_by IS NULL AND late_reason IS NULL)
        OR (checked_out_at IS NOT NULL AND checked_out_by IS NOT NULL AND checked_out_at >= checked_in_at)
    );

-- V12 could have multiple historical arrivals for one room. New writes serialize on physical_rooms.
CREATE INDEX ix_open_room_visits ON booking_check_ins(physical_room_id) WHERE checked_out_at IS NULL;
