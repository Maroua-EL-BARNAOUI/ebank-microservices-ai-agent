CREATE TABLE credit_notification (
    event_id UUID PRIMARY KEY,
    reference UUID NOT NULL,
    client_id VARCHAR(255) NOT NULL,
    status VARCHAR(8) NOT NULL CHECK (status IN ('ACCEPTED', 'REFUSED')),
    reason VARCHAR(500) NOT NULL,
    decided_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX credit_notification_by_client ON credit_notification (client_id, decided_at DESC, event_id);
