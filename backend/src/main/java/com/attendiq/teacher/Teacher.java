package com.attendiq.teacher;

import com.attendiq.department.Department;
import com.attendiq.institution.Institution;
import com.attendiq.user.User;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "teachers")
public class Teacher {

    public enum EmploymentStatus { ACTIVE, ON_LEAVE, FORMER }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "institution_id", nullable = false)
    private Institution institution;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @Column(name = "employee_code", nullable = false, length = 64)
    private String employeeCode;

    @Column(length = 100)
    private String designation;

    @Column(length = 150)
    private String specialization;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_status", nullable = false, length = 32)
    private EmploymentStatus employmentStatus = EmploymentStatus.ACTIVE;

    @Column(name = "student_management_allowed", nullable = false)
    private boolean studentManagementAllowed;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public Institution getInstitution() { return institution; }
    public void setInstitution(Institution institution) { this.institution = institution; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }
    public String getEmployeeCode() { return employeeCode; }
    public void setEmployeeCode(String employeeCode) { this.employeeCode = employeeCode; }
    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }
    public String getSpecialization() { return specialization; }
    public void setSpecialization(String specialization) { this.specialization = specialization; }
    public EmploymentStatus getEmploymentStatus() { return employmentStatus; }
    public void setEmploymentStatus(EmploymentStatus employmentStatus) { this.employmentStatus = employmentStatus; }
    public boolean isStudentManagementAllowed() { return studentManagementAllowed; }
    public void setStudentManagementAllowed(boolean allowed) { this.studentManagementAllowed = allowed; }
}
