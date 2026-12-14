package com.attendiq.excuse;

import com.attendiq.institution.Institution;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "ocr_results")
public class OcrResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "institution_id", nullable = false)
    private Institution institution;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "excuse_request_id", nullable = false, unique = true)
    private ExcuseRequest excuseRequest;

    @Column(name = "extracted_text", columnDefinition = "TEXT")
    private String extractedText;

    @Column(columnDefinition = "TEXT")
    private String summary;

    @Column(name = "suggested_category", length = 32)
    private String suggestedCategory;

    @Column(name = "extracted_dates", columnDefinition = "TEXT")
    private String extractedDates;

    @Column(name = "duplicate_hash_match", nullable = false)
    private boolean duplicateHashMatch = false;

    @Column(name = "date_inconsistency_flag", nullable = false)
    private boolean dateInconsistencyFlag = false;

    @Column(name = "missing_info_flags", columnDefinition = "TEXT")
    private String missingInfoFlags;

    @Column(name = "review_notes", columnDefinition = "TEXT")
    private String reviewNotes;

    @Column(name = "model_version", length = 64)
    private String modelVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Institution getInstitution() { return institution; }
    public void setInstitution(Institution institution) { this.institution = institution; }
    public ExcuseRequest getExcuseRequest() { return excuseRequest; }
    public void setExcuseRequest(ExcuseRequest excuseRequest) { this.excuseRequest = excuseRequest; }
    public String getExtractedText() { return extractedText; }
    public void setExtractedText(String extractedText) { this.extractedText = extractedText; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getSuggestedCategory() { return suggestedCategory; }
    public void setSuggestedCategory(String suggestedCategory) { this.suggestedCategory = suggestedCategory; }
    public String getExtractedDates() { return extractedDates; }
    public void setExtractedDates(String extractedDates) { this.extractedDates = extractedDates; }
    public boolean isDuplicateHashMatch() { return duplicateHashMatch; }
    public void setDuplicateHashMatch(boolean duplicateHashMatch) { this.duplicateHashMatch = duplicateHashMatch; }
    public boolean isDateInconsistencyFlag() { return dateInconsistencyFlag; }
    public void setDateInconsistencyFlag(boolean dateInconsistencyFlag) { this.dateInconsistencyFlag = dateInconsistencyFlag; }
    public String getMissingInfoFlags() { return missingInfoFlags; }
    public void setMissingInfoFlags(String missingInfoFlags) { this.missingInfoFlags = missingInfoFlags; }
    public String getReviewNotes() { return reviewNotes; }
    public void setReviewNotes(String reviewNotes) { this.reviewNotes = reviewNotes; }
    public String getModelVersion() { return modelVersion; }
    public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }
}
