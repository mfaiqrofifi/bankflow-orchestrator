CREATE TABLE account_mutations (
    id UUID PRIMARY KEY,
    transaction_reference VARCHAR(100) NOT NULL,
    account_number VARCHAR(20) NOT NULL,
    mutation_type VARCHAR(10) NOT NULL,
    amount BIGINT NOT NULL CHECK (amount > 0),
    previous_balance BIGINT NOT NULL,
    current_balance BIGINT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_account_mutation
        UNIQUE (transaction_reference, account_number, mutation_type)
);
