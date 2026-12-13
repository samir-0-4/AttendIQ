from pydantic import BaseModel, Field


class FaceSampleResult(BaseModel):
    embedding: list[float]
    quality_score: float
    blur_score: float
    brightness_score: float
    bbox: list[int]


class EnrollResponse(BaseModel):
    success: bool
    message: str
    sample_count: int = 0
    average_quality: float = 0.0
    duplicate_warning: bool = False
    model_version: str
    ai_mode: str = "REAL"
    samples: list[FaceSampleResult] = Field(default_factory=list)


class VerifyFaceResponse(BaseModel):
    verified: bool
    matched: bool
    liveness_passed: bool
    confidence: float
    anti_spoof_status: str
    message: str
    model_version: str
    ai_mode: str = "REAL"


class ClassDetection(BaseModel):
    student_id: str | None = None
    matched: bool
    confidence: float
    bbox: list[int]


class ClassroomRecognizeResponse(BaseModel):
    success: bool
    total_faces_detected: int
    matched_count: int
    unknown_faces_count: int
    detections: list[ClassDetection]
    model_version: str
    ai_mode: str = "REAL"


class DocumentAnalysisResponse(BaseModel):
    success: bool
    extracted_text: str
    summary: str
    suggested_category: str
    extracted_dates: list[str]
    missing_info_flags: list[str]
    model_version: str
    disclaimer: str = "Automated OCR and heuristic analysis only; does not verify medical authenticity."


class PredictionRequest(BaseModel):
    current_percentage: float
    total_conducted: int
    total_attended: float
    recent_absences_14d: int = 0
    consecutive_absences: int = 0
    remaining_lectures: int = 0
    required_percentage: float = 75.0


class PredictionResponse(BaseModel):
    projected_percentage: float
    risk_score: int
    risk_level: str
    methodology: str
    factors: list[str]
    recommendations: list[str]
