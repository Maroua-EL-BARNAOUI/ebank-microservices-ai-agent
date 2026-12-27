CREATE TABLE telegram_link (
    client_id VARCHAR(255) PRIMARY KEY,
    telegram_id VARCHAR(20) UNIQUE,
    code_digest VARCHAR(64) UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE,
    CHECK ((telegram_id IS NOT NULL AND code_digest IS NULL AND expires_at IS NULL)
        OR (telegram_id IS NULL AND code_digest IS NOT NULL AND expires_at IS NOT NULL))
);
