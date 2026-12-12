package com.attendiq.attendance;

import com.attendiq.student.Student;
import com.attendiq.timetable.LectureSession;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "qr_redemptions")
public class QrRedemption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "qr_challenge_id", nullable = false)
    private QrChallenge qrChallenge;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lecture_session_id", nullable = false)
    private LectureSession lectureSession;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @Column(name = "redeemed_at", nullable = false)
    private Instant redeemedAt = Instant.now();

    public Long getId() { return id; }
    public QrChallenge getQrChallenge() { return qrChallenge; }
    public void setQrChallenge(QrChallenge qrChallenge) { this.qrChallenge = qrChallenge; }
    public LectureSession getLectureSession() { return lectureSession; }
    public void setLectureSession(LectureSession lectureSession) { this.lectureSession = lectureSession; }
    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }
    public Instant getRedeemedAt() { return redeemedAt; }
}
