import type { ModuleId } from './academicApi';

export type FieldSource = ModuleId | 'teachers' | 'students';
export type Field = {
  key: string;
  label: string;
  type?: 'number' | 'date' | 'boolean' | 'select' | 'multiselect';
  source?: FieldSource;
  options?: Array<{ value: string; label: string }>;
  required?: boolean;
  min?: number;
  max?: number;
  maxLength?: number;
  step?: number;
  initial?: string;
};

type Module = {
  title: string;
  singular: string;
  description: string;
  nameKey: string;
  columns: Array<[string, string]>;
  fields: Field[];
  related?: 'sections' | 'room' | 'roster' | 'department' | 'workload';
  archiveLabel?: string;
};

const field = (key: string, label: string, maxLength: number): Field => ({ key, label, maxLength, required: true });
const relation = (key: string, label: string, source: FieldSource, required = true): Field =>
  ({ key, label, source, type: 'select', required });
const date = (key: string, label: string, required = true): Field => ({ key, label, type: 'date', required });
const credits: Field = { key: 'credits', label: 'Credits', type: 'number', min: 0, max: 999.9, step: 0.1, initial: '3' };

export const academicModules = {
  'academic-years': {
    title: 'Academic Years', singular: 'Academic Year', nameKey: 'name',
    description: 'Set the academic calendar and choose the active year.',
    columns: [['name', 'Academic year'], ['startDate', 'Starts'], ['endDate', 'Ends']],
    fields: [field('name', 'Academic year name', 64), date('startDate', 'Start date'), date('endDate', 'End date'),
      { key: 'current', label: 'Set as active academic year', type: 'boolean', initial: 'true' }],
  },
  departments: {
    title: 'Departments', singular: 'Department', nameKey: 'name',
    description: 'Manage the units that own programs, subjects and class sections.',
    columns: [['name', 'Department'], ['code', 'Code'], ['headTeacherName', 'Department head']],
    fields: [field('name', 'Department name', 150), field('code', 'Department code', 32),
      relation('headTeacherId', 'Department head', 'teachers', false)],
    related: 'department',
  },
  courses: {
    title: 'Programs & Courses', singular: 'Program', nameKey: 'name',
    description: 'Define the programs and semester structures that students follow.',
    columns: [['name', 'Program'], ['code', 'Code'], ['departmentName', 'Department'], ['semesterCount', 'Semesters']],
    fields: [field('name', 'Program name', 150), field('code', 'Program code', 32), relation('departmentId', 'Department', 'departments'),
      { key: 'durationMonths', label: 'Duration in months', type: 'number', min: 1, max: 240 },
      { key: 'semesterCount', label: 'Number of semesters', type: 'number', min: 1, max: 40 }, credits],
    related: 'sections',
  },
  semesters: {
    title: 'Semesters', singular: 'Semester', nameKey: 'name',
    description: 'Create terms within an academic year and manage their status.',
    columns: [['name', 'Semester'], ['courseName', 'Program'], ['academicYearName', 'Academic year'],
      ['startDate', 'Starts'], ['endDate', 'Ends']],
    fields: [field('name', 'Semester name', 64), relation('academicYearId', 'Academic year', 'academic-years'),
      relation('courseId', 'Program', 'courses'), date('startDate', 'Start date'), date('endDate', 'End date'),
      { key: 'current', label: 'Set as active semester', type: 'boolean', initial: 'true' }],
    related: 'sections', archiveLabel: 'Close semester',
  },
  subjects: {
    title: 'Subjects', singular: 'Subject', nameKey: 'name',
    description: 'Maintain the subject catalog with codes, programs and semesters.',
    columns: [['name', 'Subject'], ['code', 'Code'], ['departmentName', 'Department'],
      ['courseName', 'Program'], ['semesterName', 'Semester']],
    fields: [field('name', 'Subject name', 150), field('code', 'Subject code', 32),
      relation('departmentId', 'Department', 'departments'), relation('courseId', 'Program', 'courses'),
      relation('semesterId', 'Semester', 'semesters'), credits],
  },
  classrooms: {
    title: 'Classrooms', singular: 'Classroom', nameKey: 'roomCode',
    description: 'Manage room capacity and review which timetable slots use each room.',
    columns: [['roomCode', 'Room'], ['building', 'Building'], ['floor', 'Floor'], ['capacity', 'Capacity']],
    fields: [field('roomCode', 'Room code', 32), { key: 'building', label: 'Building', maxLength: 100 },
      { key: 'floor', label: 'Floor', maxLength: 40 },
      { key: 'capacity', label: 'Seat capacity', type: 'number', min: 1, max: 100000, required: true, initial: '60' }],
    related: 'room',
  },
  'class-sections': {
    title: 'Class Sections', singular: 'Class Section', nameKey: 'name',
    description: 'Manage cohorts and review current class rosters.',
    columns: [['name', 'Section'], ['departmentName', 'Department'], ['courseName', 'Program'],
      ['semesterName', 'Semester'], ['classTeacherName', 'Class teacher']],
    fields: [field('name', 'Section name', 64), relation('departmentId', 'Department', 'departments'),
      relation('courseId', 'Program', 'courses'), relation('semesterId', 'Semester', 'semesters'),
      { key: 'yearOfStudy', label: 'Year of study', type: 'number', min: 1, max: 30, required: true, initial: '1' },
      relation('classTeacherId', 'Class teacher', 'teachers', false)],
    related: 'roster',
  },
  'teacher-assignments': {
    title: 'Teacher Assignments', singular: 'Assignment', nameKey: 'teacherName',
    description: 'Authorize teachers for specific subjects and sections. Review their assigned sections before scheduling.',
    columns: [['teacherName', 'Teacher'], ['subjectName', 'Subject'], ['classSectionName', 'Section'],
      ['effectiveFrom', 'Effective from'], ['effectiveTo', 'Effective to']],
    fields: [relation('teacherId', 'Teacher', 'teachers'), relation('subjectId', 'Subject', 'subjects'),
      relation('classSectionId', 'Class section', 'class-sections'), relation('semesterId', 'Semester', 'semesters', false),
      date('effectiveFrom', 'Effective from', false), date('effectiveTo', 'Effective to', false)],
    related: 'workload', archiveLabel: 'Remove assignment',
  },
  'student-enrollments': {
    title: 'Student Enrollments', singular: 'Enrollment', nameKey: 'studentName',
    description: 'Enroll, transfer or promote one or more students. Previous enrollments remain in the history.',
    columns: [['studentName', 'Student'], ['rollNumber', 'Roll number'], ['classSectionName', 'Section'],
      ['semesterName', 'Semester'], ['effectiveFrom', 'Effective from'], ['effectiveTo', 'Effective to']],
    fields: [
      { key: 'operation', label: 'Operation', type: 'select', required: true, initial: 'ENROLL',
        options: [{ value: 'ENROLL', label: 'Enroll' }, { value: 'TRANSFER', label: 'Transfer' }, { value: 'PROMOTE', label: 'Promote' }] },
      { key: 'studentIds', label: 'Students', type: 'multiselect', source: 'students', required: true },
      relation('classSectionId', 'Destination class section', 'class-sections'),
    ],
  },
} satisfies Record<ModuleId, Module>;
