-- Existing totals cannot be split reliably using today's rate rules. Keep legacy details unknown.
ALTER TABLE bookings
    ADD COLUMN base_price_per_night NUMERIC(15, 2),
    ADD COLUMN nightly_rates NUMERIC(15, 2)[],
    ADD CONSTRAINT ck_bookings_nightly_rates CHECK (
        (base_price_per_night IS NULL AND nightly_rates IS NULL) OR
        (base_price_per_night IS NOT NULL AND base_price_per_night >= 0
            AND nightly_rates IS NOT NULL AND cardinality(nightly_rates) BETWEEN 1 AND 366
            AND array_position(nightly_rates, NULL) IS NULL AND 0 <= ALL(nightly_rates))
    );
