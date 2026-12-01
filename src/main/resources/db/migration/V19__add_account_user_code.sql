-- V19: Add unique 6-digit user_code to accounts for friend lookup and requests

ALTER TABLE accounts ADD COLUMN IF NOT EXISTS user_code VARCHAR(6);

DO $$
DECLARE
    rec RECORD;
    candidate VARCHAR(6);
BEGIN
    FOR rec IN SELECT id FROM accounts WHERE user_code IS NULL LOOP
        LOOP
            candidate := (100000 + FLOOR(RANDOM() * 900000)::INT)::TEXT;
            EXIT WHEN NOT EXISTS (SELECT 1 FROM accounts WHERE user_code = candidate);
        END LOOP;
        UPDATE accounts SET user_code = candidate WHERE id = rec.id;
    END LOOP;
END $$;

ALTER TABLE accounts ALTER COLUMN user_code SET NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uq_accounts_user_code'
    ) THEN
        ALTER TABLE accounts ADD CONSTRAINT uq_accounts_user_code UNIQUE (user_code);
    END IF;
END $$;
