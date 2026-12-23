-- Lieu du travail à faire : HOME (à la maison) ou SCHOOL (dans l'établissement).
-- Les devoirs existants prennent HOME sans intervention. Idempotent : peut être rejoué.
ALTER TABLE diary.homework
    ADD COLUMN IF NOT EXISTS location VARCHAR(16) NOT NULL DEFAULT 'HOME';

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'homework_location_check') THEN
        ALTER TABLE diary.homework
            ADD CONSTRAINT homework_location_check CHECK (location IN ('HOME', 'SCHOOL'));
    END IF;
END $$;
