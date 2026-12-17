-- Existing inventory, stays and snapshots remain at the original riverside hotel.
CREATE TABLE hotels (
    code VARCHAR(2) PRIMARY KEY,
    name VARCHAR(80) NOT NULL UNIQUE
);
INSERT INTO hotels (code,name) VALUES
    ('SH','Sông Hàn'), ('MK','Mỹ Khê'), ('HN','Hà Nội'),
    ('NT','Nha Trang'), ('VT','Vũng Tàu'), ('SG','Sài Gòn');

ALTER TABLE room_types ADD COLUMN hotel_code VARCHAR(2) NOT NULL DEFAULT 'SH' REFERENCES hotels(code);
ALTER TABLE app_users ADD COLUMN staff_hotel_code VARCHAR(2) REFERENCES hotels(code);
UPDATE app_users SET staff_hotel_code='SH' WHERE id IN
    (SELECT ur.user_id FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE r.code='STAFF');

-- Separate rate calendars, galleries and inventory. Rates below are sample VND rates per night.
WITH locations(hotel, multiplier, area) AS (VALUES
    ('MK', 1.50, 'Dọc bờ biển Mỹ Khê, Đà Nẵng'),
    ('HN', 1.10, 'Cạnh hồ Hoàn Kiếm, Hà Nội'),
    ('NT', 1.40, 'Ven vịnh Nha Trang'),
    ('VT', 1.20, 'Bên Bãi Sau, Vũng Tàu'),
    ('SG', 1.30, 'Trung tâm TP. Hồ Chí Minh')
), categories(code,label,summary,guests,rate,floor_no,stock) AS (VALUES
    ('STANDARD','Standard','Phòng đôi ấm cúng',2,800000,1,4),
    ('DELUXE','Deluxe','Phòng sang trọng với giường king',2,1200000,2,4),
    ('SUITE','Suite','Không gian nghỉ ngơi với phòng khách riêng',3,2500000,3,2),
    ('FAMILY','Family','Không gian rộng rãi cho cả gia đình',4,1800000,4,3),
    ('PENTHOUSE','Penthouse','Căn hộ tầng cao với tầm nhìn rộng mở',4,5000000,10,1)
), added AS (
    INSERT INTO room_types (hotel_code, code, name, description, max_occupancy, base_price_per_night, amenities)
    SELECT l.hotel, l.hotel || '_' || c.code, c.label || ' · ' || h.name,
           c.summary || '. ' || l.area || '.', c.guests, c.rate * l.multiplier,
           ARRAY['Wi-Fi','Điều hòa','Minibar','Két an toàn']
    FROM locations l JOIN hotels h ON h.code=l.hotel CROSS JOIN categories c
    RETURNING id, code, hotel_code
)
INSERT INTO physical_rooms(room_type_id,room_number,floor_number,is_active)
SELECT a.id, a.hotel_code || '-' || c.floor_no || lpad(n::text,2,'0'), c.floor_no, TRUE
FROM added a JOIN categories c ON a.code=a.hotel_code || '_' || c.code
CROSS JOIN LATERAL generate_series(1,c.stock) AS n;
