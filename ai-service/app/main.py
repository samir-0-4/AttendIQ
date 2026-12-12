from fastapi import Depends, FastAPI, File, Form, HTTPException, UploadFile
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

app = FastAPI(title="AttendIQ AI Service", version="2.0.0")
face_engine = FaceEngine()


@app.get("/health")
def health():
    return {"status": "healthy"}


@app.get("/status")
def status():
    info = face_engine.status_info()
    return {"status": "online", "app_env": settings.app_env, **info}


@app.post("/api/v1/faces/enroll", response_model=EnrollResponse, dependencies=[Depends(verify_internal_token)])
async def enroll_faces(images: list[UploadFile] = File(...)):
    if not images:
        raise HTTPException(status_code=400, detail="At least one image file is required.")
    payloads: list[bytes] = []
    for img in images[:5]:
        data = await img.read()
        if len(data) > settings.max_image_bytes:
            raise HTTPException(status_code=413, detail="Image exceeds max size limit.")
        payloads.append(data)
    return face_engine.enroll(payloads)


@app.post("/api/v1/liveness/verify", response_model=VerifyFaceResponse, dependencies=[Depends(verify_internal_token)])
async def verify_liveness(
    frames: list[UploadFile] = File(...),
    challenge_type: str = Form("BLINK"),
    reference_embeddings: str = Form(...),
):
    import json

    try:
        refs = json.loads(reference_embeddings)
    except Exception:
        raise HTTPException(status_code=400, detail="Invalid reference_embeddings JSON.")

    frame_bytes: list[bytes] = []
    for f in frames[:6]:
        data = await f.read()
        if len(data) > settings.max_image_bytes:
            raise HTTPException(status_code=413, detail="Frame exceeds max size limit.")
        frame_bytes.append(data)

    return face_engine.verify_live(frame_bytes, challenge_type, refs)


@app.post("/api/v1/faces/verify", response_model=VerifyFaceResponse, dependencies=[Depends(verify_internal_token)])
async def verify_face_single(
    image: UploadFile = File(...),
    reference_embeddings: str = Form(...),
):
    import json

    refs = json.loads(reference_embeddings)
    data = await image.read()
    return face_engine.verify_live([data], "BLINK", refs)


@app.post("/api/v1/faces/recognize-class", response_model=ClassroomRecognizeResponse, dependencies=[Depends(verify_internal_token)])
async def recognize_class(
    image: UploadFile = File(...),
    known_encodings: str = Form(...),
    threshold: float = Form(0.55),
):
    data = await image.read()
    if len(data) > settings.max_image_bytes:
        raise HTTPException(status_code=413, detail="Image exceeds max size limit.")
    return face_engine.recognize_class(data, known_encodings, threshold)


@app.post("/api/v1/documents/ocr", response_model=DocumentAnalysisResponse, dependencies=[Depends(verify_internal_token)])
@app.post("/api/v1/documents/analyze", response_model=DocumentAnalysisResponse, dependencies=[Depends(verify_internal_token)])
async def analyze_excuse_document(document: UploadFile = File(...)):
    data = await document.read()
    if len(data) > settings.max_image_bytes:
        raise HTTPException(status_code=413, detail="Document exceeds max size limit.")
    return analyze_document(data, document.filename or "document", document.content_type)


@app.post("/api/v1/predictions/attendance", response_model=PredictionResponse, dependencies=[Depends(verify_internal_token)])
def predict_attendance(req: PredictionRequest):
    return forecast_attendance(req)
