import json

from fastapi import Depends, FastAPI, File, Form, HTTPException, UploadFile
from starlette.concurrency import run_in_threadpool

from app.core.config import settings
from app.core.security import verify_internal_token
from app.schemas.models import (
    ClassroomRecognizeResponse,
    DocumentAnalysisResponse,
    EnrollResponse,
    PredictionRequest,
    PredictionResponse,
    VerifyFaceResponse,
)
from app.services.face_engine import FaceEngine
from app.services.ocr_service import analyze_document
from app.services.prediction_service import forecast_attendance

app = FastAPI(
    title="AttendIQ AI Service",
    version="2.0.0",
    docs_url="/docs" if settings.development else None,
    redoc_url="/redoc" if settings.development else None,
    openapi_url="/openapi.json" if settings.development else None,
)
face_engine = FaceEngine()
internal = [Depends(verify_internal_token)]


async def read_upload(upload: UploadFile) -> bytes:
    data = await upload.read(settings.max_image_bytes + 1)
    if len(data) > settings.max_image_bytes:
        raise HTTPException(status_code=413, detail="Upload exceeds the size limit.")
    return data


@app.get("/health")
def health():
    return {"status": "healthy"}


@app.get("/status", dependencies=internal)
def status():
    return {"status": "online", "app_env": settings.app_env, **face_engine.status_info()}


@app.post("/api/v1/faces/enroll", response_model=EnrollResponse, dependencies=internal)
async def enroll_faces(images: list[UploadFile] = File(...)):
    if not 1 <= len(images) <= 5:
        raise HTTPException(status_code=400, detail="Upload one to five sample images.")
    return await run_in_threadpool(face_engine.enroll, [await read_upload(img) for img in images])


@app.post("/api/v1/liveness/verify", response_model=VerifyFaceResponse, dependencies=internal)
async def verify_liveness(
    frames: list[UploadFile] = File(...),
    challenge_type: str = Form(...),
    reference_embeddings: str = Form(...),
):
    try:
        refs = json.loads(reference_embeddings)
    except (ValueError, RecursionError) as exc:
        raise HTTPException(status_code=400, detail="Invalid stored face reference data.") from exc

    if not isinstance(refs, list) or not 1 <= len(refs) <= 5 or any(
        not isinstance(ref, list) or len(ref) != 128
        or any(type(value) not in {int, float} or not -1 <= value <= 1 for value in ref)
        for ref in refs
    ):
        raise HTTPException(status_code=400, detail="Invalid stored face reference data.")
    if not 2 <= len(frames) <= 6:
        raise HTTPException(status_code=400, detail="Upload two to six liveness frames.")
    if challenge_type not in {"BLINK", "HEAD_LEFT", "HEAD_RIGHT", "BLINK_AND_TURN"}:
        raise HTTPException(status_code=400, detail="Unknown liveness challenge.")
    return await run_in_threadpool(
        face_engine.verify_live, [await read_upload(f) for f in frames], challenge_type, refs,
    )


@app.post("/api/v1/faces/recognize-class", response_model=ClassroomRecognizeResponse, dependencies=internal)
async def recognize_class(
    image: UploadFile = File(...),
    known_encodings: str = Form(...),
    threshold: float = Form(0.42, ge=0.36, le=1.0),
):
    return await run_in_threadpool(face_engine.recognize_class, await read_upload(image), known_encodings, threshold)


@app.post("/api/v1/documents/ocr", response_model=DocumentAnalysisResponse, dependencies=internal)
@app.post("/api/v1/documents/analyze", response_model=DocumentAnalysisResponse, dependencies=internal)
async def analyze_excuse_document(document: UploadFile = File(...)):
    return await run_in_threadpool(
        analyze_document, await read_upload(document), document.filename or "document", document.content_type,
    )


@app.post("/api/v1/predictions/attendance", response_model=PredictionResponse, dependencies=internal)
def predict_attendance(req: PredictionRequest):
    return forecast_attendance(req)
