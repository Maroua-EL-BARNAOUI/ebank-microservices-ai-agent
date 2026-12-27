ALTER TABLE credit_request ADD COLUMN submission_id UUID UNIQUE;
ALTER TABLE credit_request ADD CONSTRAINT telegram_submission_requires_id CHECK (
    (channel = 'ANGULAR' AND submission_id IS NULL) OR (channel = 'TELEGRAM' AND submission_id IS NOT NULL)
);
