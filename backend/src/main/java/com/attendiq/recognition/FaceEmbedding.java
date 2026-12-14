package com.attendiq.recognition;

import com.attendiq.institution.Institution;
import com.attendiq.student.Student;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "face_embeddings")
public class FaceEmbedding {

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
    @JoinColumn(name = "enrollment_id", nullable = false)
    private FaceEnrollment enrollment;

    @Column(name = "embedding_encrypted", nullable = false, columnDefinition = "TEXT")
    private String embeddingEncrypted;

    @Column(name = "embedding_hash", nullable = false, length = 128)
    private String embeddingHash;

    @Column(name = "quality_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal qualityScore = BigDecimal.ZERO;

    @Column(name = "blur_score", nullable = false, precision = 8, scale = 2)
    private BigDecimal blurScore = BigDecimal.ZERO;

    @Column(name = "brightness_score", nullable = false, precision = 6, scale = 2)
    private BigDecimal brightnessScore = BigDecimal.ZERO;

    @Column(name = "model_version", nullable = false, length = 64)
    private String modelVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Institution getInstitution() { return institution; }
    public void setInstitution(Institution institution) { this.institution = institution; }
    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }
    public FaceEnrollment getEnrollment() { return enrollment; }
    public void setEnrollment(FaceEnrollment enrollment) { this.enrollment = enrollment; }
    public String getEmbeddingEncrypted() { return embeddingEncrypted; }
    public void setEmbeddingEncrypted(String embeddingEncrypted) { this.embeddingEncrypted = embeddingEncrypted; }
    public String getEmbeddingHash() { return embeddingHash; }
    public void setEmbeddingHash(String embeddingHash) { this.embeddingHash = embeddingHash; }
    public BigDecimal getQualityScore() { return qualityScore; }
    public void setQualityScore(BigDecimal qualityScore) { this.qualityScore = qualityScore; }
    public BigDecimal getBlurScore() { return blurScore; }
    public void setBlurScore(BigDecimal blurScore) { this.blurScore = blurScore; }
    public BigDecimal getBrightnessScore() { return brightnessScore; }
    public void setBrightnessScore(BigDecimal brightnessScore) { this.brightnessScore = brightnessScore; }
    public String getModelVersion() { return modelVersion; }
    public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }
}
