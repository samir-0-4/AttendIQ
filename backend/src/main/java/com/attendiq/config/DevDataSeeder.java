package com.attendiq.config;

import com.attendiq.attendance.*;
import com.attendiq.course.*;
import com.attendiq.department.*;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.notification.Announcement;
import com.attendiq.notification.AnnouncementRepository;
import com.attendiq.notification.Holiday;
import com.attendiq.notification.HolidayRepository;
import com.attendiq.parent.Parent;
import com.attendiq.parent.ParentRepository;
import com.attendiq.parent.ParentStudentLink;
import com.attendiq.parent.ParentStudentLinkRepository;
import com.attendiq.security.Role;
import com.attendiq.student.*;
import com.attendiq.teacher.*;
import com.attendiq.timetable.*;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

@Component
@Profile({"dev", "demo"})
public class DevDataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    private final InstitutionRepository institutionRepository;
    private final InstitutionSettingsRepository settingsRepository;
    private final DepartmentRepository departmentRepository;
    private final AcademicYearRepository academicYearRepository;
    private final SemesterRepository semesterRepository;
    private final CourseRepository courseRepository;
    private final SubjectRepository subjectRepository;
    private final ClassSectionRepository classSectionRepository;
    private final ClassroomRepository classroomRepository;
    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final TeacherRepository teacherRepository;
    private final ParentRepository parentRepository;
    private final ParentStudentLinkRepository parentLinkRepository;
    private final StudentEnrollmentRepository enrollmentRepository;
    private final TeacherAssignmentRepository assignmentRepository;
    private final TimetableRepository timetableRepository;
    private final LectureSessionRepository sessionRepository;
    private final AttendanceRecordRepository attendanceRepository;
    private final HolidayRepository holidayRepository;
    private final AnnouncementRepository announcementRepository;
    private final PasswordEncoder passwordEncoder;

    public DevDataSeeder(InstitutionRepository institutionRepository,
                         InstitutionSettingsRepository settingsRepository,
                         DepartmentRepository departmentRepository,
                         AcademicYearRepository academicYearRepository,
                         SemesterRepository semesterRepository,
                         CourseRepository courseRepository,
                         SubjectRepository subjectRepository,
                         ClassSectionRepository classSectionRepository,
                         ClassroomRepository classroomRepository,
                         UserRepository userRepository,
                         StudentRepository studentRepository,
                         TeacherRepository teacherRepository,
                         ParentRepository parentRepository,
                         ParentStudentLinkRepository parentLinkRepository,
                         StudentEnrollmentRepository enrollmentRepository,
                         TeacherAssignmentRepository assignmentRepository,
                         TimetableRepository timetableRepository,
                         LectureSessionRepository sessionRepository,
                         AttendanceRecordRepository attendanceRepository,
                         HolidayRepository holidayRepository,
                         AnnouncementRepository announcementRepository,
                         PasswordEncoder passwordEncoder) {
        this.institutionRepository = institutionRepository;
        this.settingsRepository = settingsRepository;
        this.departmentRepository = departmentRepository;
        this.academicYearRepository = academicYearRepository;
        this.semesterRepository = semesterRepository;
        this.courseRepository = courseRepository;
        this.subjectRepository = subjectRepository;
        this.classSectionRepository = classSectionRepository;
        this.classroomRepository = classroomRepository;
        this.userRepository = userRepository;
        this.studentRepository = studentRepository;
        this.teacherRepository = teacherRepository;
        this.parentRepository = parentRepository;
        this.parentLinkRepository = parentLinkRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.assignmentRepository = assignmentRepository;
        this.timetableRepository = timetableRepository;
        this.sessionRepository = sessionRepository;
        this.attendanceRepository = attendanceRepository;
        this.holidayRepository = holidayRepository;
        this.announcementRepository = announcementRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (institutionRepository.count() > 0) {
            return;
        }

        Institution inst = new Institution();
        inst.setCode("ATQ-UNI");
        inst.setName("AttendIQ Institute of Technology");
        var zone = ZoneOffset.ofHours(12 - Instant.now().atOffset(ZoneOffset.UTC).getHour());
        inst.setTimezone(zone.getId());
        inst.setDomain("attendiq.edu");
        inst.setCampusSetupCompletedAt(Instant.now());
        inst = institutionRepository.save(inst);

        InstitutionSettings settings = new InstitutionSettings();
        settings.setInstitution(inst);
        settingsRepository.save(settings);

        Department cse = new Department();
        cse.setInstitution(inst);
        cse.setCode("CSE");
        cse.setName("Computer Science & Engineering");
        cse = departmentRepository.save(cse);

        Department ece = new Department();
        ece.setInstitution(inst);
        ece.setCode("ECE");
        ece.setName("Electronics & Communication");
        ece = departmentRepository.save(ece);

        AcademicYear ay = new AcademicYear();
        ay.setInstitution(inst);
        ay.setName("2026-2027");
        ay.setStartDate(LocalDate.now().minusMonths(2));
        ay.setEndDate(LocalDate.now().plusMonths(8));
        ay.setCurrent(true);
        ay = academicYearRepository.save(ay);

        Semester sem = new Semester();
        sem.setInstitution(inst);
        sem.setAcademicYear(ay);
        sem.setName("Fall 2026");
        sem.setStartDate(LocalDate.now().minusMonths(2));
        sem.setEndDate(LocalDate.now().plusMonths(3));
        sem.setCurrent(true);
        sem = semesterRepository.save(sem);

        Course btech = new Course();
        btech.setInstitution(inst);
        btech.setDepartment(cse);
        btech.setCode("BTECH-CS");
        btech.setName("B.Tech Computer Science");
        btech.setCredits(new BigDecimal("4.0"));
        btech.setDurationMonths(48);
        btech.setSemesterCount(8);
        btech = courseRepository.save(btech);
        sem.setCourse(btech);

        Subject sAlgo = createSubject(inst, cse, btech, sem, "CS301", "Data Structures & Algorithms");
        Subject sDbms = createSubject(inst, cse, btech, sem, "CS302", "Database Management Systems");
        Subject sAi = createSubject(inst, cse, btech, sem, "CS303", "Machine Learning Foundations");

        ClassSection secA = new ClassSection();
        secA.setInstitution(inst);
        secA.setDepartment(cse);
        secA.setCourse(btech);
        secA.setSemester(sem);
        secA.setName("CSE-3A");
        secA.setYearOfStudy(3);
        secA = classSectionRepository.save(secA);

        Classroom room101 = new Classroom();
        room101.setInstitution(inst);
        room101.setRoomCode("LH-101");
        room101.setBuilding("Academic Block A");
        room101.setCapacity(70);
        room101 = classroomRepository.save(room101);

        String devHash = passwordEncoder.encode("AttendIQ@2026");

        User adminUser = createUser(inst, "Dr. Elena Vance", "admin@attendiq.dev", devHash, Role.ADMIN);
        User teacherUser = createUser(inst, "Prof. Marcus Reid", "teacher@attendiq.dev", devHash, Role.TEACHER);
        Teacher teacher = new Teacher();
        teacher.setInstitution(inst);
        teacher.setUser(teacherUser);
        teacher.setDepartment(cse);
        teacher.setEmployeeCode("FAC-101");
        teacher.setDesignation("Associate Professor");
        teacher = teacherRepository.save(teacher);

        List<Student> students = List.of(
                createStudent(inst, cse, secA, "Aarav Sharma", "student@attendiq.dev", devHash, "CSE2024001"),
                createStudent(inst, cse, secA, "Maya Lin", "maya.lin@attendiq.dev", devHash, "CSE2024002"),
                createStudent(inst, cse, secA, "Liam O'Connor", "liam.oconnor@attendiq.dev", devHash, "CSE2024003"),
                createStudent(inst, cse, secA, "Priya Patel", "priya.patel@attendiq.dev", devHash, "CSE2024004")
        );

        User parentUser = createUser(inst, "Rajesh Sharma", "parent@attendiq.dev", devHash, Role.PARENT);
        Parent parent = new Parent();
        parent.setInstitution(inst);
        parent.setUser(parentUser);
        parent.setOccupation("Architect");
        parent = parentRepository.save(parent);

        ParentStudentLink link = new ParentStudentLink();
        link.setInstitution(inst);
        link.setParent(parent);
        link.setStudent(students.get(0));
        link.setRelationship("FATHER");
        link.setAuthorized(true);
        link.setConsentGrantedByStudent(true);
        parentLinkRepository.save(link);

        assignTeacher(inst, teacher, sAlgo, secA, sem);
        assignTeacher(inst, teacher, sDbms, secA, sem);
        assignTeacher(inst, teacher, sAi, secA, sem);

        LocalDate today = LocalDate.now(zone);
        int todayDow = today.getDayOfWeek().getValue();
        LocalTime demoStart = LocalTime.now(zone).withSecond(0).withNano(0);
        Timetable slot1 = createSlot(inst, sem, secA, sAlgo, teacher, room101, todayDow,
                demoStart, demoStart.plusHours(1), today.minusDays(21), today.plusDays(60));
        Timetable slot2 = createSlot(inst, sem, secA, sDbms, teacher, room101, todayDow,
                demoStart.plusHours(2), demoStart.plusHours(3), today.minusDays(21), today.plusDays(60));

        // Seed past 14 days of sessions & attendance
        for (int d = 14; d >= 1; d--) {
            LocalDate date = today.minusDays(d);
            if (date.getDayOfWeek().getValue() >= 6) continue;
            LectureSession sess = createSession(inst, d % 2 == 0 ? slot1 : slot2, secA, d % 2 == 0 ? sAlgo : sDbms,
                    teacher, room101, date, LocalTime.of(9, 0), LocalTime.of(10, 0), LectureSession.SessionStatus.CLOSED);

            for (int i = 0; i < students.size(); i++) {
                AttendanceStatus status = (i == 0 && d <= 4) || (i == 2 && d % 3 == 0)
                        ? AttendanceStatus.ABSENT
                        : (i == 1 && d % 5 == 0 ? AttendanceStatus.LATE : AttendanceStatus.PRESENT);
                AttendanceRecord rec = new AttendanceRecord();
                rec.setInstitution(inst);
                rec.setLectureSession(sess);
                rec.setStudent(students.get(i));
                rec.setStatus(status);
                rec.setMethod(AttendanceMethod.MANUAL);
                rec.setMarkedByUserId(teacherUser.getId());
                attendanceRepository.save(rec);
            }
        }

        // Seed an OPEN session today for live QR / Face / Manual demos
        createSession(inst, slot1, secA, sAlgo, teacher, room101, today, slot1.getStartTime(), slot1.getEndTime(),
                LectureSession.SessionStatus.OPEN);
        createSession(inst, slot2, secA, sDbms, teacher, room101, today, slot2.getStartTime(), slot2.getEndTime(),
                LectureSession.SessionStatus.SCHEDULED);

        Holiday holiday = new Holiday();
        holiday.setInstitution(inst);
        holiday.setHolidayDate(today.plusDays(10));
        holiday.setTitle("Annual Convocation Day");
        holiday.setDescription("Regular classes suspended for university convocation.");
        holiday.setHolidayType(Holiday.HolidayType.ACADEMIC);
        holiday.setCreatedByUserId(adminUser.getId());
        holidayRepository.save(holiday);

        Announcement ann = new Announcement();
        ann.setInstitution(inst);
        ann.setTitle("Mid-Semester Attendance Review");
        ann.setBody("All students are reminded to maintain at least 75% attendance across each enrolled subject.");
        ann.setSeverity(Announcement.Severity.INFO);
        ann.setTargetRole("ALL");
        ann.setCreatedByUserId(adminUser.getId());
        announcementRepository.save(ann);

        log.info("Seeded AttendIQ development institution ATQ-UNI with demo accounts (admin/teacher/student/parent @attendiq.dev)");
    }

    private Subject createSubject(Institution inst, Department dept, Course course, Semester semester, String code, String name) {
        Subject s = new Subject();
        s.setInstitution(inst);
        s.setDepartment(dept);
        s.setCourse(course);
        s.setSemester(semester);
        s.setCode(code);
        s.setName(name);
        return subjectRepository.save(s);
    }

    private User createUser(Institution inst, String name, String email, String hash, Role role) {
        User u = new User();
        u.setInstitution(inst);
        u.setFullName(name);
        u.setEmail(email);
        u.setPasswordHash(hash);
        u.setRole(role);
        u.setEmailVerified(true);
        u.setEnabled(true);
        return userRepository.save(u);
    }

    private Student createStudent(Institution inst, Department dept, ClassSection sec, String name, String email, String hash, String roll) {
        User u = createUser(inst, name, email, hash, Role.STUDENT);
        Student s = new Student();
        s.setInstitution(inst);
        s.setUser(u);
        s.setDepartment(dept);
        s.setRollNumber(roll);
        s.setAdmissionYear(2024);
        s = studentRepository.save(s);

        StudentEnrollment enr = new StudentEnrollment();
        enr.setInstitution(inst);
        enr.setStudent(s);
        enr.setClassSection(sec);
        enrollmentRepository.save(enr);
        return s;
    }

    private void assignTeacher(Institution inst, Teacher t, Subject subj, ClassSection sec, Semester sem) {
        TeacherAssignment ta = new TeacherAssignment();
        ta.setInstitution(inst);
        ta.setTeacher(t);
        ta.setSubject(subj);
        ta.setClassSection(sec);
        ta.setSemester(sem);
        assignmentRepository.save(ta);
    }

    private Timetable createSlot(Institution inst, Semester sem, ClassSection sec, Subject subj, Teacher t,
                                 Classroom room, int dow, LocalTime start, LocalTime end, LocalDate from, LocalDate to) {
        Timetable tt = new Timetable();
        tt.setInstitution(inst);
        tt.setSemester(sem);
        tt.setClassSection(sec);
        tt.setSubject(subj);
        tt.setTeacher(t);
        tt.setClassroom(room);
        tt.setDayOfWeek(dow);
        tt.setStartTime(start);
        tt.setEndTime(end);
        tt.setEffectiveFrom(from);
        tt.setEffectiveTo(to);
        return timetableRepository.save(tt);
    }

    private LectureSession createSession(Institution inst, Timetable tt, ClassSection sec, Subject subj, Teacher t,
                                         Classroom room, LocalDate date, LocalTime start, LocalTime end,
                                         LectureSession.SessionStatus status) {
        LectureSession ls = new LectureSession();
        ls.setInstitution(inst);
        ls.setTimetable(tt);
        ls.setGeneratedForDate(date);
        ls.setClassSection(sec);
        ls.setSubject(subj);
        ls.setTeacher(t);
        ls.setClassroom(room);
        ls.setSessionDate(date);
        ls.setStartTime(start);
        ls.setEndTime(end);
        ls.setStatus(status);
        if (status == LectureSession.SessionStatus.OPEN) {
            ls.setOpenedAt(Instant.now());
        }
        return sessionRepository.save(ls);
    }
}
