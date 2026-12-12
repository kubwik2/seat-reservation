ALTER TABLE reservations
    ADD COLUMN idempotency_key VARCHAR(128);

CREATE UNIQUE INDEX uq_reservations_idempotency_key
    ON reservations (idempotency_key)
    WHERE idempotency_key IS NOT NULL;