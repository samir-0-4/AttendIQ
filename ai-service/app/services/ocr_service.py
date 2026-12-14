import io
import re
import logging
from PIL import Image

from app.core.config import settings
from app.schemas.models import DocumentAnalysisResponse

logger = logging.getLogger(__name__)

try:
    import pytesseract
    TESSERACT_AVAILABLE = True
except ImportError:
    pytesseract = None  # type: ignore
    TESSERACT_AVAILABLE = False

try:
    import fitz  # PyMuPDF
    PYMUPDF_AVAILABLE = True
except ImportError:
    fitz = None  # type: ignore
    PYMUPDF_AVAILABLE = False


DATE_PATTERN = re.compile(
    r"\b(?:\d{4}-\d{2}-\d{2}|\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|"
    r"(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{4})\b",
    re.IGNORECASE,
)


def extract_text_from_document(file_bytes: bytes, filename: str, content_type: str | None) -> tuple[str, str]:
    is_pdf = (content_type == "application/pdf") or filename.lower().endswith(".pdf")

    if is_pdf:
        if not PYMUPDF_AVAILABLE:
            return "", "pdf_unavailable"
        text_parts: list[str] = []
        with fitz.open(stream=file_bytes, filetype="pdf") as doc:
            for page in doc[:5]:  # bound page count for safety/performance
                page_text = page.get_text().strip()
                if page_text:
                    text_parts.append(page_text)
                elif TESSERACT_AVAILABLE:
                    if page.rect.width * page.rect.height * (180 / 72) ** 2 > settings.max_image_pixels:
                        continue
                    pix = page.get_pixmap(dpi=180)
                    img = Image.open(io.BytesIO(pix.tobytes("png")))
                    text_parts.append(pytesseract.image_to_string(img, timeout=5).strip())
        return "\n".join(p for p in text_parts if p), "pymupdf_tesseract_v1"

    if not TESSERACT_AVAILABLE:
        return "", "ocr_unavailable"

    with Image.open(io.BytesIO(file_bytes)) as source:
        if source.width * source.height > settings.max_image_pixels:
            raise ValueError("Document image exceeds the pixel limit.")
        extracted = pytesseract.image_to_string(source.convert("RGB"), timeout=5).strip()
    return extracted, "tesseract_ocr_v1"


def analyze_document(file_bytes: bytes, filename: str, content_type: str | None) -> DocumentAnalysisResponse:
    try:
        extracted_text, model_version = extract_text_from_document(file_bytes, filename, content_type)
    except Exception as exc:
        logger.warning("Document OCR failed: %s", exc)
        return DocumentAnalysisResponse(
            success=False,
            extracted_text="",
            summary="Could not extract text from uploaded document.",
            suggested_category="OTHER",
            extracted_dates=[],
            missing_info_flags=["OCR_EXTRACTION_FAILED"],
            model_version="error",
        )

    if model_version.endswith("_unavailable"):
        return DocumentAnalysisResponse(
            success=False, extracted_text="", summary="OCR is unavailable. Review the original document.",
            suggested_category="OTHER", extracted_dates=[], missing_info_flags=["OCR_UNAVAILABLE"],
            model_version=model_version,
        )

    lower = extracted_text.lower()
    dates = list(dict.fromkeys(DATE_PATTERN.findall(extracted_text)))[:10]

    medical_kw = ["hospital", "clinic", "doctor", "dr.", "medical", "prescription", "fever", "diagnosis", "patient"]
    family_kw = ["family", "bereavement", "funeral", "wedding", "guardian", "parent"]
    official_kw = ["university", "hackathon", "conference", "competition", "official", "nss", "sports", "seminar"]
    emergency_kw = ["emergency", "accident", "urgent", "hospitalized"]

    scores = {
        "MEDICAL": sum(1 for k in medical_kw if k in lower),
        "FAMILY": sum(1 for k in family_kw if k in lower),
        "OFFICIAL_EVENT": sum(1 for k in official_kw if k in lower),
        "EMERGENCY": sum(1 for k in emergency_kw if k in lower),
    }
    best_cat = max(scores, key=lambda k: scores[k])
    suggested_category = best_cat if scores[best_cat] > 0 else "OTHER"

    missing_flags: list[str] = []
    if len(extracted_text.strip()) < 20:
        missing_flags.append("LOW_TEXT_CONTENT")
    if not dates:
        missing_flags.append("NO_DATE_DETECTED")
    if suggested_category == "MEDICAL" and not any(w in lower for w in ["dr.", "doctor", "clinic", "hospital", "signature"]):
        missing_flags.append("MISSING_CLINIC_OR_PHYSICIAN_INDICATOR")

    lines = [ln.strip() for ln in extracted_text.splitlines() if ln.strip()]
    summary = " ".join(lines[:3])[:300] if lines else "No readable text found in document."

    return DocumentAnalysisResponse(
        success=True,
        extracted_text=extracted_text[:8000],
        summary=summary,
        suggested_category=suggested_category,
        extracted_dates=dates,
        missing_info_flags=missing_flags,
        model_version=model_version,
    )
