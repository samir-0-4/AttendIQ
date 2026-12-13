ALTER TABLE institution_settings
    ADD COLUMN IF NOT EXISTS automatic_biometric_checkin_enabled BOOLEAN NOT NULL DEFAULT FALSE;
