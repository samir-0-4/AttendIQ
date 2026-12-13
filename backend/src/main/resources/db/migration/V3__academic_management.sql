-- Add optional metadata without rewriting legacy academic references.
ALTER TABLE institutions ADD COLUMN address VARCHAR(300);
ALTER TABLE institutions ADD COLUMN contact_email VARCHAR(200);
ALTER TABLE institutions ADD COLUMN contact_phone VARCHAR(32);
ALTER TABLE institutions ADD COLUMN logo_url VARCHAR(500);
ALTER TABLE institutions ADD COLUMN campus_setup_step INTEGER NOT NULL DEFAULT 1;
ALTER TABLE institutions ADD COLUMN campus_setup_completed_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE academic_years ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE departments ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE departments ADD COLUMN head_teacher_id BIGINT REFERENCES teachers(id) ON DELETE SET NULL;
ALTER TABLE courses ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE courses ADD COLUMN duration_months INTEGER;
ALTER TABLE courses ADD COLUMN semester_count INTEGER;
ALTER TABLE semesters ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE semesters ADD COLUMN course_id BIGINT REFERENCES courses(id) ON DELETE SET NULL;
ALTER TABLE semesters DROP CONSTRAINT uq_semester_inst_ay_name;
ALTER TABLE semesters ADD CONSTRAINT uq_semester_inst_ay_course_name UNIQUE (institution_id, academic_year_id, course_id, name);
ALTER TABLE subjects ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE subjects ADD COLUMN semester_id BIGINT REFERENCES semesters(id) ON DELETE SET NULL;
ALTER TABLE class_sections ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE class_sections ADD COLUMN course_id BIGINT REFERENCES courses(id) ON DELETE SET NULL;
ALTER TABLE class_sections ADD COLUMN class_teacher_id BIGINT REFERENCES teachers(id) ON DELETE SET NULL;
ALTER TABLE classrooms ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE classrooms ADD COLUMN floor VARCHAR(40);

ALTER TABLE student_enrollments ADD COLUMN effective_from DATE;
ALTER TABLE student_enrollments ADD COLUMN effective_to DATE;
ALTER TABLE student_enrollments ADD COLUMN ended_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE student_enrollments ADD COLUMN active_record BOOLEAN DEFAULT TRUE;
UPDATE student_enrollments SET active_record = NULL WHERE status <> 'ACTIVE';
ALTER TABLE student_enrollments DROP CONSTRAINT uq_student_section;
ALTER TABLE student_enrollments ADD CONSTRAINT ck_enrollment_active_record CHECK (
    (status = 'ACTIVE' AND active_record IS TRUE) OR (status <> 'ACTIVE' AND active_record IS NULL)
);
ALTER TABLE student_enrollments ADD CONSTRAINT uq_active_student_section UNIQUE (student_id, class_section_id, active_record);
CREATE INDEX idx_student_enrollments_history ON student_enrollments (student_id, institution_id, enrolled_at DESC);

ALTER TABLE teacher_assignments ADD COLUMN active BOOLEAN DEFAULT TRUE CHECK (active IS NULL OR active IS TRUE);
ALTER TABLE teacher_assignments ADD COLUMN effective_from DATE;
ALTER TABLE teacher_assignments ADD COLUMN effective_to DATE;
ALTER TABLE teacher_assignments DROP CONSTRAINT uq_teacher_subject_section;
ALTER TABLE teacher_assignments ADD CONSTRAINT uq_active_teacher_subject_section UNIQUE (teacher_id, subject_id, class_section_id, active);
CREATE INDEX idx_teacher_assignment_scope ON teacher_assignments (institution_id, teacher_id, class_section_id, active);

-- Retain normal dashboard access for existing operating campuses.
UPDATE institutions i
SET campus_setup_completed_at = CURRENT_TIMESTAMP, campus_setup_step = 9
WHERE EXISTS (SELECT 1 FROM lecture_sessions l WHERE l.institution_id = i.id)
   OR EXISTS (SELECT 1 FROM timetables t WHERE t.institution_id = i.id AND t.active);
