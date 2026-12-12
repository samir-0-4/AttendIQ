package com.attendiq.parent;

import com.attendiq.institution.Institution;
import com.attendiq.student.Student;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "parent_student_links")
public class ParentStudentLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "institution_id", nullable = false)
    private Institution institution;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parent_id", nullable = false)
    private Parent parent;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @Column(nullable = false, length = 64)
    private String relationship = "GUARDIAN";

    @Column(nullable = false)
    private boolean authorized = true;

    @Column(name = "consent_granted_by_student", nullable = false)
    private boolean consentGrantedByStudent = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Institution getInstitution() { return institution; }
    public void setInstitution(Institution institution) { this.institution = institution; }
    public Parent getParent() { return parent; }
    public void setParent(Parent parent) { this.parent = parent; }
    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }
    public String getRelationship() { return relationship; }
    public void setRelationship(String relationship) { this.relationship = relationship; }
    public boolean isAuthorized() { return authorized; }
    public void setAuthorized(boolean authorized) { this.authorized = authorized; }
    public boolean isConsentGrantedByStudent() { return consentGrantedByStudent; }
    public void setConsentGrantedByStudent(boolean consentGrantedByStudent) { this.consentGrantedByStudent = consentGrantedByStudent; }
    public Instant getCreatedAt() { return createdAt; }
}
