CREATE TABLE accounts (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(200),
    plan          VARCHAR(20)  NOT NULL DEFAULT 'FREE',
    created_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_accounts_email UNIQUE (email)
);

-- Whoever runs this server. The name is not an email address, so nobody can sign up with it, and
-- the password comes from LOGIN_PASSWORD. Everything saved so far belongs to this account.
INSERT INTO accounts (email, plan, created_at) VALUES ('operator', 'UNLIMITED', CURRENT_TIMESTAMP(6));

ALTER TABLE monitors ADD COLUMN owner_id BIGINT;
UPDATE monitors SET owner_id = (SELECT id FROM accounts WHERE email = 'operator');
ALTER TABLE monitors MODIFY COLUMN owner_id BIGINT NOT NULL;

CREATE INDEX idx_monitors_owner ON monitors (owner_id);
ALTER TABLE monitors ADD CONSTRAINT fk_monitors_owner
    FOREIGN KEY (owner_id) REFERENCES accounts (id) ON DELETE CASCADE;
