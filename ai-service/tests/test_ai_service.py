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


def test_head_yaw_and_blink_geometry_invariants():
    from app.services.face_engine import FaceEngine

    # Neutral raw YuNet landmarks: viewer-left eye x=190, viewer-right eye x=290, nose x=240 -> yaw ~ 0
    neutral_raw = [140, 80, 200, 200, 190, 140, 290, 140, 240, 180]
    # Person turns physical LEFT -> nose moves toward viewer-right eye (x=265) -> positive yaw
    left_raw = [150, 80, 200, 200, 200, 140, 300, 140, 265, 180]
    # Person turns physical RIGHT -> nose moves toward viewer-left eye (x=215) -> negative yaw
    right_raw = [130, 80, 200, 200, 180, 140, 280, 140, 215, 180]

    assert abs(FaceEngine._head_yaw_ratio(neutral_raw)) < 0.02
    assert FaceEngine._head_yaw_ratio(left_raw) >= 0.12
    assert FaceEngine._head_yaw_ratio(right_raw) <= -0.12

    assert FaceEngine._detect_blink([2, 0, 2], [60.0, 5.0, 62.0]) is True
    assert FaceEngine._detect_blink([2, 2, 0, 2], [58.0, 56.0, 9.0, 55.0]) is True
    assert FaceEngine._detect_blink([2, 2, 2], [60.0, 48.0, 55.0]) is False


def test_real_yunet_sface_regression_when_models_present():
    import os
    from pathlib import Path
    import cv2
    import pytest
    from app.main import face_engine

    if not face_engine.use_onnx:
        pytest.skip("YuNet/SFace ONNX weights not present in this environment")

    cache_dir = Path("/tmp/skdata")
    if not cache_dir.exists():
        pytest.skip("Local Olivetti facial benchmark cache not present")

    from sklearn.datasets import fetch_olivetti_faces

    os.environ.setdefault("MODELS_DIR", "models")
    ds = fetch_olivetti_faces(data_home=str(cache_dir), download_if_missing=False, shuffle=False)

    def render_webcam(img64, tx=0, blur_k=0, glare=False, close_eyes=False, second_img64=None) -> bytes:
        bg = np.full((360, 480, 3), 210, dtype=np.uint8)
        face = cv2.resize((img64 * 255).astype(np.uint8), (200, 200), interpolation=cv2.INTER_CUBIC)
        bg[80:280, 140 + tx:340 + tx] = cv2.cvtColor(face, cv2.COLOR_GRAY2BGR)
        if second_img64 is not None:
            f2 = cv2.resize((second_img64 * 255).astype(np.uint8), (150, 150), interpolation=cv2.INTER_CUBIC)
            bg[100:250, 15:165] = cv2.cvtColor(f2, cv2.COLOR_GRAY2BGR)
            bg[100:250, 310:460] = cv2.cvtColor(f2, cv2.COLOR_GRAY2BGR)
        if close_eyes:
            faces = face_engine._detect_faces(bg)
            _, r = faces[0]
            for ex, ey in ((int(r[4]), int(r[5])), (int(r[6]), int(r[7]))):
                skin = np.median(bg[ey + 8:ey + 16, ex - 10:ex + 10], axis=(0, 1)).astype(np.uint8)
                cv2.ellipse(bg, (ex, ey), (14, 8), 0, 0, 360, skin.tolist(), -1)
        if blur_k:
            bg = cv2.GaussianBlur(bg, (blur_k, blur_k), 0)
        if glare:
            cv2.circle(bg, (240, 180), 80, (255, 255, 255), -1)
        _, buf = cv2.imencode(".jpg", bg)
        return buf.tobytes()

    # 3-sample enrollment for subject 0
    enr = face_engine.enroll([
        render_webcam(ds.images[0]),
        render_webcam(ds.images[2]),
        render_webcam(ds.images[6]),
    ])
    assert enr.success is True
    assert enr.sample_count == 3
    refs = json.dumps([s.embedding for s in enr.samples])

    neutral = render_webcam(ds.images[6])
    left_turn = [neutral, render_webcam(ds.images[1], tx=10), render_webcam(ds.images[4], tx=18), render_webcam(ds.images[4], tx=18)]
    right_turn = [neutral, render_webcam(ds.images[2], tx=-10), render_webcam(ds.images[3], tx=-18), render_webcam(ds.images[3], tx=-18)]
    blink_seq = [neutral, render_webcam(ds.images[6], close_eyes=True), render_webcam(ds.images[0])]
    blink_and_turn = [neutral, render_webcam(ds.images[6], close_eyes=True), render_webcam(ds.images[1], tx=10), render_webcam(ds.images[4], tx=18)]

    def call_verify(seq: list[bytes], challenge_type: str):
        resp = client.post(
            "/api/v1/liveness/verify",
            headers=AUTH_HEADERS,
            files=[("frames", (f"f{i}.jpg", b, "image/jpeg")) for i, b in enumerate(seq)],
            data={"challenge_type": challenge_type, "reference_embeddings": refs},
        )
        assert resp.status_code == 200
        return resp.json()

    # Positive verifications for all 4 supported challenge types
    assert call_verify(right_turn, "HEAD_RIGHT")["verified"] is True
    assert call_verify(left_turn, "HEAD_LEFT")["verified"] is True
    assert call_verify(blink_seq, "BLINK")["verified"] is True
    assert call_verify(blink_and_turn, "BLINK_AND_TURN")["verified"] is True

    # Negative checks: wrong direction, flat 2D sliding photo, turn without blink, multi-face, poor quality, glare, different person
    wrong_dir = call_verify(left_turn, "HEAD_RIGHT")
    assert wrong_dir["verified"] is False and wrong_dir["matched"] is True and wrong_dir["liveness_passed"] is False

    sliding_2d_photo = [neutral, render_webcam(ds.images[6], tx=-15), render_webcam(ds.images[6], tx=-35)]
    slide_res = call_verify(sliding_2d_photo, "HEAD_RIGHT")
    assert slide_res["verified"] is False and slide_res["anti_spoof_status"] == "CHALLENGE_NOT_MET"

    no_blink = call_verify(left_turn, "BLINK")
    assert no_blink["verified"] is False and no_blink["liveness_passed"] is False

    multi_face = call_verify([render_webcam(ds.images[6], second_img64=ds.images[10]), neutral], "BLINK")
    assert multi_face["verified"] is False and multi_face["anti_spoof_status"] == "FACE_COUNT"

    blurry = call_verify([render_webcam(ds.images[6], blur_k=31), render_webcam(ds.images[0], blur_k=31)], "BLINK")
    assert blurry["verified"] is False and blurry["anti_spoof_status"] == "SUSPECTED_SCREEN_OR_PRINT"

    other_subj = call_verify([render_webcam(ds.images[16]), render_webcam(ds.images[14], tx=-12), render_webcam(ds.images[14], tx=-18)], "HEAD_RIGHT")
    assert other_subj["verified"] is False and other_subj["matched"] is False

    # Simulated clean recorded video replay with glare-free pre-recorded movement still fools 2D RGB heuristics:
    # verify exact limitation transparently instead of pretending otherwise.
    clean_video_replay = right_turn
    replay_obs = call_verify(clean_video_replay, "HEAD_RIGHT")
    assert replay_obs["anti_spoof_status"] == "PASS_HEURISTIC"
