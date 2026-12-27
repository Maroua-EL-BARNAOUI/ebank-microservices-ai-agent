CREATE TABLE credit_request (
    reference UUID PRIMARY KEY,
    client_id VARCHAR(255) NOT NULL,
    amount NUMERIC(11, 2) NOT NULL CHECK (amount > 0),
    duration_months INTEGER NOT NULL CHECK (duration_months BETWEEN 1 AND 360),
    channel VARCHAR(8) NOT NULL CHECK (channel IN ('ANGULAR', 'TELEGRAM')),
    status VARCHAR(8) NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'REFUSED')),
    reason VARCHAR(500),
    submitted_at TIMESTAMP WITH TIME ZONE NOT NULL,
    decided_at TIMESTAMP WITH TIME ZONE,
    CHECK (
        (status = 'PENDING' AND reason IS NULL AND decided_at IS NULL)
        OR (status IN ('ACCEPTED', 'REFUSED') AND reason IS NOT NULL AND decided_at >= submitted_at
            AND decided_at IS NOT NULL AND LENGTH(TRIM(reason)) > 0)
    )
);

CREATE INDEX credit_request_by_client ON credit_request (client_id, submitted_at DESC, reference);
CREATE INDEX credit_request_by_submission ON credit_request (submitted_at DESC, reference);
