-- Existing closed stays predate the cleaning workflow. Only new departures create tasks.
CREATE TABLE housekeeping_tasks (
    booking_id BIGINT PRIMARY KEY REFERENCES booking_check_ins(booking_id) ON DELETE CASCADE,
    physical_room_id BIGINT NOT NULL REFERENCES physical_rooms(id),
    queued_at TIMESTAMPTZ NOT NULL,
    started_at TIMESTAMPTZ,
    started_by BIGINT REFERENCES app_users(id),
    finished_at TIMESTAMPTZ,
    finished_by BIGINT REFERENCES app_users(id),
    CHECK ((started_by IS NULL) = (started_at IS NULL)),
    CHECK ((finished_by IS NULL) = (finished_at IS NULL)),
    CHECK (finished_at IS NULL OR started_at IS NOT NULL)
);
CREATE INDEX ix_housekeeping_pending ON housekeeping_tasks(physical_room_id) WHERE finished_at IS NULL;

CREATE TABLE service_menu (
    id BIGSERIAL PRIMARY KEY,
    category VARCHAR(24) NOT NULL CHECK (category IN ('FOOD','DRINK','LAUNDRY','TRANSFER')),
    title VARCHAR(100) NOT NULL CHECK (btrim(title) <> ''),
    unit_price BIGINT NOT NULL CHECK (unit_price BETWEEN 5000 AND 100000000),
    active BOOLEAN NOT NULL DEFAULT TRUE
);
INSERT INTO service_menu(category, title, unit_price) VALUES
    ('FOOD','Bữa sáng tại phòng',120000), ('FOOD','Cơm gà',95000),
    ('DRINK','Cà phê sữa',45000), ('DRINK','Nước cam tươi',55000),
    ('LAUNDRY','Giặt sấy (kg)',60000), ('TRANSFER','Đưa đón sân bay (chuyến)',350000);

-- Separate from room payments: service receipts never confirm a booking or earn room points.
CREATE TABLE folio_payments (
    id BIGSERIAL PRIMARY KEY,
    booking_id BIGINT NOT NULL REFERENCES booking_check_ins(booking_id) ON DELETE CASCADE,
    reference VARCHAR(50) NOT NULL UNIQUE,
    amount BIGINT NOT NULL CHECK (amount > 0),
    method VARCHAR(12) NOT NULL CHECK (method IN ('CASH','VNPAY')),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','SUCCEEDED','FAILED','REVIEW_REQUIRED')),
    created_at TIMESTAMPTZ NOT NULL,
    created_by BIGINT NOT NULL REFERENCES app_users(id),
    checkout_url TEXT,
    expires_at TIMESTAMPTZ,
    received_at TIMESTAMPTZ,
    provider_transaction_id VARCHAR(100) UNIQUE,
    response_code VARCHAR(2),
    transaction_status VARCHAR(2),
    released_by BIGINT REFERENCES app_users(id),
    released_at TIMESTAMPTZ,
    UNIQUE(booking_id,id),
    CHECK ((method='CASH' AND status='SUCCEEDED') OR
           (method='VNPAY' AND checkout_url IS NOT NULL AND expires_at IS NOT NULL))
);
CREATE UNIQUE INDEX uq_folio_pending ON folio_payments(booking_id) WHERE status='PENDING';

CREATE TABLE stay_orders (
    id BIGSERIAL PRIMARY KEY,
    booking_id BIGINT NOT NULL REFERENCES booking_check_ins(booking_id) ON DELETE CASCADE,
    request_key UUID NOT NULL,
    menu_id BIGINT REFERENCES service_menu(id),
    category VARCHAR(24) NOT NULL CHECK (category IN ('FOOD','DRINK','LAUNDRY','TRANSFER','MINIBAR','EXTRA')),
    title VARCHAR(100) NOT NULL CHECK (btrim(title) <> ''),
    unit_price BIGINT NOT NULL CHECK (unit_price BETWEEN 1 AND 100000000),
    quantity INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 30),
    note VARCHAR(300) NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('REQUESTED','PREPARING','DELIVERED','CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL,
    created_by BIGINT NOT NULL REFERENCES app_users(id),
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by BIGINT NOT NULL REFERENCES app_users(id),
    payment_id BIGINT,
    FOREIGN KEY (booking_id,payment_id) REFERENCES folio_payments(booking_id,id),
    UNIQUE(booking_id,request_key),
    CHECK (payment_id IS NULL OR status='DELIVERED')
);

CREATE TABLE stay_reviews (
    booking_id BIGINT PRIMARY KEY REFERENCES booking_check_ins(booking_id) ON DELETE CASCADE,
    id BIGSERIAL UNIQUE NOT NULL,
    room_type_id BIGINT NOT NULL REFERENCES room_types(id),
    rating INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 5),
    body VARCHAR(1000) NOT NULL CHECK (btrim(body) <> ''),
    submitted_at TIMESTAMPTZ NOT NULL,
    reply VARCHAR(1000),
    replied_by BIGINT REFERENCES app_users(id),
    replied_at TIMESTAMPTZ,
    hidden BOOLEAN NOT NULL DEFAULT FALSE,
    moderated_by BIGINT REFERENCES app_users(id),
    moderated_at TIMESTAMPTZ
);
CREATE INDEX ix_reviews_room_type ON stay_reviews(room_type_id,id DESC) WHERE NOT hidden;
CREATE TABLE review_photos (
    review_id BIGINT NOT NULL REFERENCES stay_reviews(id) ON DELETE CASCADE,
    position SMALLINT NOT NULL CHECK (position BETWEEN 0 AND 2),
    content_type TEXT NOT NULL CHECK (content_type IN ('image/jpeg','image/png')),
    image_data BYTEA NOT NULL,
    PRIMARY KEY(review_id,position)
);
