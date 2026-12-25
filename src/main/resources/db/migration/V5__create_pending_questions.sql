-- The primary key allows at most one open question per user (BR-05)
CREATE TABLE pending_questions (
    user_id      BIGINT      PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    kind         VARCHAR(20) NOT NULL
        CHECK (kind IN ('AMOUNT', 'LARGE_ENTRY', 'EDIT_LINE', 'LARGE_EDIT')),
    -- The message to record after the answer; for AMOUNT the amount belongs between the two texts
    message_date DATE,
    text_before  TEXT,
    text_after   TEXT,
    amount       BIGINT,
    -- The entry to edit after the answer
    event_id     BIGINT REFERENCES inbound_events (id),
    line_no      INT,
    expires_at   TIMESTAMPTZ NOT NULL
);

-- The bot does not overwrite what the user changed on the web
ALTER TABLE ledger_entries ADD COLUMN changed_on_web BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_ledger_entries_user_event ON ledger_entries (user_id, event_id) WHERE event_id IS NOT NULL;
