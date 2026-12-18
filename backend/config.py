"""Isolated configuration strictly scoped inside AI_Updated/ and optional Render persistent disk."""

import os
from pathlib import Path

AI_UPDATED_DIR = Path(__file__).resolve().parent.parent
BACKEND_DIR = AI_UPDATED_DIR / "backend"
FRONTEND_DIR = AI_UPDATED_DIR / "frontend"
REFERENCE_VIDEOS_DIR = AI_UPDATED_DIR / "reference_videos"
MODELS_DIR = AI_UPDATED_DIR / "models"
CRITERIA_DIR = AI_UPDATED_DIR / "criteria"

# In Render, mount a persistent disk (e.g. /var/data) and set AI_UPDATED_RUNTIME_DIR=/var/data.
_runtime_root_env = os.environ.get("AI_UPDATED_RUNTIME_DIR", "").strip()
RUNTIME_ROOT = Path(_runtime_root_env) if _runtime_root_env else AI_UPDATED_DIR

CACHE_DIR = Path(os.environ.get("AI_UPDATED_CACHE_DIR", str(RUNTIME_ROOT / "cache")))
DATA_DIR = Path(os.environ.get("AI_UPDATED_DATA_DIR", str(RUNTIME_ROOT / "data")))
UPLOADS_DIR = Path(os.environ.get("AI_UPDATED_UPLOADS_DIR", str(RUNTIME_ROOT / "uploads")))
SNAPSHOTS_DIR = Path(os.environ.get("AI_UPDATED_SNAPSHOTS_DIR", str(RUNTIME_ROOT / "snapshots")))

POSE_MODEL_PATH = MODELS_DIR / "pose_landmarker_full.task"
CURRICULUM_JSON_PATH = CRITERIA_DIR / "tatta_adavu_curriculum.json"
PREBUILT_REF_1_CACHE_PATH = AI_UPDATED_DIR / "cache" / "tatta_adavu_1_ref_features.json"
REF_1_CACHE_PATH = CACHE_DIR / "tatta_adavu_1_ref_features.json"
DB_PATH = DATA_DIR / "practice_progress.db"

for _d in (CACHE_DIR, DATA_DIR, UPLOADS_DIR, SNAPSHOTS_DIR):
    _d.mkdir(parents=True, exist_ok=True)

# Server & Render runtime binding
SERVICE_HOST = os.environ.get("HOST", "0.0.0.0")
SERVICE_PORT = int(os.environ.get("PORT", "8010"))
IS_RENDER = os.environ.get("RENDER", "").lower() == "true"

# Security & request limits
MAX_UPLOAD_BYTES = int(os.environ.get("AI_UPDATED_MAX_UPLOAD_MB", "100")) * 1024 * 1024
MIN_UPLOAD_BYTES = 1024
DELETE_UPLOAD_AFTER_EVAL = os.environ.get("AI_UPDATED_DELETE_UPLOAD_AFTER_EVAL", "true").lower() == "true"
APP_API_TOKEN = os.environ.get("AI_UPDATED_APP_TOKEN", "").strip()
ALLOWED_CORS_ORIGINS = [
    o.strip()
    for o in os.environ.get("AI_UPDATED_CORS_ORIGINS", "").split(",")
    if o.strip()
]

# MediaPipe confidence gates (never penalize uncertain frames)
MIN_JOINT_VISIBILITY = 0.45
MIN_OVERALL_CONFIDENCE = 0.50
MIN_RELIABLE_WEIGHT_COVERAGE = 0.50
MIN_DETECTED_FRAMES = 6

# Progression threshold
MIN_STARS_TO_UNLOCK = 4
