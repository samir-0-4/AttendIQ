import io
import json
import numpy as np
from fastapi.testclient import TestClient
from PIL import Image, ImageDraw

from app.core.config import settings
from app.main import app
from app.services.ml_experiment import evaluate_models_on_dataset

client = TestClient(app)
AUTH_HEADERS = {"X-AI-Service-Token": settings.ai_service_token}


def _make_blank_image_bytes(w=200, h=200) -> bytes:
    img = Image.new("RGB", (w, h), color=(180, 180, 180))
    buf = io.BytesIO()
    img.save(buf, format="JPEG")
    return buf.getvalue()


def _make_text_image_bytes(text: str) -> bytes:
    img = Image.new("RGB", (700, 250), color=(255, 255, 255))
    draw = ImageDraw.Draw(img)
    draw.text((20, 40), text, fill=(0, 0, 0))
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    return buf.getvalue()


def test_health_and_status():
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["status"] == "healthy"

    assert client.get("/status").status_code == 401
    s = client.get("/status", headers=AUTH_HEADERS)
    assert s.status_code == 200
    assert s.json()["status"] == "online"


def test_internal_token_required():
    r = client.post(
        "/api/v1/predictions/attendance",
        json={"current_percentage": 68.0, "total_conducted": 25, "total_attended": 17, "remaining_lectures": 10},
    )
    assert r.status_code == 401


def test_enroll_rejects_low_resolution_and_invalid_image():
    small_img = _make_blank_image_bytes(60, 60)
    r = client.post(
        "/api/v1/faces/enroll",
        headers=AUTH_HEADERS,
        files=[("images", ("small.jpg", small_img, "image/jpeg"))],
    )
    assert r.status_code == 200
    assert r.json()["success"] is False

    r2 = client.post(
        "/api/v1/faces/enroll",
        headers=AUTH_HEADERS,
        files=[("images", ("bad.jpg", b"not-an-image", "image/jpeg"))],
    )
    assert r2.status_code == 200
    assert r2.json()["success"] is False


def test_liveness_rejects_replayed_static_frames():
    frame = _make_blank_image_bytes(220, 220)
    r = client.post(
        "/api/v1/liveness/verify",
        headers=AUTH_HEADERS,
        files=[
            ("frames", ("f1.jpg", frame, "image/jpeg")),
            ("frames", ("f2.jpg", frame, "image/jpeg")),
        ],
        data={"challenge_type": "BLINK", "reference_embeddings": json.dumps([[0.1] * 128])},
    )
    assert r.status_code == 200
    data = r.json()
    assert data["verified"] is False
    assert data["anti_spoof_status"] == "SUSPECTED_REPLAY_STATIC"


def test_document_analysis_ocr_and_classification():
    img = _make_text_image_bytes("City Hospital Medical Certificate\nDr. Smith\nDate: 2026-12-10\nPatient fever")
    r = client.post(
        "/api/v1/documents/analyze",
        headers=AUTH_HEADERS,
        files={"document": ("med.png", img, "image/png")},
    )
    assert r.status_code == 200
    body = r.json()
    assert body["success"] is True
    assert "disclaimer" in body


def test_prediction_forecast_and_ml_evaluation():
    r = client.post(
        "/api/v1/predictions/attendance",
        headers=AUTH_HEADERS,
        json={
            "current_percentage": 60.0,
            "total_conducted": 20,
            "total_attended": 12,
            "recent_absences_14d": 3,
            "consecutive_absences": 2,
            "remaining_lectures": 15,
            "required_percentage": 75.0,
        },
    )
    assert r.status_code == 200
    pred = r.json()
    assert pred["risk_level"] in {"HIGH", "CRITICAL"}
    assert len(pred["factors"]) >= 2

    rng = np.random.default_rng(7)
    x = rng.normal(size=(40, 4))
    y = (x[:, 0] > 0).astype(int)
    metrics = evaluate_models_on_dataset(x, y)
    assert "logistic_regression" in metrics
    assert "random_forest" in metrics
    assert "majority_baseline" in metrics
