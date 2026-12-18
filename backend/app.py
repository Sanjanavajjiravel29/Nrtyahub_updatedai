"""Isolated FastAPI application for student-facing Tatta Adavu MediaPipe practice."""

import threading
import uuid
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Optional

from fastapi import FastAPI, HTTPException, Query, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import FileResponse, JSONResponse
from fastapi.staticfiles import StaticFiles

from . import config
from .criteria_loader import get_lesson, get_lesson_summary_list, load_curriculum
from .evaluator import evaluate_lesson1_attempt
from .pose_extractor import MediaPipePoseExtractor, get_or_build_lesson1_reference_features
from .storage import IsolatedPracticeStorage
from .visualizer import generate_comparison_snapshot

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


@asynccontextmanager
async def lifespan(_app: FastAPI):
    # Preload MediaPipe model and cached Lesson 1 reference features on server startup
    _get_extractor()
    _get_ref_features()
    yield


app = FastAPI(
    title="AI_Updated — Isolated Tatta Adavu Student Practice",
    description="Standalone MediaPipe-only student evaluation for Tatta Adavu Lesson 1",
    version="1.0.0",
    lifespan=lifespan,
)

app.mount("/static", StaticFiles(directory=str(config.FRONTEND_DIR)), name="static")
app.mount("/reference_videos", StaticFiles(directory=str(config.REFERENCE_VIDEOS_DIR)), name="reference_videos")
app.mount("/snapshots", StaticFiles(directory=str(config.SNAPSHOTS_DIR)), name="snapshots")


@app.get("/")
def serve_index():
    return FileResponse(str(config.FRONTEND_DIR / "index.html"))


@app.get("/api/health")
def health():
    return {
        "status": "healthy",
        "isolated_root": str(config.AI_UPDATED_DIR),
        "mediapipe_only": True,
        "lesson_1_reference_exists": (config.REFERENCE_VIDEOS_DIR / "Tatta_Adavu_1.mp4").is_file(),
        "pose_model_exists": config.POSE_MODEL_PATH.is_file(),
    }


@app.get("/api/curriculum")
def get_curriculum():
    curriculum = load_curriculum()
    best_map = _storage.get_best_stars_map()
    summaries = get_lesson_summary_list(best_map)
    lesson1 = get_lesson(1)
    progress1 = _storage.get_lesson_progress(1)
    recent_attempts = _storage.list_recent_attempts(1, limit=10)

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

    body = await request.body()
    if not body or len(body) < 1024:
        raise HTTPException(status_code=400, detail="Empty or invalid recording payload.")

    content_type = (request.headers.get("content-type") or "").lower()
    raw_name = (request.headers.get("x-filename") or "").lower()
    if "mp4" in content_type or raw_name.endswith(".mp4"):
        ext = ".mp4"
    elif "webm" in content_type or raw_name.endswith(".webm"):
        ext = ".webm"
    else:
        ext = ".webm"

    attempt_uid = uuid.uuid4().hex[:12]
    saved_name = f"student_l1_{attempt_uid}{ext}"
    saved_path = config.UPLOADS_DIR / saved_name
    saved_path.write_bytes(body)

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
        raise HTTPException(status_code=422, detail=f"Could not read recorded video with MediaPipe: {exc}")

    curriculum = load_curriculum()
    ref_data = _get_ref_features()
    eval_result = evaluate_lesson1_attempt(student_data, ref_data, lesson1, curriculum.get("unlock_rule"))
    if not eval_result.get("valid"):
        raise HTTPException(status_code=422, detail=eval_result.get("error", "Evaluation failed."))

    snapshot_url = generate_comparison_snapshot(attempt_uid, student_data, ref_data, eval_result)
    progress_info = _storage.record_attempt(
        lesson_number=1,
        video_filename=saved_name,
        eval_result=eval_result,
        snapshot_url=snapshot_url,
    )

    return JSONResponse(
        status_code=200,
        content={
            "attempt_id": progress_info["attempt_id"],
            "lesson_number": 1,
            "snapshot_url": snapshot_url,
            "evaluation": eval_result,
            "progress": _storage.get_lesson_progress(1),
            "lessons": get_lesson_summary_list(_storage.get_best_stars_map()),
            "recent_attempts": _storage.list_recent_attempts(1, limit=10),
        },
    )


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("AI_Updated.backend.app:app", host=config.SERVICE_HOST, port=config.SERVICE_PORT, reload=False)
