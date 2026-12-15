-- A pre-arrival request is not proof that the guest has arrived.
CREATE TABLE booking_check_ins (
    booking_id BIGINT PRIMARY KEY REFERENCES bookings(id),
    physical_room_id BIGINT NOT NULL REFERENCES physical_rooms(id),
    checked_in_by BIGINT NOT NULL REFERENCES app_users(id),
    checked_in_at TIMESTAMPTZ NOT NULL,
    source VARCHAR(10) NOT NULL CHECK (source IN ('QR', 'MANUAL'))
);

-- A pending request becomes moot once the guest is received at the desk.
ALTER TABLE check_in_requests
    DROP CONSTRAINT ck_check_in_request_status,
    DROP CONSTRAINT ck_check_in_request_review,
    ADD CONSTRAINT ck_check_in_request_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'INVALIDATED')),
    ADD CONSTRAINT ck_check_in_request_review CHECK (
        (status IN ('APPROVED', 'REJECTED') AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
        OR (status IN ('PENDING', 'CANCELLED', 'INVALIDATED') AND reviewed_by IS NULL AND reviewed_at IS NULL)
    );
