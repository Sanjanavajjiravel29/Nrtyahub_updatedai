"""Side-by-side MediaPipe skeleton snapshot visualizer strictly inside AI_Updated/."""

from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import cv2
import numpy as np

from . import config

SKELETON_EDGES = [
    (11, 12), (11, 23), (12, 24), (23, 24),
    (11, 13), (13, 15), (12, 14), (14, 16),
    (23, 25), (25, 27), (24, 26), (26, 28),
    (27, 29), (28, 30), (27, 31), (28, 32),
]


def _draw_skeleton(img_bgr: np.ndarray, landmarks: List[Tuple[float, float, float]], color: Tuple[int, int, int]) -> np.ndarray:
    canvas = img_bgr.copy()
    h, w = canvas.shape[:2]
    if not landmarks or len(landmarks) < 31:
        return canvas

    pts = {}
    for idx, (lx, ly, vis) in enumerate(landmarks):
        if vis >= 0.30:
            pts[idx] = (int(round(lx * w)), int(round(ly * h)))

    for a, b in SKELETON_EDGES:
        if a in pts and b in pts:
            cv2.line(canvas, pts[a], pts[b], color, 2, cv2.LINE_AA)

    for idx in (11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28):
        if idx in pts:
            cv2.circle(canvas, pts[idx], 4, (255, 255, 255), -1, cv2.LINE_AA)
            cv2.circle(canvas, pts[idx], 3, color, -1, cv2.LINE_AA)
    return canvas


def _resize_to_height(img_bgr: np.ndarray, target_h: int = 360) -> np.ndarray:
    h, w = img_bgr.shape[:2]
    scale = target_h / float(max(1, h))
    return cv2.resize(img_bgr, (max(1, int(round(w * scale))), target_h), interpolation=cv2.INTER_AREA)


def _read_reference_frame(ref_video_path: Path, time_sec: float) -> Optional[np.ndarray]:
    if not ref_video_path.is_file():
        return None
    cap = cv2.VideoCapture(str(ref_video_path))
    if not cap.isOpened():
        return None
    cap.set(cv2.CAP_PROP_POS_MSEC, max(0.0, time_sec * 1000.0))
    ret, frame = cap.read()
    cap.release()
    return frame if ret else None


def generate_comparison_snapshot(
    attempt_id: str,
    student_data: Dict[str, Any],
    reference_data: Dict[str, Any],
    eval_result: Dict[str, Any],
) -> Optional[str]:
    frame_cache = student_data.get("frame_cache", {})
    if not frame_cache:
        return None

    keyframes = eval_result.get("aligned_keyframes", [])
    if keyframes:
        kf = keyframes[0]
        s_idx = int(kf["s_feat_idx"])
        r_idx = int(kf["r_feat_idx"])
        r_time = float(kf["r_time_sec"])
    else:
        keys = sorted(frame_cache.keys())
        s_idx = keys[len(keys) // 2]
        r_feats = reference_data.get("features", [])
        r_idx = len(r_feats) // 2 if r_feats else 0
        r_time = float(r_feats[r_idx]["time_sec"]) if r_feats else 5.0

    if s_idx not in frame_cache:
        s_idx = sorted(frame_cache.keys())[0]

    _, s_time, s_rgb, s_lm = frame_cache[s_idx]
    s_bgr = cv2.cvtColor(s_rgb, cv2.COLOR_RGB2BGR)
    s_drawn = _resize_to_height(_draw_skeleton(s_bgr, s_lm, (60, 210, 120)), 360)

    ref_video_path = config.REFERENCE_VIDEOS_DIR / "Tatta_Adavu_1.mp4"
    r_bgr = _read_reference_frame(ref_video_path, r_time)
    r_feats = reference_data.get("features", [])
    r_lm = r_feats[r_idx].get("landmarks", []) if (0 <= r_idx < len(r_feats)) else []

    if r_bgr is not None:
        r_drawn = _resize_to_height(_draw_skeleton(r_bgr, r_lm, (255, 180, 50)), 360)
    else:
        r_drawn = np.zeros_like(s_drawn)

    # Header bar
    gap = 12
    total_w = s_drawn.shape[1] + r_drawn.shape[1] + gap
    header_h = 44
    canvas = np.full((header_h + 360, total_w, 3), 24, dtype=np.uint8)
    canvas[header_h:, :s_drawn.shape[1]] = s_drawn
    canvas[header_h:, s_drawn.shape[1] + gap:] = r_drawn

    cv2.putText(canvas, f"Your Practice ({s_time:.1f}s)", (14, 29), cv2.FONT_HERSHEY_SIMPLEX, 0.7, (120, 240, 160), 2)
    cv2.putText(canvas, f"Lesson 1 Reference ({r_time:.1f}s)", (s_drawn.shape[1] + gap + 14, 29), cv2.FONT_HERSHEY_SIMPLEX, 0.7, (255, 200, 90), 2)

    filename = f"snapshot_{attempt_id}.jpg"
    out_path = config.SNAPSHOTS_DIR / filename
    cv2.imwrite(str(out_path), canvas)
    return f"/snapshots/{filename}"
