package com.attendiq.excuse;

import com.attendiq.institution.Institution;
import com.attendiq.storage.Attachment;
import com.attendiq.student.Student;
import com.attendiq.timetable.LectureSession;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "excuse_requests")
public class ExcuseRequest {

    public enum ExcuseCategory { MEDICAL, FAMILY, PERSONAL, OFFICIAL_EVENT, EMERGENCY, OTHER }
    public enum ExcuseStatus { PENDING, UNDER_REVIEW, APPROVED, REJECTED, ON_HOLD, CLARIFICATION_REQUIRED, WITHDRAWN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "institution_id", nullable = false)
    private Institution institution;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lecture_session_id")
    private LectureSession lectureSession;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ExcuseCategory category;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String explanation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attachment_id")
    private Attachment attachment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ExcuseStatus status = ExcuseStatus.PENDING;

    @Column(name = "teacher_comment", columnDefinition = "TEXT")
    private String teacherComment;

    @Column(name = "student_clarification", columnDefinition = "TEXT")
    private String studentClarification;

    @Column(name = "reviewed_by_user_id")
    private Long reviewedByUserId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    private Long version;

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public Institution getInstitution() { return institution; }
    public void setInstitution(Institution institution) { this.institution = institution; }
    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }
    public LectureSession getLectureSession() { return lectureSession; }
    public void setLectureSession(LectureSession lectureSession) { this.lectureSession = lectureSession; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public ExcuseCategory getCategory() { return category; }
    public void setCategory(ExcuseCategory category) { this.category = category; }
    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }
    public Attachment getAttachment() { return attachment; }
    public void setAttachment(Attachment attachment) { this.attachment = attachment; }
    public ExcuseStatus getStatus() { return status; }
    public void setStatus(ExcuseStatus status) { this.status = status; }
    public String getTeacherComment() { return teacherComment; }
    public void setTeacherComment(String teacherComment) { this.teacherComment = teacherComment; }
    public String getStudentClarification() { return studentClarification; }
    public void setStudentClarification(String studentClarification) { this.studentClarification = studentClarification; }
    public Long getReviewedByUserId() { return reviewedByUserId; }
    public void setReviewedByUserId(Long reviewedByUserId) { this.reviewedByUserId = reviewedByUserId; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
