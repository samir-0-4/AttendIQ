ALTER TABLE institution_settings
    ADD COLUMN early_opening_minutes INT NOT NULL DEFAULT 15 CHECK (early_opening_minutes BETWEEN 0 AND 120);
ALTER TABLE institution_settings ADD COLUMN auto_close_sessions BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE institution_settings ADD COLUMN finalize_unmarked_as_absent BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE lecture_sessions ADD COLUMN generated_for_date DATE;

-- Preserve existing duplicate sessions and their records. Assign the generation key to the original row only.
UPDATE lecture_sessions AS target
SET generated_for_date = target.session_date
WHERE target.timetable_id IS NOT NULL AND target.id = (
    SELECT MIN(original.id)
    FROM lecture_sessions AS original
    WHERE original.timetable_id = target.timetable_id AND original.session_date = target.session_date
);

ALTER TABLE lecture_sessions
    ADD CONSTRAINT uq_lecture_session_generation UNIQUE (timetable_id, generated_for_date);
