"""Isolated configuration strictly scoped inside AI_Updated/."""

import os
from pathlib import Path

AI_UPDATED_DIR = Path(__file__).resolve().parent.parent
BACKEND_DIR = AI_UPDATED_DIR / "backend"
FRONTEND_DIR = AI_UPDATED_DIR / "frontend"
REFERENCE_VIDEOS_DIR = AI_UPDATED_DIR / "reference_videos"
MODELS_DIR = AI_UPDATED_DIR / "models"
CRITERIA_DIR = AI_UPDATED_DIR / "criteria"
CACHE_DIR = AI_UPDATED_DIR / "cache"
DATA_DIR = Path(os.environ.get("AI_UPDATED_DATA_DIR", str(AI_UPDATED_DIR / "data")))
UPLOADS_DIR = Path(os.environ.get("AI_UPDATED_UPLOADS_DIR", str(AI_UPDATED_DIR / "uploads")))
SNAPSHOTS_DIR = Path(os.environ.get("AI_UPDATED_SNAPSHOTS_DIR", str(AI_UPDATED_DIR / "snapshots")))

POSE_MODEL_PATH = MODELS_DIR / "pose_landmarker_full.task"
CURRICULUM_JSON_PATH = CRITERIA_DIR / "tatta_adavu_curriculum.json"
REF_1_CACHE_PATH = CACHE_DIR / "tatta_adavu_1_ref_features.json"
DB_PATH = DATA_DIR / "practice_progress.db"

for _d in (CACHE_DIR, DATA_DIR, UPLOADS_DIR, SNAPSHOTS_DIR):
    _d.mkdir(parents=True, exist_ok=True)

SERVICE_HOST = "127.0.0.1"
SERVICE_PORT = 8010

# MediaPipe confidence gates (never penalize uncertain frames)
MIN_JOINT_VISIBILITY = 0.45
MIN_OVERALL_CONFIDENCE = 0.50
MIN_RELIABLE_WEIGHT_COVERAGE = 0.50
MIN_DETECTED_FRAMES = 6

# Progression threshold
MIN_STARS_TO_UNLOCK = 4
