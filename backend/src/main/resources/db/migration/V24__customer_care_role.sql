ALTER TABLE roles DROP CONSTRAINT ck_roles_code;
ALTER TABLE roles ADD CONSTRAINT ck_roles_code CHECK (code IN ('CUSTOMER','STAFF','ADMIN','CSKH'));
INSERT INTO roles (code, description) VALUES ('CSKH', 'Chăm sóc khách hàng');

-- Keep the messages and closed history. Reopen the queue for conversations
-- whose former operator no longer has permission to answer.
UPDATE support_conversations c
SET status='WAITING_STAFF', assigned_staff_id=NULL, accepted_at=NULL, staff_read_id=0, updated_at=now()
WHERE c.status='STAFF_ACTIVE' AND NOT EXISTS (
    SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
    WHERE ur.user_id=c.assigned_staff_id AND r.code IN ('ADMIN','CSKH')
);
