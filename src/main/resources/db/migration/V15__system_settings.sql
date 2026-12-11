-- V15: System settings changed from Admin → System settings. Only values that differ from
-- application.properties are stored; a missing row means "use the file default". Secrets (the SMTP
-- password) are stored AES-encrypted.

CREATE TABLE system_setting (
    setting_key  VARCHAR(120)   PRIMARY KEY,
    value        VARCHAR(2000)  NOT NULL,
    encrypted    BOOLEAN        NOT NULL DEFAULT FALSE,
    updated_at   TIMESTAMPTZ    NOT NULL,
    updated_by   VARCHAR(100)   NOT NULL
);

INSERT INTO permission (code, group_name, description, sort_order) VALUES
    ('SYSTEM_SETTINGS', 'Organization', 'Change system settings: password policy, sessions, email server, reminders, OCR, uploads', 150);

INSERT INTO role_permission (role_id, permission_code)
SELECT r.id, p.code FROM role r CROSS JOIN permission p WHERE r.code = 'ADMIN'
ON CONFLICT DO NOTHING;

UPDATE app_user SET access_stamp = access_stamp + 1;
