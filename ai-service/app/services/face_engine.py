import os
import io
import json
import logging
import threading
from pathlib import Path
from typing import Any

import numpy as np
from PIL import Image

from app.core.config import settings
from app.schemas.models import (
    ClassDetection,
    ClassroomRecognizeResponse,
    EnrollResponse,
    FaceSampleResult,
    VerifyFaceResponse,
)

logger = logging.getLogger(__name__)

try:
    import cv2

    CV2_AVAILABLE = True
except ImportError as exc:
    cv2 = None  # type: ignore
    CV2_AVAILABLE = False
    logger.warning("OpenCV unavailable: %s", exc)


class FaceEngine:
    def __init__(self) -> None:
        self.models_dir = Path(settings.models_dir)
        self.yunet_path = self.models_dir / "face_detection_yunet_2023mar.onnx"
        self.sface_path = self.models_dir / "face_recognition_sface_2021dec.onnx"
        self.use_onnx = (
            CV2_AVAILABLE
            and self.yunet_path.exists()
            and self.sface_path.exists()
            and hasattr(cv2, "FaceDetectorYN")
            and hasattr(cv2, "FaceRecognizerSF")
        )
        self.face_cascade = None
        self.eye_cascade = None
        self.yunet = None
        self.sface = None
        self._onnx_lock = threading.Lock()

        if CV2_AVAILABLE:
            face_xml = os.path.join(cv2.data.haarcascades, "haarcascade_frontalface_default.xml")
            eye_xml = os.path.join(cv2.data.haarcascades, "haarcascade_eye.xml")
            if os.path.exists(face_xml):
                self.face_cascade = cv2.CascadeClassifier(face_xml)
            if os.path.exists(eye_xml):
                self.eye_cascade = cv2.CascadeClassifier(eye_xml)
            if self.use_onnx:
                try:
                    self.sface = cv2.FaceRecognizerSF.create(str(self.sface_path), "")
                    self.yunet = cv2.FaceDetectorYN.create(
                        str(self.yunet_path), "", (320, 320), score_threshold=0.75, nms_threshold=0.3
                    )
                except Exception as exc:
                    logger.warning("Failed to load face models: %s", exc)
                    self.use_onnx = False

    @property
    def model_version(self) -> str:
        if not self.real_available:
            return "mock_dev_v1" if self.mock_allowed else "unavailable"
        return "yunet_sface_onnx_v1" if self.use_onnx else "opencv_haar_descriptor_v1"

    @property
    def mock_allowed(self) -> bool:
        return settings.allow_mock_ai and settings.development

    @property
    def real_available(self) -> bool:
        return CV2_AVAILABLE and (self.use_onnx or settings.development)

    def status_info(self) -> dict[str, Any]:
        return {
            "cv2_available": CV2_AVAILABLE,
            "onnx_models_loaded": self.use_onnx,
            "ai_available": self.real_available or self.mock_allowed,
            "model_version": self.model_version,
            "ai_mode": "REAL" if self.real_available else ("MOCK" if self.mock_allowed else "UNAVAILABLE"),
        }

    def _decode_image(self, data: bytes):
        if not CV2_AVAILABLE:
            return None
        try:
            with Image.open(io.BytesIO(data)) as image:
                if image.width * image.height > settings.max_image_pixels:
                    return None
        except (OSError, Image.DecompressionBombError):
            return None
        arr = np.frombuffer(data, np.uint8)
        img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
        return img

    def _detect_faces(self, img) -> list[tuple[list[int], Any]]:
        """Returns list of ([x, y, w, h], raw_yunet_row_or_None)."""
        h, w = img.shape[:2]
        if self.use_onnx and self.yunet is not None:
            with self._onnx_lock:
                self.yunet.setInputSize((w, h))
                _, faces = self.yunet.detect(img)
            results = []
            if faces is not None:
                for f in faces:
                    bx, by, bw, bh = int(max(0, f[0])), int(max(0, f[1])), int(max(1, f[2])), int(max(1, f[3]))
                    results.append(([bx, by, bw, bh], f))
            return results

        if self.face_cascade is None:
            return []
        gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
        rects = self.face_cascade.detectMultiScale(gray, scaleFactor=1.15, minNeighbors=5, minSize=(48, 48))
        return [([int(x), int(y), int(bw), int(bh)], None) for (x, y, bw, bh) in rects]

    def _extract_embedding(self, img, bbox: list[int], raw_face=None) -> list[float]:
        if self.use_onnx and self.sface is not None and raw_face is not None:
            with self._onnx_lock:
                aligned = self.sface.alignCrop(img, raw_face)
                feat = self.sface.feature(aligned)
            vec = feat.flatten().astype(np.float32)
            norm = np.linalg.norm(vec)
            if norm > 0:
                vec = vec / norm
            return [round(float(x), 6) for x in vec.tolist()]

        x, y, bw, bh = bbox
        h, w = img.shape[:2]
        crop = img[max(0, y):min(h, y + bh), max(0, x):min(w, x + bw)]
        gray = cv2.cvtColor(crop, cv2.COLOR_BGR2GRAY)
        resized = cv2.resize(gray, (64, 64), interpolation=cv2.INTER_AREA)
        eq = cv2.equalizeHist(resized).astype(np.float32) / 255.0

        # 8x8 luminance grid (64) + 8x8 gradient magnitude grid (64) = 128-d L2-normalized descriptor
        lum_grid = cv2.resize(eq, (8, 8), interpolation=cv2.INTER_AREA).flatten()
        gx = cv2.Sobel(eq, cv2.CV_32F, 1, 0, ksize=3)
        gy = cv2.Sobel(eq, cv2.CV_32F, 0, 1, ksize=3)
        mag = np.sqrt(gx * gx + gy * gy)
        grad_grid = cv2.resize(mag, (8, 8), interpolation=cv2.INTER_AREA).flatten()

        vec = np.concatenate([lum_grid, grad_grid]).astype(np.float32)
        vec = vec - np.mean(vec)
        norm = np.linalg.norm(vec)
        if norm > 1e-8:
            vec = vec / norm
        return [round(float(v), 6) for v in vec.tolist()]

    @staticmethod
    def _cosine_similarity(a: list[float], b: list[float]) -> float:
        va = np.array(a, dtype=np.float32)
        vb = np.array(b, dtype=np.float32)
        if va.shape != vb.shape:
            return 0.0
        na = np.linalg.norm(va)
        nb = np.linalg.norm(vb)
        if na == 0 or nb == 0:
            return 0.0
        return float(np.dot(va, vb) / (na * nb))

    def _quality_metrics(self, img, bbox: list[int]) -> tuple[float, float, float]:
        x, y, bw, bh = bbox
        h, w = img.shape[:2]
        crop = img[max(0, y):min(h, y + bh), max(0, x):min(w, x + bw)]
        gray = cv2.cvtColor(crop, cv2.COLOR_BGR2GRAY)
        blur_var = float(cv2.Laplacian(gray, cv2.CV_64F).var())
        brightness = float(np.mean(gray))
        blur_score = min(100.0, (blur_var / 150.0) * 100.0)
        bright_score = 100.0 if 60.0 <= brightness <= 200.0 else max(20.0, 100.0 - abs(brightness - 130.0))
        quality = round(0.6 * blur_score + 0.4 * bright_score, 2)
        return quality, round(blur_var, 2), round(brightness, 2)

    def enroll(self, image_bytes_list: list[bytes]) -> EnrollResponse:
        if not self.real_available:
            if self.mock_allowed:
                samples = [
                    FaceSampleResult(
                        embedding=[0.088388] * 128,
                        quality_score=85.0,
                        blur_score=100.0,
                        brightness_score=128.0,
                        bbox=[40, 40, 120, 120],
                    )
                    for _ in image_bytes_list
                ]
                return EnrollResponse(
                    success=True,
                    message="Mock enrollment succeeded (dev mode only).",
                    sample_count=len(samples),
                    average_quality=85.0,
                    model_version=self.model_version,
                    ai_mode="MOCK",
                    samples=samples,
                )
            return EnrollResponse(
                success=False,
                message="AI computer vision dependencies are unavailable on this server.",
                model_version="unavailable",
                ai_mode="UNAVAILABLE",
            )

        samples: list[FaceSampleResult] = []
        for idx, data in enumerate(image_bytes_list):
            img = self._decode_image(data)
            if img is None:
                return EnrollResponse(success=False, message=f"Sample #{idx + 1} is not a valid image.", model_version=self.model_version)
            h, w = img.shape[:2]
            if h < 100 or w < 100:
                return EnrollResponse(success=False, message=f"Sample #{idx + 1} resolution too low (min 100x100).", model_version=self.model_version)

            faces = self._detect_faces(img)
            if len(faces) == 0:
                return EnrollResponse(success=False, message=f"No face detected in sample #{idx + 1}.", model_version=self.model_version)
            if len(faces) > 1:
                return EnrollResponse(success=False, message=f"Multiple faces detected in sample #{idx + 1}; only one face is allowed.", model_version=self.model_version)

            bbox, raw = faces[0]
            quality, blur_var, brightness = self._quality_metrics(img, bbox)
            if blur_var < settings.min_blur_variance:
                return EnrollResponse(success=False, message=f"Sample #{idx + 1} is too blurry (score {blur_var:.1f}). Please hold steady.", model_version=self.model_version)
            if brightness < settings.min_brightness or brightness > settings.max_brightness:
                return EnrollResponse(success=False, message=f"Sample #{idx + 1} lighting is outside acceptable range ({brightness:.1f}).", model_version=self.model_version)

            emb = self._extract_embedding(img, bbox, raw)
            samples.append(FaceSampleResult(
                embedding=emb,
                quality_score=quality,
                blur_score=blur_var,
                brightness_score=brightness,
                bbox=bbox,
            ))

        avg_q = round(sum(s.quality_score for s in samples) / len(samples), 2) if samples else 0.0
        return EnrollResponse(
            success=True,
            message=f"Enrolled {len(samples)} high-quality face sample(s).",
            sample_count=len(samples),
            average_quality=avg_q,
            model_version=self.model_version,
            ai_mode="REAL",
            samples=samples,
        )

    def verify_live(self, frames_bytes: list[bytes], challenge_type: str, reference_embeddings: list[list[float]]) -> VerifyFaceResponse:
        if not self.real_available:
            if self.mock_allowed:
                return VerifyFaceResponse(
                    verified=True,
                    matched=True,
                    liveness_passed=True,
                    confidence=0.95,
                    anti_spoof_status="MOCK_DEV",
                    message="Mock verification passed (dev mode only).",
                    model_version=self.model_version,
                    ai_mode="MOCK",
                )
            return VerifyFaceResponse(
                verified=False,
                matched=False,
                liveness_passed=False,
                confidence=0.0,
                anti_spoof_status="UNAVAILABLE",
                message="AI verification unavailable.",
                model_version="unavailable",
                ai_mode="UNAVAILABLE",
            )

        decoded = [self._decode_image(b) for b in frames_bytes]
        decoded = [img for img in decoded if img is not None]
        if len(decoded) < 2 or len(decoded) != len(frames_bytes):
            return VerifyFaceResponse(
                verified=False, matched=False, liveness_passed=False, confidence=0.0,
                anti_spoof_status="INVALID_FRAME", message="Capture a sequence of valid camera frames.",
                model_version=self.model_version,
            )

        # Replay / frozen frame check when multiple frames are provided
        if len(decoded) >= 2:
            diffs = []
            for i in range(1, len(decoded)):
                a = cv2.resize(cv2.cvtColor(decoded[i - 1], cv2.COLOR_BGR2GRAY), (128, 128))
                b = cv2.resize(cv2.cvtColor(decoded[i], cv2.COLOR_BGR2GRAY), (128, 128))
                diffs.append(float(np.mean(cv2.absdiff(a, b))))
            if max(diffs) < 0.8:
                return VerifyFaceResponse(
                    verified=False, matched=False, liveness_passed=False, confidence=0.0,
                    anti_spoof_status="SUSPECTED_REPLAY_STATIC",
                    message="Static or replayed frames detected. Please move naturally in front of the camera.",
                    model_version=self.model_version,
                )

        face_centers_x: list[float] = []
        eye_counts: list[int] = []
        frame_similarities: list[float] = []
        spoof_flags = 0

        for img in decoded:
            faces = self._detect_faces(img)
            if len(faces) != 1:
                return VerifyFaceResponse(
                    verified=False, matched=False, liveness_passed=False, confidence=0.0,
                    anti_spoof_status="FACE_COUNT", message="Keep exactly one face in the camera frame.",
                    model_version=self.model_version,
                )
            bbox, raw = faces[0]
            x, y, bw, bh = bbox
            face_centers_x.append((x + bw / 2.0) / max(1, img.shape[1]))

            # Passive screen/print heuristic: check extreme glare/moire or low texture sharpness
            crop = img[y:y + bh, x:x + bw]
            gray_crop = cv2.cvtColor(crop, cv2.COLOR_BGR2GRAY)
            lap_var = float(cv2.Laplacian(gray_crop, cv2.CV_64F).var())
            hsv = cv2.cvtColor(crop, cv2.COLOR_BGR2HSV)
            high_glare_ratio = float(np.mean(hsv[:, :, 2] > 250))
            if lap_var < 12.0 or high_glare_ratio > 0.25:
                spoof_flags += 1

            if self.eye_cascade is not None:
                upper = gray_crop[0:int(bh * 0.6), :]
                eyes = self.eye_cascade.detectMultiScale(upper, scaleFactor=1.1, minNeighbors=4, minSize=(14, 14))
                eye_counts.append(len(eyes))

            emb = self._extract_embedding(img, bbox, raw)
            frame_similarities.append(max((self._cosine_similarity(emb, ref) for ref in reference_embeddings), default=-1.0))

        best_sim = min(frame_similarities)

        if spoof_flags > len(decoded) // 2:
            return VerifyFaceResponse(
                verified=False, matched=False, liveness_passed=False, confidence=max(0.0, round(best_sim, 4)),
                anti_spoof_status="SUSPECTED_SCREEN_OR_PRINT",
                message="Image texture/glare suggests a screen or printed photo. Please use live camera in balanced lighting.",
                model_version=self.model_version,
            )

        threshold = settings.face_match_threshold if self.use_onnx else max(settings.face_match_threshold, 0.55)
        matched = best_sim >= threshold
        if not matched:
            return VerifyFaceResponse(
                verified=False, matched=False, liveness_passed=False, confidence=max(0.0, round(best_sim, 4)),
                anti_spoof_status="PASS_HEURISTIC",
                message="Face did not match your enrolled biometric profile.",
                model_version=self.model_version,
            )

        blink = any(first > 0 and middle == 0 and last > 0
                    for first, middle, last in zip(eye_counts, eye_counts[1:], eye_counts[2:]))
        delta = face_centers_x[-1] - face_centers_x[0]
        liveness_passed = False
        if challenge_type == "BLINK":
            liveness_passed = blink
        elif challenge_type == "HEAD_LEFT":
            liveness_passed = delta >= 0.03
        elif challenge_type == "HEAD_RIGHT":
            liveness_passed = delta <= -0.03
        elif challenge_type == "BLINK_AND_TURN":
            liveness_passed = blink and abs(delta) >= 0.03

        if not liveness_passed:
            return VerifyFaceResponse(
                verified=False, matched=True, liveness_passed=False, confidence=round(best_sim, 4),
                anti_spoof_status="CHALLENGE_NOT_MET",
                message=f"Face matched, but {challenge_type} liveness challenge was not completed. Please follow the prompt.",
                model_version=self.model_version,
            )

        return VerifyFaceResponse(
            verified=True,
            matched=True,
            liveness_passed=True,
            confidence=round(best_sim, 4),
            anti_spoof_status="PASS_HEURISTIC",
            message="Identity and liveness verified.",
            model_version=self.model_version,
        )

    def recognize_class(self, image_bytes: bytes, known_encodings_json: str, threshold: float) -> ClassroomRecognizeResponse:
        if not self.real_available:
            if self.mock_allowed:
                known = json.loads(known_encodings_json) if known_encodings_json else {}
                dets = [
                    ClassDetection(student_id=sid, matched=True, confidence=0.92, bbox=[20, 20, 80, 80])
                    for sid in list(known.keys())[:1]
                ]
                return ClassroomRecognizeResponse(
                    success=True,
                    total_faces_detected=len(dets),
                    matched_count=len(dets),
                    unknown_faces_count=0,
                    detections=dets,
                    model_version=self.model_version,
                    ai_mode="MOCK",
                )
            return ClassroomRecognizeResponse(
                success=False,
                total_faces_detected=0,
                matched_count=0,
                unknown_faces_count=0,
                detections=[],
                model_version="unavailable",
                ai_mode="UNAVAILABLE",
            )

        img = self._decode_image(image_bytes)
        if img is None:
            return ClassroomRecognizeResponse(
                success=False, total_faces_detected=0, matched_count=0, unknown_faces_count=0,
                detections=[], model_version=self.model_version,
            )

        known_map: dict[str, list[list[float]]] = json.loads(known_encodings_json)
        faces = self._detect_faces(img)
        detections: list[ClassDetection] = []
        matched_ids: set[str] = set()
        unknown_count = 0

        for bbox, raw in faces:
            emb = self._extract_embedding(img, bbox, raw)
            best_sid = None
            best_sim = -1.0
            for sid, vec_list in known_map.items():
                # Support either list of vectors or single vector
                vectors = vec_list if (vec_list and isinstance(vec_list[0], list)) else [vec_list]
                for ref in vectors:
                    sim = self._cosine_similarity(emb, ref)
                    if sim > best_sim:
                        best_sim = sim
                        best_sid = sid

            if best_sid is not None and best_sim >= threshold and best_sid not in matched_ids:
                matched_ids.add(best_sid)
                detections.append(ClassDetection(
                    student_id=best_sid,
                    matched=True,
                    confidence=round(best_sim, 4),
                    bbox=bbox,
                ))
            else:
                unknown_count += 1
                detections.append(ClassDetection(
                    student_id=None,
                    matched=False,
                    confidence=max(0.0, round(best_sim, 4)),
                    bbox=bbox,
                ))

        return ClassroomRecognizeResponse(
            success=True,
            total_faces_detected=len(faces),
            matched_count=len(matched_ids),
            unknown_faces_count=unknown_count,
            detections=detections,
            model_version=self.model_version,
            ai_mode="REAL",
        )
