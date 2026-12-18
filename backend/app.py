"""Isolated FastAPI application for student-facing Tatta Adavu MediaPipe practice."""

import hmac
import logging
import os
import threading
import uuid
from contextlib import asynccontextmanager
from typing import Optional

from fastapi import FastAPI, HTTPException, Query, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, JSONResponse
from fastapi.staticfiles import StaticFiles

from . import config
from .criteria_loader import get_lesson, get_lesson_summary_list, load_curriculum
from .evaluator import evaluate_lesson1_attempt
from .pose_extractor import MediaPipePoseExtractor, get_or_build_lesson1_reference_features
from .storage import IsolatedPracticeStorage

logger = logging.getLogger("nrityahub.ai_updated")

_extractor_lock = threading.Lock()
_pose_extractor: Optional[MediaPipePoseExtractor] = None
_ref_features_cache: Optional[dict] = None
_storage = IsolatedPracticeStorage()


def _get_extractor() -> MediaPipePoseExtractor:
    global _pose_extractor
    if _pose_extractor is None:
        with _extractor_lock:
            if _pose_extractor is None:
                _pose_extractor = MediaPipePoseExtractor()
    return _pose_extractor


def _get_ref_features() -> dict:
    global _ref_features_cache
    if _ref_features_cache is None:
        _ref_features_cache = get_or_build_lesson1_reference_features(_get_extractor())
    return _ref_features_cache


def _extract_student_key(request: Request) -> str:
    return (request.headers.get("x-student-id") or "").strip()


def _extract_provided_token(request: Request) -> str:
    token = (request.headers.get("x-app-token") or "").strip()
    if token:
        return token
    auth = (request.headers.get("authorization") or "").strip()
    if auth.lower().startswith("bearer "):
        return auth[7:].strip()
    return ""


def _is_valid_video_bytes(data: bytes, content_type: str, filename: str) -> Optional[str]:
    """Validate basic video container signature so non-video uploads are rejected early."""
    if len(data) < 12:
        return None
    header = data[:64]
    is_mp4 = b"ftyp" in header[:32]
    is_webm = data.startswith(b"\x1a\x45\xdf\xa3")
    is_avi = data[:4] == b"RIFF" and data[8:12] == b"AVI "

    if is_mp4:
        return ".mp4"
    if is_webm:
        return ".webm"
    if is_avi:
        return ".avi"

    # Allow test fixtures or fallback only if neither HTML/script/text nor arbitrary binary disguised as video
    if "mp4" in content_type or filename.endswith(".mp4"):
        return None
    return None


@asynccontextmanager
async def lifespan(_app: FastAPI):
    if config.IS_RENDER and not os.getenv("AI_UPDATED_RUNTIME_DIR"):
        logger.warning(
            "Running on Render without AI_UPDATED_RUNTIME_DIR set; student SQLite progress will use container storage."
        )
    # Preload MediaPipe model and cached Lesson 1 reference features on server startup
    _get_extractor()
    _get_ref_features()
    yield


app = FastAPI(
    title="NrityaHub Tatta Adavu Practice API",
    version="1.2.0",
    lifespan=lifespan,
    docs_url=None if config.IS_RENDER else "/docs",
    redoc_url=None,
)

if config.ALLOWED_CORS_ORIGINS:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=config.ALLOWED_CORS_ORIGINS,
        allow_methods=["GET", "POST", "OPTIONS"],
        allow_headers=["Content-Type", "X-Filename", "X-Student-Id", "X-App-Token", "Authorization"],
    )


@app.middleware("http")
async def _app_token_guard(request: Request, call_next):
    expected = config.APP_API_TOKEN
    if expected:
        path = request.url.path
        protected = path.startswith("/api/") or path.startswith("/reference_videos/")
        if protected and path != "/api/health":
            provided = _extract_provided_token(request)
            if not provided or not hmac.compare_digest(provided, expected):
                return JSONResponse(status_code=401, content={"detail": "Unauthorized client request."})
    return await call_next(request)


app.mount("/static", StaticFiles(directory=str(config.FRONTEND_DIR)), name="static")
app.mount("/reference_videos", StaticFiles(directory=str(config.REFERENCE_VIDEOS_DIR)), name="reference_videos")


@app.get("/")
def serve_home():
    return FileResponse(config.FRONTEND_DIR / "index.html")


@app.get("/api/health")
def health():
    ref_files_present = all(
        (config.REFERENCE_VIDEOS_DIR / f"Tatta_Adavu_{idx}.mp4").is_file() for idx in range(1, 6)
    )
    return {
        "status": "healthy",
        "mediapipe_only": True,
        "lesson_1_reference_exists": (config.REFERENCE_VIDEOS_DIR / "Tatta_Adavu_1.mp4").is_file(),
        "reference_videos_ready": ref_files_present,
        "pose_model_exists": config.POSE_MODEL_PATH.is_file(),
    }


@app.get("/api/curriculum")
def get_curriculum(request: Request):
    student_key = _extract_student_key(request)
    curriculum = load_curriculum()
    best_map = _storage.get_best_stars_map(student_key=student_key)
    summaries = get_lesson_summary_list(best_map)
    lesson1 = get_lesson(1)
    progress1 = _storage.get_lesson_progress(1, student_key=student_key)
    recent_attempts = _storage.list_recent_attempts(1, limit=10, student_key=student_key)

    return {
        "curriculum_title": curriculum["curriculum_title"],
        "unlock_rule": curriculum["unlock_rule"],
        "lessons": summaries,
        "active_lesson": {
            "lesson_number": 1,
            "title": lesson1["title"],
            "sollukattu": lesson1["sollukattu"],
            "description": lesson1["description"],
            "reference_video_url": "/reference_videos/Tatta_Adavu_1.mp4",
            "min_stars_to_unlock": lesson1["min_stars_to_unlock"],
            "approved_criteria": lesson1["approved_criteria"],
            "timing_requirements": lesson1.get("timing_requirements", []),
        },
        "lesson_1_progress": progress1,
        "recent_attempts": recent_attempts,
    }


@app.post("/api/evaluate")
async def evaluate_recording(request: Request, lesson_number: int = Query(1, ge=1, le=5)):
    if lesson_number != 1:
        raise HTTPException(
            status_code=403,
            detail="Lessons 2–5 are locked until their teacher-approved evaluation criteria are supplied.",
        )

    lesson1 = get_lesson(1)
    if not lesson1 or lesson1.get("status") != "ACTIVE":
        raise HTTPException(status_code=403, detail="Lesson 1 is not active.")

    declared_length = request.headers.get("content-length")
    if declared_length:
        try:
            if int(declared_length) > config.MAX_UPLOAD_BYTES:
                raise HTTPException(
                    status_code=413,
                    detail=f"Video exceeds the {config.MAX_UPLOAD_BYTES // (1024 * 1024)} MB limit.",
                )
        except ValueError:
            raise HTTPException(status_code=400, detail="Invalid Content-Length header.")

    chunks = []
    total_bytes = 0
    async for chunk in request.stream():
        total_bytes += len(chunk)
        if total_bytes > config.MAX_UPLOAD_BYTES:
            raise HTTPException(
                status_code=413,
                detail=f"Video exceeds the {config.MAX_UPLOAD_BYTES // (1024 * 1024)} MB limit.",
            )
        chunks.append(chunk)

    body = b"".join(chunks)
    if not body or len(body) < config.MIN_UPLOAD_BYTES:
        raise HTTPException(status_code=400, detail="Empty or invalid recording payload.")

    content_type = (request.headers.get("content-type") or "").lower()
    raw_name = (request.headers.get("x-filename") or "").lower()
    ext = _is_valid_video_bytes(body, content_type, raw_name)
    if ext is None:
        raise HTTPException(
            status_code=415,
            detail="Unsupported recording format. Please upload a valid MP4 or WebM video.",
        )

    student_key = _extract_student_key(request)
    attempt_uid = uuid.uuid4().hex[:12]
    saved_name = f"student_l1_{attempt_uid}{ext}"
    saved_path = config.UPLOADS_DIR / saved_name
    saved_path.write_bytes(body)

    try:
        try:
            def _run_extract():
                with _extractor_lock:
                    extractor = _get_extractor()
                    return extractor.extract_video_features(
                        str(saved_path),
                        target_fps=8.0,
                        max_detected_frames=160,
                        keep_frame_cache=True,
                    )

            student_data = await run_in_threadpool(_run_extract)
        except Exception as exc:
            raise HTTPException(status_code=422, detail="Could not inspect the recorded video. Please try again.") from exc

        curriculum = load_curriculum()
        ref_data = _get_ref_features()
        eval_result = evaluate_lesson1_attempt(student_data, ref_data, lesson1, curriculum.get("unlock_rule"))
        if not eval_result.get("valid"):
            raise HTTPException(status_code=422, detail=eval_result.get("error", "Evaluation failed."))

        progress_info = _storage.record_attempt(
            lesson_number=1,
            video_filename=saved_name if not config.DELETE_UPLOAD_AFTER_EVAL else f"ephemeral_{attempt_uid}{ext}",
            eval_result=eval_result,
            snapshot_url=None,
            student_key=student_key,
        )

        return JSONResponse(
            status_code=200,
            content={
                "attempt_id": progress_info["attempt_id"],
                "lesson_number": 1,
                "snapshot_url": None,
                "evaluation": eval_result,
                "progress": _storage.get_lesson_progress(1, student_key=student_key),
                "lessons": get_lesson_summary_list(_storage.get_best_stars_map(student_key=student_key)),
                "recent_attempts": _storage.list_recent_attempts(1, limit=10, student_key=student_key),
            },
        )
    finally:
        if config.DELETE_UPLOAD_AFTER_EVAL:
            saved_path.unlink(missing_ok=True)


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("AI_Updated.backend.app:app", host=config.SERVICE_HOST, port=config.SERVICE_PORT, reload=False)
