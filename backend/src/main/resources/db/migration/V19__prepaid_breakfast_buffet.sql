-- Existing reservations have no prepaid breakfasts. Dates are hotel-local mornings.
ALTER TABLE bookings
    ADD COLUMN buffet_guests smallint NOT NULL DEFAULT 0,
    ADD COLUMN buffet_dates date[] NOT NULL DEFAULT '{}',
    ADD COLUMN buffet_unit_price numeric(15,2) NOT NULL DEFAULT 0;

CREATE FUNCTION valid_buffet_dates(dates date[], arrival date, departure date)
RETURNS boolean LANGUAGE sql IMMUTABLE STRICT AS $$
    SELECT count(*) = count(DISTINCT d) AND COALESCE(bool_and(d > arrival AND d <= departure), true)
    FROM unnest(dates) d
$$;

ALTER TABLE bookings
    ADD COLUMN buffet_amount numeric(15,2) GENERATED ALWAYS AS
        (buffet_unit_price * buffet_guests * cardinality(buffet_dates)) STORED,
    ADD CONSTRAINT ck_bookings_buffet CHECK (
        (buffet_guests = 0 AND cardinality(buffet_dates) = 0 AND buffet_unit_price = 0)
        OR (buffet_guests BETWEEN 1 AND guest_count AND buffet_unit_price > 0
            AND cardinality(buffet_dates) > 0 AND valid_buffet_dates(buffet_dates,
                (start_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date, (end_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date))
    );

ALTER TABLE bookings DROP CONSTRAINT ck_bookings_amounts;
ALTER TABLE bookings ADD CONSTRAINT ck_bookings_amounts CHECK (
    base_amount >= 0 AND discount_rate >= 0 AND discount_rate < 1
    AND discount_amount >= 0 AND discount_amount <= base_amount
    AND voucher_discount_amount BETWEEN 0 AND base_amount - discount_amount + buffet_amount
    AND payable_amount = base_amount - discount_amount + buffet_amount - voucher_discount_amount
);
