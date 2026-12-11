-- V14: Employees with their monthly salary. Each employee is linked to a party of type EMPLOYEE,
-- so cheques (salary or any other amount) are written to them through the normal issued-cheque flow.

ALTER TABLE party DROP CONSTRAINT ck_party_type;
ALTER TABLE party ADD CONSTRAINT ck_party_type CHECK (party_type IN ('CUSTOMER', 'SUPPLIER', 'BOTH', 'EMPLOYEE'));

CREATE TABLE employee (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    company_id           BIGINT         NOT NULL REFERENCES company (id),
    branch_id            BIGINT         NOT NULL REFERENCES branch (id),
    party_id             BIGINT         NOT NULL REFERENCES party (id),
    code                 VARCHAR(16)    NOT NULL,
    full_name            VARCHAR(150)   NOT NULL,
    designation          VARCHAR(100),
    department           VARCHAR(100),
    phone                VARCHAR(50),
    email                VARCHAR(150),
    join_date            DATE,
    bank_branch_id       BIGINT         REFERENCES bank_branch (id),
    bank_account_number  VARCHAR(30),
    monthly_salary       NUMERIC(18, 2) NOT NULL DEFAULT 0,
    active               BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at           TIMESTAMPTZ    NOT NULL,
    created_by           VARCHAR(100)   NOT NULL,
    updated_at           TIMESTAMPTZ    NOT NULL,
    updated_by           VARCHAR(100)   NOT NULL,
    version              BIGINT         NOT NULL DEFAULT 0,
    deleted              BOOLEAN        NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_employee_salary CHECK (monthly_salary >= 0)
);
CREATE UNIQUE INDEX ux_employee_code ON employee (company_id, upper(code)) WHERE deleted = FALSE;
CREATE UNIQUE INDEX ux_employee_party ON employee (party_id);
CREATE INDEX ix_employee_branch ON employee (company_id, branch_id, lower(full_name));

INSERT INTO permission (code, group_name, description, sort_order) VALUES
    ('EMPLOYEE_VIEW',   'Employees', 'View employees, their salary and the cheques written to them', 800),
    ('EMPLOYEE_MANAGE', 'Employees', 'Add and change employees and their salary', 810);

INSERT INTO role_permission (role_id, permission_code)
SELECT r.id, p.code FROM role r CROSS JOIN permission p WHERE r.code = 'ADMIN'
ON CONFLICT DO NOTHING;

INSERT INTO role_permission (role_id, permission_code)
SELECT r.id, x.perm
FROM role r
JOIN (VALUES ('ACCOUNTS_MANAGER', 'EMPLOYEE_VIEW'), ('ACCOUNTS_MANAGER', 'EMPLOYEE_MANAGE'),
             ('CASHIER', 'EMPLOYEE_VIEW'),
             ('AUDITOR', 'EMPLOYEE_VIEW'))
     AS x (role_code, perm) ON x.role_code = r.code
ON CONFLICT DO NOTHING;

UPDATE app_user SET access_stamp = access_stamp + 1;
