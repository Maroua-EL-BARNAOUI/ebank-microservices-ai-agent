CREATE TABLE credit_outbox (
    seq BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id UUID NOT NULL UNIQUE,
    reference UUID NOT NULL,
    event_type VARCHAR(16) NOT NULL CHECK (event_type IN ('CREDIT_CREATED', 'CREDIT_DECIDED')),
    payload TEXT NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE,
    UNIQUE (reference, event_type)
);

CREATE INDEX credit_outbox_pending ON credit_outbox (seq) WHERE published_at IS NULL;
CREATE INDEX credit_outbox_pending_reference ON credit_outbox (reference, seq) WHERE published_at IS NULL;
