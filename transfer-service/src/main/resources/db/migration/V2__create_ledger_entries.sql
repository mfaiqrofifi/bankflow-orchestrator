CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    transfer_id UUID NOT NULL,
    account_number VARCHAR(20) NOT NULL,
    entry_type VARCHAR(10) NOT NULL,
    amount BIGINT NOT NULL CHECK (amount > 0),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ledger_transfer
        FOREIGN KEY (transfer_id) REFERENCES transfers(id)
);

CREATE INDEX idx_ledger_entries_transfer_id ON ledger_entries(transfer_id);
