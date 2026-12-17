-- Only the processed menu thumbnail is kept. Existing services have no photo.
ALTER TABLE service_menu ADD COLUMN image_jpeg BYTEA;
