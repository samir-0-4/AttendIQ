package com.attendiq.recognition;

import com.attendiq.institution.Institution;
import com.attendiq.student.Student;
import com.attendiq.timetable.LectureSession;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "liveness_challenges")
public class LivenessChallenge {

    public enum ChallengeType { BLINK, HEAD_LEFT, HEAD_RIGHT, BLINK_AND_TURN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "institution_id", nullable = false)
    private Institution institution;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lecture_session_id", nullable = false)
    private LectureSession lectureSession;

    @Enumerated(EnumType.STRING)
    @Column(name = "challenge_type", nullable = false, length = 32)
    private ChallengeType challengeType;

    @Column(nullable = false, unique = true, length = 128)
    private String nonce;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    private Boolean passed;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Instant getCreatedAt() { return createdAt; }
    public Long getId() { return id; }
    public Institution getInstitution() { return institution; }
    public void setInstitution(Institution institution) { this.institution = institution; }
    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }
    public LectureSession getLectureSession() { return lectureSession; }
    public void setLectureSession(LectureSession lectureSession) { this.lectureSession = lectureSession; }
    public ChallengeType getChallengeType() { return challengeType; }
    public void setChallengeType(ChallengeType challengeType) { this.challengeType = challengeType; }
    public String getNonce() { return nonce; }
    public void setNonce(String nonce) { this.nonce = nonce; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getUsedAt() { return usedAt; }
    public void setUsedAt(Instant usedAt) { this.usedAt = usedAt; }
    public Boolean getPassed() { return passed; }
    public void setPassed(Boolean passed) { this.passed = passed; }
}
