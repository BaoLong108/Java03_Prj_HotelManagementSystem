-- Login identity stays on app_users. A null override uses the registration address.
ALTER TABLE customer_profiles ADD COLUMN notification_email VARCHAR(255);
ALTER TABLE booking_confirmation_mail ADD COLUMN recipient_email VARCHAR(255);

-- Freeze the recipient in the payment transaction. Never redirect an old QR to a new address.
-- Pre-migration rows have no recorded recipient and require an explicit customer request.
CREATE OR REPLACE FUNCTION enqueue_booking_confirmation_mail() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status = 'CONFIRMED' AND OLD.status = 'PENDING_PAYMENT' THEN
        INSERT INTO booking_confirmation_mail(booking_id, recipient_email)
        SELECT NEW.id, COALESCE(p.notification_email, u.email)
        FROM app_users u LEFT JOIN customer_profiles p ON p.user_id=u.id
        WHERE u.id=NEW.customer_id
        ON CONFLICT DO NOTHING;
    END IF;
    RETURN NEW;
END;
$$;
